package org.eqasim.braunschweig.travel_time;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.LinkLeaveEvent;
import org.matsim.api.core.v01.events.handler.LinkLeaveEventHandler;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.QSimConfigGroup;
import org.matsim.core.config.groups.QSimConfigGroup.LinkDynamics;
import org.matsim.core.config.groups.QSimConfigGroup.TrafficDynamics;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.config.groups.ScoringConfigGroup.ActivityParams;
import org.matsim.core.config.groups.ScoringConfigGroup.ModeParams;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.router.util.TravelTime;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.lanes.Lane;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

import com.google.inject.Key;
import com.google.inject.name.Names;

/**
 * Cars behind a truck of 10 m/s on a 1000 m link where cars drive 20 m/s (eqasim-bs#829). The car type itself is slower
 * than the link (25 m/s), so a mode whose travel times were never measured is recognised by its free-flow time of 40 s.
 */
public class TruckOvertakingTest {
	private static final Id<Link> MAIN = Id.createLinkId("main");
	private static final double TRUCK_DEPARTURE = 1000;
	private static final double CAR_DEPARTURE = 1010;

	@Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

	private record Result(Map<String, Double> leaveTimes, Map<String, Double> travelTimes) {
	}

	@Test
	public void withoutOvertakingTheCarLeavesAfterTheTruck() throws Exception {
		for (TrafficDynamics dynamics : List.of(TrafficDynamics.queue, TrafficDynamics.kinematicWaves)) {
			Result result = run(LinkDynamics.FIFO, dynamics, true, true, false);
			assertTrue(dynamics + " " + result, result.leaveTimes.get("car") >= result.leaveTimes.get("truck"));
		}
	}

	@Test
	public void withOvertakingTheCarPassesTheTruck() throws Exception {
		for (TrafficDynamics dynamics : List.of(TrafficDynamics.queue, TrafficDynamics.kinematicWaves)) {
			Result result = run(LinkDynamics.PassingQ, dynamics, true, true, false);
			assertTrue(dynamics + " " + result, result.leaveTimes.get("car") < result.leaveTimes.get("truck") - 30);
		}
	}

	/**
	 * Limit of MATSim 2026.0: QLinkLanesImpl sets a first-in-first-out queue for every lane whatever linkDynamics says.
	 * When this test fails after a MATSim update, lanes allow overtaking and ADR-0319 of eqasim-bs needs an update.
	 */
	@Test
	public void onALinkWithLanesMatsimStillKeepsTheOrderOfEntry() throws Exception {
		Result result = run(LinkDynamics.PassingQ, TrafficDynamics.kinematicWaves, true, true, true);
		assertTrue(result.toString(), result.leaveTimes.get("car") >= result.leaveTimes.get("truck"));
	}

	@Test
	public void separateTravelTimesKeepTheTruckOutOfTheCarTimeAndReachThePassengers() throws Exception {
		Result result = run(LinkDynamics.PassingQ, TrafficDynamics.kinematicWaves, true, true, false);
		assertEquals(50, result.travelTimes.get("car"), 2);
		assertEquals(100, result.travelTimes.get("truck"), 2);
		assertEquals(result.travelTimes.get("car"), result.travelTimes.get("car_passenger"), 0);
	}

	/** The truck departs two time bins later, so only the car was measured in the bin that is read. */
	@Test
	public void aTruckSeesTheDelayOfTheCarsWhereNoTruckWasMeasured() throws Exception {
		Result result = run(LinkDynamics.PassingQ, TrafficDynamics.kinematicWaves, true, true, false, 3000);
		assertEquals(50, result.travelTimes.get("car"), 2);
		assertEquals(result.travelTimes.get("car"), result.travelTimes.get("truck"), 0);
		Result without = run(LinkDynamics.PassingQ, TrafficDynamics.kinematicWaves, true, false, false, 3000);
		assertEquals(40, without.travelTimes.get("truck"), 1);
	}

