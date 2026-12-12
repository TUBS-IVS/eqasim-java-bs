package org.eqasim.braunschweig.scenario;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.eqasim.core.analysis.activities.ActivityItem;
import org.eqasim.core.analysis.activities.ActivityWriter;
import org.eqasim.core.components.travel_time.TravelTimeRecorder;
import org.eqasim.core.scenario.cutter.network.RoadNetwork;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.LinkEnterEvent;
import org.matsim.api.core.v01.events.LinkLeaveEvent;
import org.matsim.api.core.v01.events.PersonArrivalEvent;
import org.matsim.api.core.v01.events.handler.LinkEnterEventHandler;
import org.matsim.api.core.v01.events.handler.LinkLeaveEventHandler;
import org.matsim.api.core.v01.events.handler.PersonArrivalEventHandler;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.core.config.groups.QSimConfigGroup;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.mobsim.qsim.QSimBuilder;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.network.algorithms.TransportModeNetworkFilter;
import org.matsim.core.network.io.NetworkWriter;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.router.DijkstraFactory;
import org.matsim.core.router.costcalculators.FreespeedTravelTimeAndDisutility;
import org.matsim.core.router.util.LeastCostPathCalculator;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.misc.OptionalTime;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitScheduleWriter;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.MatsimVehicleWriter;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

public class OsmRoadInputsIntegrationTest {
	@Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

	@Test
	public void movedScenarioRoutesAndSimulatesTruckAndTransitAcrossAChangeWindow() throws Exception {
		Path prepared = writeScenario();
		writeRoadInputs(prepared, "approach\t1\t30\t0.5\tthrough\n"
				+ "approach\t1\t30\t0.5\tbus-only\n");
		Path moved = Files.move(prepared, prepared.resolveSibling("moved"));
		Config config = ConfigUtils.loadConfig(moved.resolve("config.xml").toString());
		Scenario scenario = ScenarioUtils.loadScenario(config);
		Link approach = link(scenario.getNetwork(), "approach");
		assertTrue(config.qsim().isUseLanes());
		assertTrue(config.network().isTimeVariantNetwork());
		assertEquals(3, scenario.getLanes().getLanesToLinkAssignments().get(approach.getId()).getLanes().size());
		assertEquals(10, approach.getFreespeed(899), 0);
		assertEquals(2, approach.getFreespeed(900), 0);
		assertEquals(10, approach.getFreespeed(1800), 0);
		var roadNetwork = new RoadNetwork(scenario.getNetwork(), config.network());
		assertEquals(2, roadNetwork.getLinks().get(approach.getId()).getFreespeed(900), 0);
		var recorded = new TravelTimeRecorder(roadNetwork, 0, 2700, 900).getTravelTime();
		assertEquals(50, recorded.getLinkTravelTime(approach, 900, null, null), 0);
		assertEquals(10, recorded.getLinkTravelTime(approach, 1800, null, null), 0);

		Network trucks = NetworkUtils.createNetwork(config);
		new TransportModeNetworkFilter(scenario.getNetwork()).filter(trucks, Set.of("truck"));
		LeastCostPathCalculator router = truckRouter(trucks, config);
		assertEquals(List.of("approach", "through"), path(router, trucks, 200));
		assertEquals(List.of("detour"), path(router, trucks, 1000));
		assertEquals(List.of("approach", "through"), path(router, trucks, 1900));
		// The fixed routes exercise the changed link inside and outside the window even when a detour exists.
		addTruck(scenario, "before", 200);
		addTruck(scenario, "during", 1000);
		addTruck(scenario, "after", 1900);

		MovementEvents tracker = new MovementEvents(approach.getId());
		EventsManager events = EventsUtils.createEventsManager();
		events.addHandler(tracker);
		new QSimBuilder(config).useDefaults().build(scenario, events).run();
		assertTrue(tracker.traversals.get("during") > tracker.traversals.get("before") + 30.0);
		assertEquals(tracker.traversals.get("before"), tracker.traversals.get("after"));
		assertEquals(3, tracker.entries.get("through").size());
		assertEquals(1, tracker.entries.get("bus-only").size());
		assertEquals(1, tracker.entries.get("artificial-stop").size());
		assertEquals(List.of("before", "during", "after"), tracker.truckArrivals);
	}

