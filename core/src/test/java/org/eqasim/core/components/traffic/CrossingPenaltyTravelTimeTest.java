package org.eqasim.core.components.traffic;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Set;

import org.eqasim.core.components.config.EqasimConfigGroup;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.LinkEnterEvent;
import org.matsim.api.core.v01.events.LinkLeaveEvent;
import org.matsim.api.core.v01.events.VehicleEntersTrafficEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.network.Node;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.Controler;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.router.util.TravelTime;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.name.Names;

/** Planned times contain the crossing penalty wherever the simulation drives with it (eqasim-bs#772). */
public class CrossingPenaltyTravelTimeTest {
	private static final double PENALTY = 4.2;

	// MATSim keeps files of an unused controller open, which Windows refuses to delete
	@Rule
	public TemporaryFolder folder = TemporaryFolder.builder().build();

	private static Link link(Network network, String id, Node from, Node to) {
		return NetworkUtils.createAndAddLink(network, Id.createLinkId(id), from, to, 100.0, 10.0, 1800.0, 1.0);
	}

	/** before -> crossing (two links lead into it) -> after */
	private Injector injector(boolean separateModes, List<String> networkModes, Set<String> analyzedModes)
			throws Exception {
		Config config = ConfigUtils.createConfig(new EqasimConfigGroup());
		EqasimConfigGroup.get(config).setCrossingPenalty(PENALTY);
		config.controller().setLastIteration(0);
		config.controller().setOutputDirectory(folder.newFolder().toPath().resolve("output").toString());
		config.routing().setNetworkModes(networkModes);
		config.travelTimeCalculator().setSeparateModes(separateModes);
		config.travelTimeCalculator().setAnalyzedModes(analyzedModes);

		Scenario scenario = ScenarioUtils.createScenario(config);
		Network network = scenario.getNetwork();
		Node before = NetworkUtils.createAndAddNode(network, Id.createNodeId("before"), new Coord(0.0, 0.0));
		Node side = NetworkUtils.createAndAddNode(network, Id.createNodeId("side"), new Coord(100.0, 100.0));
		Node crossing = NetworkUtils.createAndAddNode(network, Id.createNodeId("crossing"), new Coord(100.0, 0.0));
		Node after = NetworkUtils.createAndAddNode(network, Id.createNodeId("after"), new Coord(200.0, 0.0));
		link(network, "into", before, crossing);
		link(network, "side", side, crossing);
		link(network, "out", crossing, after);

		Controler controller = new Controler(scenario);
		controller.addOverridingModule(new EqasimTrafficModule());
		return controller.getInjector();
	}

	private static double time(Injector injector, String mode, String link, double time, Vehicle vehicle) {
		Network network = injector.getInstance(Network.class);
		return injector.getInstance(Key.get(TravelTime.class, Names.named(mode)))
				.getLinkTravelTime(network.getLinks().get(Id.createLinkId(link)), time, null, vehicle);
	}

	@Test
	public void anEmptyLinkIntoACrossingIsPlannedWithThePenalty() throws Exception {
		for (boolean separateModes : new boolean[] { false, true }) {
			Injector injector = injector(separateModes, List.of("car", "truck"), Set.of("car"));
			for (String mode : List.of("car", "truck")) {
				assertEquals(10.0 + PENALTY, time(injector, mode, "into", 3600.0, null), 1e-9);
				assertEquals(10.0, time(injector, mode, "out", 3600.0, null), 1e-9);
			}
		}
	}

	@Test
	public void aSlowVehicleIsPlannedWithItsOwnSpeedAndThePenalty() throws Exception {
		VehicleType type = VehicleUtils.createVehicleType(Id.create("slow", VehicleType.class), "car");
		type.setMaximumVelocity(5.0);
		Vehicle slow = VehicleUtils.createVehicle(Id.createVehicleId("slow"), type);

		assertEquals(20.0 + PENALTY,
				time(injector(true, List.of("car"), Set.of("car")), "car", "into", 3600.0, slow), 1e-9);
	}

	/** The observed time was driven with the penalty, so it must not be added a second time. */
	@Test
	public void anObservedTimeStaysAsItWasDriven() throws Exception {
		for (boolean separateModes : new boolean[] { false, true }) {
			Injector injector = injector(separateModes, List.of("car"), Set.of("car"));
			injector.getInstance(Key.get(TravelTime.class, Names.named("car")));
			EventsManager events = injector.getInstance(EventsManager.class);
			Id<Vehicle> vehicle = Id.createVehicleId("v");
			events.initProcessing();
			events.processEvent(new VehicleEntersTrafficEvent(3590.0, Id.createPersonId("p"), Id.createLinkId("side"), vehicle,
					"car", 1.0));
			events.processEvent(new LinkEnterEvent(3600.0, vehicle, Id.createLinkId("into")));
			events.processEvent(new LinkLeaveEvent(3650.0, vehicle, Id.createLinkId("into")));
			events.finishProcessing();

			assertEquals(50.0, time(injector, "car", "into", 3600.0, null), 1e-9);
			assertEquals(10.0 + PENALTY, time(injector, "car", "into", 7200.0, null), 1e-9);
		}
	}
}