	@Test
	public void aTruckNeverExpectsMoreThanItsMaximumSpeed() {
		Network network = NetworkUtils.createNetwork();
		addNetwork(network);
		VehicleType type = VehicleUtils.createVehicleType(Id.create("truck", VehicleType.class));
		type.setMaximumVelocity(10);
		var truck = VehicleUtils.createVehicle(Id.createVehicleId("truck"), type);
		Link main = network.getLinks().get(MAIN);
		TravelTime travelTime = new SlowerModeTravelTime((link, time, person, vehicle) -> 40,
				(link, time, person, vehicle) -> 50);
		assertEquals(100, travelTime.getLinkTravelTime(main, 0, null, truck), 0);
		assertEquals(50, travelTime.getLinkTravelTime(main, 0, null, null), 0);
	}

	@Test
	public void withoutTheModuleThePassengersWouldGetFreeFlowTimes() throws Exception {
		Result result = run(LinkDynamics.PassingQ, TrafficDynamics.kinematicWaves, true, false, false);
		assertEquals(50, result.travelTimes.get("car"), 2);
		assertEquals(40, result.travelTimes.get("car_passenger"), 1);
	}

	@Test
	public void aCommonTravelTimeStaysTheMeanOfAllModes() throws Exception {
		Result result = run(LinkDynamics.PassingQ, TrafficDynamics.kinematicWaves, false, true, false);
		assertEquals(75, result.travelTimes.get("car"), 2);
		assertEquals(Set.of(result.travelTimes.get("car")), Set.copyOf(result.travelTimes.values()));
	}

	@Test
	public void onlyModesWithoutVehiclesOnTheRoadAreRedirected() {
		Config config = ConfigUtils.createConfig();
		config.routing().setNetworkModes(List.of("car", "car_passenger", "motorcycle", "truck"));
		config.qsim().setMainModes(List.of("car", "truck"));
		config.travelTimeCalculator().setSeparateModes(true);
		assertEquals(Set.of("car_passenger", "motorcycle"), SeparateTravelTimesModule.roadlessModes(config));
		assertEquals(Set.of("truck"), SeparateTravelTimesModule.otherRoadModes(config));
		config.travelTimeCalculator().setSeparateModes(false);
		assertEquals(Set.of(), SeparateTravelTimesModule.roadlessModes(config));
		assertEquals(Set.of(), SeparateTravelTimesModule.otherRoadModes(config));
	}

	private Result run(LinkDynamics linkDynamics, TrafficDynamics trafficDynamics, boolean separate, boolean withModule,
			boolean lanes) throws Exception {
		return run(linkDynamics, trafficDynamics, separate, withModule, lanes, TRUCK_DEPARTURE);
	}