	@Test
	public void freightActivitiesWithoutFacilitiesCanBeExported() throws Exception {
		Path path = temporaryFolder.newFolder().toPath().resolve("activities.csv");
		var freight = new ActivityItem(Id.createPersonId("truck"), 0, "freight_start", 0, 1000, 100, 200,
				null, Id.createLinkId("start"));
		var unlinked = new ActivityItem(Id.createPersonId("other"), 0, "freight_end", 0, 1000, 100, 200, null, null);
		new ActivityWriter(List.of(unlinked, freight), ";").write(path.toString());
		assertEquals("other;0;freight_end;0.0;1000.0;100.0;200.0;;", Files.readAllLines(path).get(1));
		assertEquals("truck;0;freight_start;0.0;1000.0;100.0;200.0;;start", Files.readAllLines(path).getLast());
	}

	@Test
	public void writerRejectsRemovedAndNonadjacentSuccessors() throws Exception {
		Path prepared = writeScenario();
		for (String successor : List.of("removed", "artificial-stop")) {
			IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
					() -> writeRoadInputs(prepared, "approach\t2\t30\t1\t" + successor + "\n"));
			assertTrue(error.getMessage(), error.getMessage().contains(successor));
		}
	}

	@Test
	public void fullLengthSplitKeepsAUniqueEntryLane() throws Exception {
		Path prepared = writeScenario();
		writeRoadInputs(prepared, "approach\t1\t100\t0.5\tthrough\napproach\t1\t100\t0.5\tbus-only\n");
		Scenario scenario = ScenarioUtils.loadScenario(ConfigUtils.loadConfig(prepared.resolve("config.xml").toString()));
		var lanes = scenario.getLanes().getLanesToLinkAssignments().get(Id.createLinkId("approach")).getLanes();
		assertEquals(1, lanes.values().stream().filter(l -> l.getStartsAtMeterFromLinkEnd() == 100).count());
	}

	@Test
	public void writerRejectsAnOmittedTruckMovement() throws Exception {
		Path prepared = writeScenario();
		var error = assertThrows(IllegalArgumentException.class,
				() -> writeRoadInputs(prepared, "approach\t2\t30\t1\tbus-only\n"));
		assertTrue(error.getMessage(), error.getMessage().contains("through"));
	}

	@Test
	public void invalidFreightAccessFlagFailsBeforeReadingInputs() {
		var error = assertThrows(IllegalArgumentException.class, () -> RunInjectFreight.main(new String[] {
				"--config-path", "unused", "--freight-csv-path", "unused", "--summary-path", "unused",
				"--respect-truck-access", "yes"}));
		assertTrue(error.getMessage(), error.getMessage().contains("respect-truck-access"));
	}

	private static void writeRoadInputs(Path directory, String laneRows) throws Exception {
		Files.writeString(directory.resolve("lanes.tsv"), laneRows);
		Files.writeString(directory.resolve("changes.tsv"),
				"approach\t900\tfreespeed_m_s\t2\napproach\t1800\tfreespeed_m_s\t10\n");
		RunWriteOsmRoadInputs.main(new String[] {"--config-path", directory.resolve("config.xml").toString(),
				"--lane-rows", "lanes.tsv", "--lane-file", "lanes.xml.gz", "--change-rows", "changes.tsv",
				"--change-file", "link_changes.xml.gz"});
		Files.delete(directory.resolve("lanes.tsv"));
		Files.delete(directory.resolve("changes.tsv"));
	}

	private Path writeScenario() throws Exception {
		Path directory = temporaryFolder.newFolder().toPath();
		Config config = ConfigUtils.createConfig();
		config.network().setInputFile("network.xml.gz");
		config.transit().setUseTransit(true);
		config.transit().setTransitScheduleFile("schedule.xml.gz");
		config.transit().setVehiclesFile("transit_vehicles.xml.gz");
		config.qsim().setStartTime(0);
		config.qsim().setEndTime(2200);
		config.qsim().setMainModes(List.of("car", "truck"));
		config.qsim().setVehiclesSource(QSimConfigGroup.VehiclesSource.fromVehiclesData);
		Scenario scenario = ScenarioUtils.createScenario(config);
		Network network = scenario.getNetwork();
		for (int i = 0; i < 7; i++) {
			NetworkUtils.createAndAddNode(network, Id.createNodeId(i), new Coord(100.0 * i, 0));
		}
		addLink(network, "start", 0, 1, 40, 1, "truck", "bus", "pt");
		addLink(network, "approach", 1, 2, 100, 2, "car", "truck", "bus", "pt");
		addLink(network, "through", 2, 3, 60, 1, "truck");
		addLink(network, "bus-only", 2, 4, 50, 1, "bus", "pt");
		addLink(network, "artificial-stop", 4, 5, 40, 1, "bus", "pt");
		addLink(network, "detour", 1, 3, 250, 1, "truck");
		addLink(network, "truck-prohibited", 1, 3, 30, 1, "car");
		addLink(network, "end", 3, 6, 40, 1, "truck");
		new NetworkWriter(network).write(directory.resolve("network.xml.gz").toString());
		addTransit(scenario);
		new TransitScheduleWriter(scenario.getTransitSchedule()).writeFile(directory.resolve("schedule.xml.gz").toString());
		new MatsimVehicleWriter(scenario.getTransitVehicles()).writeFile(directory.resolve("transit_vehicles.xml.gz").toString());
		new ConfigWriter(config).write(directory.resolve("config.xml").toString());
		return directory;
	}

	private static void addTransit(Scenario scenario) {
		var schedule = scenario.getTransitSchedule();
		var factory = schedule.getFactory();
		TransitLine line = factory.createTransitLine(Id.create("bus-line", TransitLine.class));
		schedule.addTransitLine(line);
		var start = factory.createTransitStopFacility(Id.create("start-stop", TransitStopFacility.class), new Coord(0, 0), false);
		start.setLinkId(Id.createLinkId("start"));
		schedule.addStopFacility(start);
		var end = factory.createTransitStopFacility(Id.create("end-stop", TransitStopFacility.class), new Coord(500, 0), false);
		end.setLinkId(Id.createLinkId("artificial-stop"));
		schedule.addStopFacility(end);
		var route = RouteUtils.createLinkNetworkRouteImpl(start.getLinkId(),
				List.of(Id.createLinkId("approach"), Id.createLinkId("bus-only")), end.getLinkId());
		TransitRoute service = factory.createTransitRoute(Id.create("bus-route", TransitRoute.class), route, List.of(
				factory.createTransitRouteStop(start, OptionalTime.zeroSeconds(), OptionalTime.zeroSeconds()),
				factory.createTransitRouteStop(end, OptionalTime.defined(200), OptionalTime.defined(200))), "bus");
		line.addRoute(service);
		Departure departure = factory.createDeparture(Id.create("bus-departure", Departure.class), 500);
		var vehicles = scenario.getTransitVehicles();
		VehicleType type = vehicles.getFactory().createVehicleType(Id.create("bus", VehicleType.class));
		type.setNetworkMode("bus");
		type.getCapacity().setSeats(40);
		vehicles.addVehicleType(type);
		Vehicle vehicle = vehicles.getFactory().createVehicle(Id.createVehicleId("bus"), type);
		vehicles.addVehicle(vehicle);
		departure.setVehicleId(vehicle.getId());
		service.addDeparture(departure);
	}

	private static void addTruck(Scenario scenario, String id, double time) {
		var population = scenario.getPopulation();
		var factory = population.getFactory();
		var person = factory.createPerson(Id.createPersonId(id));
		var plan = factory.createPlan();
		var origin = factory.createActivityFromLinkId("start", Id.createLinkId("start"));
		origin.setEndTime(time);
		plan.addActivity(origin);
		var leg = factory.createLeg("truck");
		var route = RouteUtils.createLinkNetworkRouteImpl(origin.getLinkId(),
				List.of(Id.createLinkId("approach"), Id.createLinkId("through")), Id.createLinkId("end"));
		var vehicles = scenario.getVehicles();
		var typeId = Id.create("truck", VehicleType.class);
		if (!vehicles.getVehicleTypes().containsKey(typeId)) {
			var type = vehicles.getFactory().createVehicleType(typeId);
			type.setNetworkMode("truck");
			vehicles.addVehicleType(type);
		}
		var vehicleId = Id.createVehicleId(id);
		vehicles.addVehicle(vehicles.getFactory().createVehicle(vehicleId, vehicles.getVehicleTypes().get(typeId)));
		VehicleUtils.insertVehicleIdsIntoPersonAttributes(person, Map.of("truck", vehicleId));
		route.setVehicleId(vehicleId);
		leg.setRoute(route);
		plan.addLeg(leg);
		plan.addActivity(factory.createActivityFromLinkId("end", Id.createLinkId("end")));
		person.addPlan(plan);
		population.addPerson(person);
	}

	private static void addLink(Network network, String id, int from, int to, double length, int lanes, String... modes) {
		NetworkUtils.createAndAddLink(network, Id.createLinkId(id), network.getNodes().get(Id.createNodeId(from)),
				network.getNodes().get(Id.createNodeId(to)), length, 10, 1800.0 * lanes, lanes).setAllowedModes(Set.of(modes));
	}

	private static Link link(Network network, String id) {
		return network.getLinks().get(Id.createLinkId(id));
	}

	private static LeastCostPathCalculator truckRouter(Network network, Config config) {
		var cost = new FreespeedTravelTimeAndDisutility(config.scoring());
		return new DijkstraFactory().createPathCalculator(network, cost, cost);
	}

	private static List<String> path(LeastCostPathCalculator router, Network network, double time) {
		return router.calcLeastCostPath(network.getNodes().get(Id.createNodeId(1)), network.getNodes().get(Id.createNodeId(3)),
				time, null, null).links.stream().map(link -> link.getId().toString()).toList();
	}

	private static final class MovementEvents implements LinkEnterEventHandler, LinkLeaveEventHandler,
			PersonArrivalEventHandler {
		final Map<String, List<Double>> entries = new HashMap<>();
		final Map<String, Double> approachEntries = new HashMap<>();
		final Map<String, Double> traversals = new HashMap<>();
		final List<String> truckArrivals = new ArrayList<>();
		final Id<Link> approach;

		MovementEvents(Id<Link> approach) {
			this.approach = approach;
		}

		@Override public void handleEvent(LinkEnterEvent event) {
			entries.computeIfAbsent(event.getLinkId().toString(), ignored -> new ArrayList<>()).add(event.getTime());
			if (approach.equals(event.getLinkId())) {
				approachEntries.put(event.getVehicleId().toString(), event.getTime());
			}
		}

		@Override public void handleEvent(LinkLeaveEvent event) {
			if (approach.equals(event.getLinkId())) {
				String vehicle = event.getVehicleId().toString();
				traversals.put(vehicle, event.getTime() - approachEntries.get(vehicle));
			}
		}

		@Override public void handleEvent(PersonArrivalEvent event) {
			if ("truck".equals(event.getLegMode())) {
				truckArrivals.add(event.getPersonId().toString());
			}
		}
	}
}
