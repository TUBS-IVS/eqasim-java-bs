package org.eqasim.core.simulation.mode_choice.mode_chain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.io.FileUtils;
import org.eqasim.TestConfigurator;
import org.eqasim.core.components.config.EqasimConfigGroup;
import org.eqasim.core.components.raptor.EqasimRaptorConfigGroup;
import org.eqasim.core.misc.InjectorBuilder;
import org.eqasim.core.scenario.config.GenerateConfig;
import org.eqasim.core.simulation.EqasimConfigurator;
import org.eqasim.core.simulation.mode_choice.AbstractEqasimExtension;
import org.eqasim.core.simulation.mode_choice.EqasimModeChoiceModule;
import org.eqasim.core.simulation.termination.EqasimTerminationConfigGroup;
import org.junit.After;
import org.junit.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Node;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contribs.discrete_mode_choice.components.constraints.VehicleTourConstraint;
import org.matsim.contribs.discrete_mode_choice.components.tour_finder.TourFinder;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceModel;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.constraints.AbstractTourConstraint;
import org.matsim.contribs.discrete_mode_choice.model.constraints.CompositeTourConstraintFactory;
import org.matsim.contribs.discrete_mode_choice.model.mode_availability.ModeAvailability;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.DefaultModeChainGenerator;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.ModeChainGeneratorFactory;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourBasedModel;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourConstraintFactory;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourEstimator;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourFilter;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.candidates.DefaultTripCandidate;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.candidates.TripCandidate;
import org.matsim.contribs.discrete_mode_choice.model.utilities.UtilitySelectorFactory;
import org.matsim.contribs.discrete_mode_choice.modules.EstimatorModule;
import org.matsim.contribs.discrete_mode_choice.modules.ModeAvailabilityModule;
import org.matsim.contribs.discrete_mode_choice.modules.ModelModule.ModelType;
import org.matsim.contribs.discrete_mode_choice.modules.SelectorModule;
import org.matsim.contribs.discrete_mode_choice.modules.config.DiscreteModeChoiceConfigGroup;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.timing.TimeInterpretation;
import org.matsim.core.utils.timing.TimeInterpretationModule;
import org.matsim.facilities.ActivityFacility;
import org.matsim.utils.objectattributes.attributable.AttributesImpl;

import com.google.inject.Injector;

/** The model of an eqasim run chooses like the DMC contrib's tour model, but does not build the chains of its vehicle rule. */
public class VehicleModeChainWiringTest {
	private static final String COUNTING = "Counting";
	private static final String FIXTURE = "Fixture";
	private static final int TRIPS = 6;

	private final AtomicInteger checkedChains = new AtomicInteger();

	@After
	public void tearDown() throws IOException {
		FileUtils.deleteDirectory(new File("simulation_output"));
	}

	@Test
	public void choosesLikeTheContribFromFarFewerChains() throws Exception {
		Injector injector = injector();
		DiscreteModeChoiceModel model = injector.getInstance(DiscreteModeChoiceModel.class);
		var contrib = new TourBasedModel(injector.getInstance(TourEstimator.class),
				injector.getInstance(ModeAvailability.class), injector.getInstance(TourConstraintFactory.class),
				injector.getInstance(TourFinder.class), injector.getInstance(TourFilter.class),
				injector.getInstance(UtilitySelectorFactory.class), new DefaultModeChainGenerator.Factory(),
				DiscreteModeChoiceModel.FallbackBehaviour.EXCEPTION, injector.getInstance(TimeInterpretation.class));

		int persons = 200;
		int drivers = 0;
		int checkedByTheModel = 0;
		for (int number = 0; number < persons; number++) {
			Person person = PopulationUtils.getFactory().createPerson(Id.createPersonId(number));
			checkedChains.set(0);
			List<String> expected = modes(contrib.chooseModes(person, trips(number), new Random(0)));
			assertEquals("the contrib checks all combinations of four modes", (int) Math.pow(4, TRIPS), checkedChains.get());
			checkedChains.set(0);
			assertEquals(expected, modes(model.chooseModes(person, trips(number), new Random(0))));
			checkedByTheModel += checkedChains.get();
			drivers += expected.contains("car") ? 1 : 0;
		}
		assertTrue("cars are chosen " + drivers, drivers > 20 && drivers < persons);
		assertTrue("checked chains " + checkedByTheModel, checkedByTheModel < persons * Math.pow(4, TRIPS) / 10);
	}

	/** The stock vehicle rule from home, which counts the chains that it has to check. */
	private final class CountingRule extends AbstractTourConstraint implements VehicleRuleByTour {
		private final VehicleTourConstraint rule = new VehicleTourConstraint(List.of("bike", "car"),
				Id.create(0, ActivityFacility.class));

		@Override
		public boolean validateBeforeEstimation(List<DiscreteModeChoiceTrip> tour, List<String> chain,
				List<List<String>> previous) {
			checkedChains.incrementAndGet();
			return rule.validateBeforeEstimation(tour, chain, previous);
		}

		@Override
		public Optional<VehicleTourConstraint> vehicleRule(List<DiscreteModeChoiceTrip> tour) {
			return Optional.of(rule);
		}
	}

	@Test
	public void findsTheRuleAloneAmongOthersAndByTour() {
		TourConstraintFactory rule = (person, trips, modes) -> new VehicleTourConstraint(List.of("car"), null);
		TourConstraintFactory byTour = (person, trips, modes) -> new CountingRule();
		TourConstraintFactory other = (person, trips, modes) -> new AbstractTourConstraint() {
		};
		assertTrue(usesTheRule(rule));
		assertTrue(usesTheRule(byTour));
		assertTrue(usesTheRule(new CompositeTourConstraintFactory(List.of(other, rule))));
		assertTrue(usesTheRule(new CompositeTourConstraintFactory(List.of(other, byTour))));
		assertFalse(usesTheRule(other));
		assertFalse(usesTheRule(new CompositeTourConstraintFactory(List.of(other))));
	}