	private Result run(LinkDynamics linkDynamics, TrafficDynamics trafficDynamics, boolean separate, boolean withModule,
			boolean lanes, double truckDeparture) throws Exception {
		Config config = ConfigUtils.createConfig();
		config.controller().setOutputDirectory(temporaryFolder.newFolder().toPath().resolve("output").toString());
		config.controller().setLastIteration(0);
		config.controller().setCreateGraphs(false);
		config.qsim().setMainModes(List.of("car", "truck"));
		config.qsim().setLinkDynamics(linkDynamics);
		config.qsim().setTrafficDynamics(trafficDynamics);
		config.qsim().setVehiclesSource(QSimConfigGroup.VehiclesSource.fromVehiclesData);
		config.qsim().setEndTime(7200);
		config.qsim().setUseLanes(lanes);
		config.routing().setNetworkModes(List.of("car", "car_passenger", "truck"));
		config.travelTimeCalculator().setAnalyzedModesAsString("car,car_passenger,truck");
		config.travelTimeCalculator().setSeparateModes(separate);
		StrategySettings keep = new StrategySettings();
		keep.setStrategyName("KeepLastSelected");
		keep.setWeight(1);
		config.replanning().addStrategySettings(keep);
		ActivityParams activity = new ActivityParams("stay");
		activity.setScoringThisActivityAtAll(false);
		config.scoring().addActivityParams(activity);
		for (String mode : List.of("car", "car_passenger", "truck")) {
			config.scoring().addModeParams(new ModeParams(mode));
		}

		Scenario scenario = ScenarioUtils.createScenario(config);
		addNetwork(scenario.getNetwork());
		if (lanes) {
			addLanes(scenario);
		}
		addDriver(scenario, "truck", 10, truckDeparture);
		addDriver(scenario, "car", 20, CAR_DEPARTURE);

		Map<String, Double> leaveTimes = new HashMap<>();
		Controler controler = new Controler(scenario);
		if (withModule) {
			controler.addOverridingModule(new SeparateTravelTimesModule());
		}
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				for (String mode : List.of("truck", "car_passenger")) {
					addTravelDisutilityFactoryBinding(mode).to(carTravelDisutilityFactoryKey());
				}
				addEventHandlerBinding().toInstance(new LinkLeaveEventHandler() {
					@Override
					public void handleEvent(LinkLeaveEvent event) {
						if (event.getLinkId().equals(MAIN)) {
							leaveTimes.put(event.getVehicleId().toString(), event.getTime());
						}
					}
				});
			}
		});
		controler.run();

		Map<String, Double> travelTimes = new HashMap<>();
		Link main = scenario.getNetwork().getLinks().get(MAIN);
		for (String mode : config.routing().getNetworkModes()) {
			travelTimes.put(mode, controler.getInjector().getInstance(Key.get(TravelTime.class, Names.named(mode)))
					.getLinkTravelTime(main, CAR_DEPARTURE, null, null));
		}
		return new Result(leaveTimes, travelTimes);
	}

	private static void addNetwork(Network network) {
		for (int i = 0; i < 4; i++) {
			NetworkUtils.createAndAddNode(network, Id.createNodeId(i), new Coord(1000.0 * i, 0));
		}
		addLink(network, "start", 0, 1, 10);
		addLink(network, MAIN.toString(), 1, 2, 1000);
		addLink(network, "end", 2, 3, 10);
		addLink(network, "exit", 2, 0, 5000);
		addLink(network, "return", 3, 0, 5000);
	}

	private static void addLink(Network network, String id, int from, int to, double length) {
		NetworkUtils.createAndAddLink(network, Id.createLinkId(id), network.getNodes().get(Id.createNodeId(from)),
				network.getNodes().get(Id.createNodeId(to)), length, 25, 6000, 3)
				.setAllowedModes(Set.of("car", "car_passenger", "truck"));
	}

	/** Separate queues for the two successors over the last 100 m, as the OSM road preparation writes them (ADR-0235). */
	private static void addLanes(Scenario scenario) {
		var factory = scenario.getLanes().getFactory();
		var assignment = factory.createLanesToLinkAssignment(MAIN);
		Lane approach = factory.createLane(Id.create("approach", Lane.class));
		approach.setStartsAtMeterFromLinkEnd(1000);
		approach.setNumberOfRepresentedLanes(3);
		approach.setCapacityVehiclesPerHour(6000);
		for (String successor : List.of("end", "exit")) {
			Lane lane = factory.createLane(Id.create(successor, Lane.class));
			lane.setStartsAtMeterFromLinkEnd(100);
			lane.setNumberOfRepresentedLanes(successor.equals("end") ? 2 : 1);
			lane.setCapacityVehiclesPerHour(successor.equals("end") ? 4000 : 2000);
			lane.addToLinkId(Id.createLinkId(successor));
			approach.addToLaneId(lane.getId());
			assignment.addLane(lane);
		}
		assignment.addLane(approach);
		scenario.getLanes().addLanesToLinkAssignment(assignment);
	}

	private static void addDriver(Scenario scenario, String mode, double maximumVelocity, double departure) {
		VehicleType type = scenario.getVehicles().getFactory().createVehicleType(Id.create(mode, VehicleType.class));
		type.setNetworkMode(mode);
		type.setMaximumVelocity(maximumVelocity);
		scenario.getVehicles().addVehicleType(type);
		var vehicle = scenario.getVehicles().getFactory().createVehicle(Id.createVehicleId(mode), type);
		scenario.getVehicles().addVehicle(vehicle);

		var factory = scenario.getPopulation().getFactory();
		var person = factory.createPerson(Id.createPersonId(mode));
		VehicleUtils.insertVehicleIdsIntoPersonAttributes(person, Map.of(mode, vehicle.getId()));
		var plan = factory.createPlan();
		var origin = factory.createActivityFromLinkId("stay", Id.createLinkId("start"));
		origin.setEndTime(departure);
		plan.addActivity(origin);
		plan.addLeg(factory.createLeg(mode));
		plan.addActivity(factory.createActivityFromLinkId("stay", Id.createLinkId("end")));
		person.addPlan(plan);
		scenario.getPopulation().addPerson(person);
	}
}
