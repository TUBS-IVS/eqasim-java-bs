package org.eqasim.braunschweig.mode_choice.costs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.eqasim.braunschweig.mode_choice.BraunschweigModeChoiceModule;
import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigCostParameters;
import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigModeParameters;
import org.eqasim.braunschweig.mode_choice.utilities.predictors.BraunschweigPersonPredictor;
import org.eqasim.braunschweig.parking.ParkingConfigGroup;
import org.eqasim.braunschweig.parking.ParkingOutcomeCounter;
import org.eqasim.braunschweig.parking.ParkingTariffs;
import org.eqasim.braunschweig.parking.ZoneParkingCarCostModel;
import org.eqasim.core.components.config.EqasimConfigGroup;
import org.eqasim.core.simulation.mode_choice.cost.CostModel;
import org.junit.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Population;
import org.matsim.api.core.v01.population.Route;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.utils.timing.TimeInterpretation;
import org.matsim.utils.objectattributes.attributable.AttributesImpl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The cost per kilometre of the person's own car (module braunschweigDrivingCosts, eqasim-bs#930). */
public class DrivingCostTest {
	private static final double TOLERANCE = 1e-12;

	private static Config config(boolean enabled) {
		Config config = ConfigUtils.createConfig();
		if (enabled) {
			DrivingCostConfigGroup group = new DrivingCostConfigGroup();
			group.setEnabled("true");
			config.addModule(group);
		}
		return config;
	}

	private static BraunschweigCostParameters costParameters() {
		BraunschweigCostParameters parameters = new BraunschweigCostParameters();
		parameters.carCost_EUR_km = 0.2;
		return parameters;
	}

	private static Person person(String id, Object cost) {
		Person person = PopulationUtils.getFactory().createPerson(Id.createPersonId(id));
		person.getAttributes().putAttribute("householdIncome", 3000.0);
		if (cost != null) {
			person.getAttributes().putAttribute(DrivingCost.ATTRIBUTE, cost);
		}
		return person;
	}

	/** The plain and the zone parking car cost model for one car trip of 10 km that ends outside every parking zone. */
	private static List<Double> costsOfTenKilometres(boolean enabled, Person person) throws Exception {
		Config config = config(enabled);
		DrivingCost drivingCost = new DrivingCost(config, costParameters());
		TimeInterpretation time = TimeInterpretation.create(config);
		ObjectNode tariffs = (ObjectNode) new ObjectMapper().readTree(
				Path.of(DrivingCostTest.class.getResource("/parking/parking_tariffs_fixture.json").toURI()).toFile());
		ParkingConfigGroup parking = new ParkingConfigGroup();
		parking.setEnabled("true");
		parking.setTariffsPath("parking_tariffs_fixture.json");
		List<CostModel> models = List.of(
				new BraunschweigCarCostModel(costParameters(), new BraunschweigPersonPredictor(), time, drivingCost),
				new ZoneParkingCarCostModel(drivingCost, time, ParkingTariffs.parse(tariffs), new ParkingOutcomeCounter(),
						parking));

		Activity origin = PopulationUtils.createActivityFromCoord("home", new Coord(0, 0));
		Activity destination = PopulationUtils.createActivityFromCoord("work", new Coord(10000, 0));
		DiscreteModeChoiceTrip trip = new DiscreteModeChoiceTrip(origin, destination, TransportMode.car, List.of(), 0, 0, 0,
				new AttributesImpl());
		Leg leg = PopulationUtils.createLeg(TransportMode.car);
		Route route = RouteUtils.createGenericRouteImpl(Id.createLinkId("from"), Id.createLinkId("to"));
		route.setDistance(10000.0);
		leg.setRoute(route);
		return models.stream().map(model -> model.calculateCost_MU(person, trip, List.of(leg))).toList();
	}

	/** A general rate set by hand would be logged as set and never used (a price trial that seems to have no effect). */
	@Test
	public void aGeneralRateSetBesideTheModuleIsRefused() {
		BraunschweigCostParameters changed = costParameters();
		changed.carCost_EUR_km = 0.3;
		String message = assertThrows(IllegalStateException.class, () -> new DrivingCost(config(true), changed)).getMessage();
		assertTrue(message, message.contains("carCost_EUR_km") && message.contains("0.3"));
		assertEquals(0.3, new DrivingCost(config(false), changed).perKm(person("p", 0.130)), TOLERANCE);
	}