	private static boolean usesTheRule(TourConstraintFactory constraints) {
		var chains = new VehicleModeChains(constraints, new DefaultModeChainGenerator.Factory());
		Person person = PopulationUtils.getFactory().createPerson(Id.createPersonId("person"));
		chains.createConstraint(person, trips(0), List.of("car", "walk"));
		return chains.createModeChainGenerator(List.of("car", "walk"), person,
				trips(0)) instanceof VehicleModeChainGenerator;
	}

	/** Another generator may build other chains than the contrib's default. */
	@Test
	public void leavesAnotherGeneratorInCharge() {
		var generator = new DefaultModeChainGenerator(List.of("walk"), TRIPS);
		var chains = new VehicleModeChains((person, trips, modes) -> new CountingRule(), (modes, person, trips) -> generator);
		Person person = PopulationUtils.getFactory().createPerson(Id.createPersonId("person"));
		chains.createConstraint(person, trips(0), List.of("car"));
		assertSame(generator, chains.createModeChainGenerator(List.of("car"), person, trips(0)));
	}

	/** The generator must never use the rule of another person's plan. */
	@Test
	public void refusesChainsWithoutTheConstraintOfThePerson() {
		var chains = new VehicleModeChains((person, trips, modes) -> new CountingRule(),
				new DefaultModeChainGenerator.Factory());
		Person first = PopulationUtils.getFactory().createPerson(Id.createPersonId("first"));
		Person second = PopulationUtils.getFactory().createPerson(Id.createPersonId("second"));
		chains.createConstraint(first, trips(0), List.of("car"));
		assertThrows(IllegalStateException.class, () -> chains.createModeChainGenerator(List.of("car"), second, trips(0)));
	}

	/** One tour from home to five activities at three other places and back. */
	private static List<DiscreteModeChoiceTrip> trips(int seed) {
		Random random = new Random(seed);
		List<Activity> activities = new ArrayList<>();
		for (int index = 0; index <= TRIPS; index++) {
			boolean home = index == 0 || index == TRIPS;
			int place = home ? 0 : 1 + random.nextInt(3);
			Activity activity = PopulationUtils.createActivityFromCoord(home ? "home" : "other", null);
			activity.setFacilityId(Id.create(place, ActivityFacility.class));
			activity.setEndTime(6 * 3600 + 3600 * index);
			activities.add(activity);
		}
		List<DiscreteModeChoiceTrip> trips = new ArrayList<>();
		for (int index = 0; index < TRIPS; index++) {
			trips.add(new DiscreteModeChoiceTrip(activities.get(index), activities.get(index + 1), "walk", List.of(), 0, 0,
					index, new AttributesImpl()));
		}
		return trips;
	}

	private static List<String> modes(List<TripCandidate> candidates) {
		return candidates.stream().map(TripCandidate::getMode).toList();
	}

	private Injector injector() throws Exception {
		Config config = ConfigUtils.createConfig();
		new GenerateConfig(new CommandLine.Builder(new String[] {}).build(), "", 1.0, 1, 1).run(config);
		config.addModule(new EqasimRaptorConfigGroup());
		config.removeModule(EqasimTerminationConfigGroup.GROUP_NAME);
		EqasimConfigGroup.get(config).setEstimator("walk", EqasimModeChoiceModule.ZERO_ESTIMATOR_NAME);
		EqasimConfigGroup.get(config).setEstimator("bike", EqasimModeChoiceModule.ZERO_ESTIMATOR_NAME);

		var dmc = DiscreteModeChoiceConfigGroup.getOrCreate(config);
		dmc.setModelType(ModelType.Tour);
		dmc.setSelector(SelectorModule.MAXIMUM);
		dmc.setTourEstimator(EstimatorModule.CUMULATIVE);
		dmc.setTripEstimator(FIXTURE);
		dmc.setModeAvailability(ModeAvailabilityModule.DEFAULT);
		dmc.getDefaultModeAvailabilityConfig().setAvailableModes(List.of("bike", "car", "pt", "walk"));
		dmc.setTourConstraints(List.of(COUNTING));
		dmc.setTourFilters(List.of());

		EqasimConfigurator configurator = new TestConfigurator();
		Scenario scenario = ScenarioUtils.createScenario(config);
		// One link avoids the assertion in NetworkRoutingInclAccessEgressModule
		Node node = scenario.getNetwork().getFactory().createNode(Id.createNodeId("node"), new Coord(0.0, 0.0));
		Link link = scenario.getNetwork().getFactory().createLink(Id.createLinkId("link"), node, node);
		link.setAllowedModes(Set.of("car"));
		scenario.getNetwork().addNode(node);
		scenario.getNetwork().addLink(link);
		return new InjectorBuilder(scenario, configurator).addOverridingModules(configurator.getModules(config))
				.addOverridingModule(new TimeInterpretationModule()).addOverridingModule(new AbstractEqasimExtension() {
					@Override
					protected void installEqasimExtension() {
						// Utilities without any order, but the same for each request of a trip and mode
						bindTripEstimator(FIXTURE).toInstance((person, mode, trip, previous) -> new DefaultTripCandidate(
								new Random((person.getId() + mode + trip.getIndex()).hashCode()).nextDouble()
										+ (mode.equals("car") ? 0.2 : 0.0), mode, 600.0));
						bindTourConstraintFactory(COUNTING).toInstance((person, trips, modes) -> new CountingRule());
					}
				}).build();
	}
}