	@Test
	public void theOwnCarSetsTheDrivingCost() throws Exception {
		for (double cost : costsOfTenKilometres(true, person("p", 0.130))) {
			assertEquals(1.30, cost, TOLERANCE);
		}
		// A company car whose energy the employer pays costs nothing per kilometre.
		for (double cost : costsOfTenKilometres(true, person("p", 0.0))) {
			assertEquals(0.0, cost, TOLERANCE);
		}
	}

	@Test
	public void withoutTheModuleEveryCarCostsTheGeneralRate() throws Exception {
		for (double cost : costsOfTenKilometres(false, person("p", 0.130))) {
			assertEquals(2.00, cost, TOLERANCE);
		}
	}

	@Test
	public void aMissingOrImpossibleCostIsRefused() {
		DrivingCost drivingCost = new DrivingCost(config(true), costParameters());
		for (Object value : new Object[] { null, -0.1, Double.NaN, Double.POSITIVE_INFINITY, 1.01, "0.13", 1 }) {
			Person person = person("refused-person", value);
			Population population = PopulationUtils.createPopulation(ConfigUtils.createConfig());
			population.addPerson(person);
			for (Runnable read : List.<Runnable> of(() -> drivingCost.perKm(person),
					() -> new DrivingCostPopulationCheck(population).notifyStartup(new StartupEvent(null)))) {
				IllegalStateException error = assertThrows(String.valueOf(value), IllegalStateException.class, read::run);
				assertTrue(error.getMessage(), error.getMessage().contains("refused-person")
						&& error.getMessage().contains(String.valueOf(value == null ? "missing" : value)));
			}
		}
	}

	/** Injected trucks have no attribute and no car; only the check at the start lets them pass. */
	@Test
	public void theCheckSkipsFreightAgentsAndCountsThem() {
		Population population = PopulationUtils.createPopulation(ConfigUtils.createConfig());
		population.addPerson(person("a", 0.1));
		population.addPerson(person("b", 0.2));
		Person truck = person("truck", null);
		PopulationUtils.putSubpopulation(truck, "freight");
		population.addPerson(truck);

		List<String> lines = new ArrayList<>();
		var appender = new AbstractAppender("driving-cost-test", null, null, false, null) {
			@Override
			public void append(LogEvent event) {
				lines.add(event.getMessage().getFormattedMessage());
			}
		};
		appender.start();
		Logger logger = (Logger) LogManager.getLogger(DrivingCostPopulationCheck.class);
		logger.addAppender(appender);
		try {
			new DrivingCostPopulationCheck(population).notifyStartup(new StartupEvent(null));
		} finally {
			logger.removeAppender(appender);
			appender.stop();
		}
		assertEquals(1, lines.size());
		for (String fragment : List.of("2 persons checked", "0.1500 EUR/km", "1 freight persons skipped")) {
			assertTrue(lines.getFirst(), lines.getFirst().contains(fragment));
		}
		assertThrows(IllegalStateException.class, () -> new DrivingCost(config(true), costParameters()).perKm(truck));
	}

	@Test
	public void theShiftMovesTheConstantOfTheCarOnly() throws Exception {
		Config config = config(true);
		((DrivingCostConfigGroup) config.getModules().get(DrivingCostConfigGroup.GROUP_NAME)).setCarConstantShift_u(-0.2);
		BraunschweigModeChoiceModule module = new BraunschweigModeChoiceModule(new CommandLine.Builder(new String[0]).build());

		BraunschweigModeParameters shifted = module.provideModeChoiceParameters(new EqasimConfigGroup(), config);

		ObjectMapper mapper = new ObjectMapper();
		ObjectNode expected = mapper.valueToTree(BraunschweigModeParameters.buildDefault());
		((ObjectNode) expected.get("car")).put("alpha_u", 0.4 - 0.2);
		assertEquals(expected, mapper.valueToTree(shifted));

		DrivingCostConfigGroup group = new DrivingCostConfigGroup();
		for (double value : new double[] { Double.NaN, Double.POSITIVE_INFINITY }) {
			assertThrows(IllegalArgumentException.class, () -> group.setCarConstantShift_u(value));
		}
	}
}
