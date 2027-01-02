package org.eqasim.braunschweig.household;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.eqasim.braunschweig.BraunschweigConfigurator;
import org.eqasim.braunschweig.fares.zonal.FareOutcomeCounter;
import org.eqasim.braunschweig.fares.zonal.VrbFareConfigGroup;
import org.eqasim.braunschweig.fares.zonal.VrbZoneFareCostModel;
import org.eqasim.braunschweig.mode_choice.BraunschweigModeChoiceModule;
import org.eqasim.braunschweig.mode_choice.constraints.BorderTourVehicleConstraint;
import org.eqasim.braunschweig.mode_choice.constraints.SameFacilityLeisureTripConstraint;
import org.eqasim.braunschweig.mode_choice.constraints.StrollTripConstraint;
import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigModeParameters;
import org.eqasim.braunschweig.parking.ParkingConfigGroup;
import org.eqasim.braunschweig.parking.ParkingOutcomeCounter;
import org.eqasim.braunschweig.parking.ZoneParkingCarCostModel;
import org.eqasim.braunschweig.scenario.RunAdaptConfig;
import org.eqasim.core.scenario.config.GenerateConfig;
import org.eqasim.core.simulation.mode_choice.epsilon.GumbelEpsilonProvider;
import org.eqasim.core.simulation.mode_choice.filters.FilteredTripCounter;
import org.eqasim.core.simulation.mode_choice.filters.KeptTripElements;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.contribs.discrete_mode_choice.components.tour_finder.TourFinder;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceModel;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourCandidate;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourEstimator;
import org.matsim.contribs.discrete_mode_choice.modules.ConstraintModule;
import org.matsim.contribs.discrete_mode_choice.modules.EstimatorModule;
import org.matsim.contribs.discrete_mode_choice.modules.SelectorModule;
import org.matsim.contribs.discrete_mode_choice.modules.config.DiscreteModeChoiceConfigGroup;
import org.matsim.contribs.discrete_mode_choice.replanning.DiscreteModeChoiceAlgorithm;
import org.matsim.contribs.discrete_mode_choice.replanning.TripListConverter;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.population.PersonUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.router.TripRouter;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.routes.DefaultTransitPassengerRoute;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

import com.google.inject.Injector;

/** Real regional DMC and tariff bindings. Only the routes are supplied by the fixture. */
public class HouseholdDayChoiceTest {
	private static final long SEED = 1234;
	private static final Id<TransitLine> LINE = Id.create("line", TransitLine.class);
	private static final Id<TransitRoute> ROUTE = Id.create("route", TransitRoute.class);

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	/** Every request that reached the routing modules of the fixture. */
	private final List<String> routed = new ArrayList<>();
	private double carTravelTime_s = 1800;

	@Test
	public void unrestrictedComparisonEqualsOrdinaryChoiceWithoutTheDayTicketCap() throws Exception {
		Injector injector = injector(false, false);
		assertEquals(EstimatorModule.CUMULATIVE,
				injector.getInstance(DiscreteModeChoiceConfigGroup.class).getTourEstimator());
		Plan plan = day();
		var choice = injector.getInstance(HouseholdDayChoice.class);
		var result = choice.evaluate(plan.getPerson(), plan, Set.of(), Map.of());
		new DiscreteModeChoiceAlgorithm(new Random(SEED), injector.getInstance(DiscreteModeChoiceModel.class),
				PopulationUtils.getFactory(), new TripListConverter()).run(plan);
		assertEquals(List.of("car", "car", "car", "car"), modes(plan));
		assertEquals(modes(plan), modes(result.plan()));
		assertEquals((double) plan.getAttributes().getAttribute("utility"), result.utility(), 0.0);
		assertEquals(directUtility(injector, result.plan()), result.utility(), 1e-10);
	}

	@Test
	public void keepsTheInputAndUsesOnlyChosenToursWithTheSameShocksAcrossRefusals() throws Exception {
		Injector injector = injector();
		HouseholdDayChoice choice = injector.getInstance(HouseholdDayChoice.class);
		Plan input = day();
		Person person = input.getPerson();
		input.setScore(-123.0);
		input.getAttributes().putAttribute("utility", -321.0);

		var open = choice.evaluate(person, input, Set.of(), Map.of());
		var morning = choice.evaluate(person, input, Set.of(0, 1), Map.of());
		var transit = choice.evaluate(person, input, Set.of(0, 1, 2, 3), Map.of());
		assertEquals(List.of("car", "car", "car", "car"), modes(open.plan()));
		assertEquals(List.of("pt", "pt", "car", "car"), modes(morning.plan()));
		assertEquals(List.of("pt", "pt", "pt", "pt"), modes(transit.plan()));
		assertEquals(morning.utility(), choice.evaluate(person, input, Set.of(1, 0), Map.of()).utility(), 0.0);
		assertEquals(open.utility(), choice.evaluate(person, input, Set.of(), Map.of()).utility(), 0.0);
		assertSame(input, person.getSelectedPlan());
		assertSame(person, morning.plan().getPerson());
		assertNotSame(input.getPlanElements().getFirst(), morning.plan().getPlanElements().getFirst());
		assertEquals(List.of("walk", "walk", "walk", "walk"), modes(input));
		assertEquals(-321.0, input.getAttributes().getAttribute("utility"));
		assertEquals(-123.0, input.getScore(), 0.0);

		for (var result : List.of(open, morning, transit)) {
			assertTrue(TripStructureUtils.getLegs(result.plan()).stream().allMatch(leg -> leg.getRoute() != null));
			assertEquals(directUtility(injector, result.plan()), result.utility(), 1e-10);
		}

		// Four city rail trips of ten minutes. The two later trips add no cash after the day ticket
		// (EUR 7.20) is reached. Distance and income are exactly the model's reference values.
		var parameters = injector.getInstance(BraunschweigModeParameters.class);
		double pt = parameters.pt.alpha_u + parameters.braunschweigPt.betaDrivingPermit_u
				+ parameters.pt.betaInVehicleTime_u_min * 10;
		var shocks = new GumbelEpsilonProvider(SEED, 1.0);
		double expected = pt * 4 + parameters.betaCost_u_MU * 7.20;
		for (int i = 0; i < 4; i++) {
			expected += shocks.getEpsilon(person.getId(), i, "pt");
		}
		assertEquals(expected, transit.utility(), 1e-10);
	}

	/** Independently ask the configured tour estimator for just the selected chains, in order. */
	private static double directUtility(Injector injector, Plan candidate) {
		var estimator = injector.getInstance(TourEstimator.class);
		var trips = new TripListConverter().convert(candidate);
		List<TourCandidate> previous = new ArrayList<>();
		double utility = 0;
		for (var tour : injector.getInstance(TourFinder.class).findTours(trips)) {
			tour.getFirst().setDepartureTime(tour.getFirst().getOriginActivity().getEndTime().seconds());
			var modes = tour.stream().map(trip -> trip.getInitialMode()).toList();
			TourCandidate selected = estimator.estimateTour(candidate.getPerson(), modes, tour, previous);
			previous.add(selected);
			utility += selected.getUtility();
		}
		return utility;
	}

	@Test
	public void pricesTheAssignedCarPerTripWithoutLeakingToOtherDaysOrChangingThePerson() throws Exception {
		Injector injector = injector();
		var choice = injector.getInstance(HouseholdDayChoice.class);
		Plan input = day();
		Person person = input.getPerson();
		person.getAttributes().putAttribute(ZoneParkingCarCostModel.EV_EXEMPT_ATTRIBUTE, true);
		for (int index : List.of(2, 6)) {
			input.getPlanElements().get(index).getAttributes()
					.putAttribute(ZoneParkingCarCostModel.ZONE_ATTRIBUTE, "fx_ev_street_v3");
		}
		// In the tariff fixture, both stays of 60 minutes are EUR 1.80 each or free for an exempt car.
		double both = choice.evaluate(person, input, Set.of(), Map.of(0, true, 2, true)).utility();
		double mixed = choice.evaluate(person, input, Set.of(), Map.of(0, false, 2, true)).utility();
		double neither = choice.evaluate(person, input, Set.of(), Map.of(0, false, 2, false)).utility();
		double price = injector.getInstance(BraunschweigModeParameters.class).betaCost_u_MU * 1.80;
		assertEquals(price, mixed - both, 1e-10);
		assertEquals(price, neither - mixed, 1e-10);
		assertEquals(both, choice.evaluate(person, input, Set.of(), Map.of()).utility(), 0.0);
		assertEquals(Boolean.TRUE, person.getAttributes().getAttribute(ZoneParkingCarCostModel.EV_EXEMPT_ATTRIBUTE));
		assertTrue(injector.getInstance(ParkingOutcomeCounter.class).snapshotAndReset().isEmpty());
	}

	@Test
	public void speculativeDaysDoNotChangeSharedReportsAndTheNextOrdinaryDayStillCounts() throws Exception {
		Injector injector = injector(true);
		Plan input = borderDay();
		var choice = injector.getInstance(HouseholdDayChoice.class);
		choice.evaluate(input.getPerson(), input, Set.of(2, 3), Map.of());
		assertCounts(injector, 0);
		assertTrue(injector.getInstance(FareOutcomeCounter.class).snapshotAndReset().isEmpty());
		assertTrue(injector.getInstance(ParkingOutcomeCounter.class).snapshotAndReset().isEmpty());

		new DiscreteModeChoiceAlgorithm(new Random(SEED), injector.getInstance(DiscreteModeChoiceModel.class),
				PopulationUtils.getFactory(), new TripListConverter()).run(input);
		assertCounts(injector, 1);
		assertTrue(FareOutcomeCounter.quoteTotal(injector.getInstance(FareOutcomeCounter.class).snapshotAndReset()) > 0);
		assertFalse(injector.getInstance(ParkingOutcomeCounter.class).snapshotAndReset().isEmpty());
	}

	private static void assertCounts(Injector injector, int days) {
		assertEquals(4L * days, injector.getInstance(FilteredTripCounter.class).getNumberOfTrips());
		assertEquals(2L * days, injector.getInstance(FilteredTripCounter.class).getNumberOfKeptTrips());
		assertEquals(2L * days, injector.getInstance(BorderTourVehicleConstraint.Factory.class).getBorderTourVehicleTrips());
		assertEquals(4L * days, injector.getInstance(StrollTripConstraint.Factory.class).getTrips());
		assertEquals(4L * days, injector.getInstance(SameFacilityLeisureTripConstraint.Factory.class).getTrips());
	}

	@Test
	public void standalonePreservesFilteredRoutesAndRejectsAnImpossibleRefusalEvenForAHiddenCar() throws Exception {
		Injector injector = injector(true);
		var choice = injector.getInstance(HouseholdDayChoice.class);
		Plan input = borderDay();
		Leg original = TripStructureUtils.getLegs(input).getFirst();
		original.getAttributes().putAttribute("marker", new ArrayList<>(List.of("original")));
		var result = choice.evaluate(input.getPerson(), input, Set.of(2, 3), Map.of());
		assertEquals(List.of("car", "car", "pt", "pt"), modes(result.plan()));
		assertEquals(directUtility(injector, result.plan()), result.utility(), 1e-10);
		Leg kept = TripStructureUtils.getLegs(result.plan()).getFirst();
		assertEquals(1234.0, kept.getRoute().getDistance(), 0.0);
		kept.getRoute().setDistance(100);
		assertEquals(1234.0, original.getRoute().getDistance(), 0.0);
		((List<?>) kept.getAttributes().getAttribute("marker")).clear();
		assertEquals(List.of("original"), original.getAttributes().getAttribute("marker"));

		assertThrows(HouseholdDayChoice.NoFeasibleDayException.class,
				() -> choice.evaluate(input.getPerson(), input, Set.of(0), Map.of()));
		original.setRoutingMode("pt");
		assertThrows(HouseholdDayChoice.NoFeasibleDayException.class,
				() -> choice.evaluate(input.getPerson(), input, Set.of(0), Map.of()));
	}

	private static Plan borderDay() {
		Plan plan = day();
		((Activity) plan.getPlanElements().get(2)).setType("outside");
		for (var trip : TripStructureUtils.getTrips(plan).subList(0, 2)) {
			Leg leg = trip.getLegsOnly().getFirst();
			leg.setMode("car");
			leg.setRoutingMode("car");
			leg.setTravelTime(1800);
			leg.setRoute(RouteUtils.createLinkNetworkRouteImpl(trip.getOriginActivity().getLinkId(),
					trip.getDestinationActivity().getLinkId()));
			leg.getRoute().setDistance(1234);
			leg.getRoute().setTravelTime(1800);
		}
		return plan;
	}

	@Test
	public void rejectsInvalidTripReferencesInsteadOfEvaluatingADifferentDay() throws Exception {
		var choice = injector().getInstance(HouseholdDayChoice.class);
		Plan input = day();
		assertThrows(IllegalArgumentException.class,
				() -> choice.evaluate(input.getPerson(), input, Set.of(4), Map.of()));
		assertThrows(IllegalArgumentException.class,
				() -> choice.evaluate(input.getPerson(), input, Set.of(), Map.of(-1, false)));
	}

	@Test
	public void rejectsAnUnwiredEmbargoAndASelectorThatDrawsAgain() throws Exception {
		Injector injector = injector();
		Config config = injector.getInstance(Config.class);
		var model = injector.getInstance(DiscreteModeChoiceModel.class);
		var population = injector.getInstance(Scenario.class).getPopulation();
		var dmc = DiscreteModeChoiceConfigGroup.getOrCreate(config);
		dmc.setTourConstraints(List.of(ConstraintModule.VEHICLE_CONTINUITY));
		assertThrows(IllegalStateException.class,
				() -> new HouseholdDayChoice(config, model, population, new TripListConverter()));
		dmc.setTourConstraints(List.of(ConstraintModule.VEHICLE_CONTINUITY, ConstraintModule.FROM_TRIP_BASED));
		dmc.setSelector(SelectorModule.MULTINOMIAL_LOGIT);
		assertThrows(IllegalStateException.class,
				() -> new HouseholdDayChoice(config, model, population, new TripListConverter()));
	}

	@Test
	public void anEarlierArrivalChangesDepartureOnTheNextTourAndDoesNotContaminateTheNextEvaluation()
			throws Exception {
		var choice = injector().getInstance(HouseholdDayChoice.class);
		Plan input = day();
		((Activity) input.getPlanElements().get(2)).setEndTime(34500);
		((Activity) input.getPlanElements().get(4)).setEndTime(34800);
		var open = choice.evaluate(input.getPerson(), input, Set.of(), Map.of());
		var morning = choice.evaluate(input.getPerson(), input, Set.of(0, 1), Map.of());
		// The first two trips take 1800 s each by car, 600 s each by rail. Both overrun the activity ends.
		assertEquals(37800, TripStructureUtils.getLegs(open.plan()).get(2).getDepartureTime().seconds(), 0.0);
		assertEquals(35400, TripStructureUtils.getLegs(morning.plan()).get(2).getDepartureTime().seconds(), 0.0);
		assertEquals(open.utility(), choice.evaluate(input.getPerson(), input, Set.of(), Map.of()).utility(), 0.0);
	}

	@Test
	public void assigningTheReturnedRouteCannotChangeAReusedRoutingResultOrAnInputAttribute() throws Exception {
		var choice = injector().getInstance(HouseholdDayChoice.class);
		Plan input = day();
		double[] values = { 7.0 };
		input.getPlanElements().getFirst().getAttributes().putAttribute("values", values);
		Plan first = choice.evaluate(input.getPerson(), input, Set.of(), Map.of()).plan();
		Plan second = choice.evaluate(input.getPerson(), input, Set.of(), Map.of()).plan();
		NetworkRoute firstRoute = (NetworkRoute) TripStructureUtils.getLegs(first).getFirst().getRoute();
		NetworkRoute secondRoute = (NetworkRoute) TripStructureUtils.getLegs(second).getFirst().getRoute();
		firstRoute.setVehicleId(Id.createVehicleId("assigned"));
		assertNull(secondRoute.getVehicleId());
		((double[]) first.getPlanElements().getFirst().getAttributes().getAttribute("values"))[0] = 9.0;
		assertEquals(7.0, values[0], 0.0);
	}

	@Test
	public void aPinnedBorderLegWithNoFeasibleChoiceIsReportedSeparatelyFromDataErrors() throws Exception {
		var choice = injector(true).getInstance(HouseholdDayChoice.class);
		Plan input = day();
		((Activity) input.getPlanElements().get(4)).setType("outside");
		Leg first = TripStructureUtils.getLegs(input).getFirst();
		first.setMode("car");
		first.setRoutingMode("car");
		var failure = assertThrows(HouseholdDayChoice.NoFeasibleDayException.class,
				() -> choice.evaluate(input.getPerson(), input, Set.of(0), Map.of()));
		assertTrue(failure.getCause() instanceof DiscreteModeChoiceModel.NoFeasibleChoiceException);
		assertFalse(HouseholdDayChoice.isEvaluating());
	}

	@Test
	public void loopReroutesFilteredTripsWithItsExistingPolicyWithoutRecordingTrialReroutes() throws Exception {
		Injector injector = injector();
		var choice = injector.getInstance(HouseholdDayChoice.class);
		Plan input = borderDay();
		var result = choice.evaluate(input.getPerson(), input, Set.of(2, 3), Map.of());
		assertEquals(List.of("car", "car", "pt", "pt"), modes(result.plan()));
		assertEquals(4400.0, TripStructureUtils.getLegs(result.plan()).getFirst().getRoute().getDistance(), 0.0);
		assertEquals(1234.0, TripStructureUtils.getLegs(input).getFirst().getRoute().getDistance(), 0.0);
		assertEquals(0L, injector.getInstance(FilteredTripCounter.class).getNumberOfReroutedTrips());
	}

	@Test
	public void anEmptyEmbargoStillRespectsTheDrivingLicenceAndDoesNotCarryAnExecutedScore() throws Exception {
		Plan input = day();
		PersonUtils.setLicence(input.getPerson(), "no");
		input.setScore(987.0);
		var result = injector().getInstance(HouseholdDayChoice.class)
				.evaluate(input.getPerson(), input, Set.of(), Map.of());
		assertEquals(List.of("pt", "pt", "pt", "pt"), modes(result.plan()));
		assertNull(result.plan().getScore());
		assertEquals(987.0, input.getScore(), 0.0);
	}

	private static List<String> modes(Plan plan) {
		return TripStructureUtils.getLegs(plan).stream().map(Leg::getMode).toList();
	}

	private static Plan day() {
		return day("driver");
	}

	private static Plan day(String id) {
		Person person = PopulationUtils.getFactory().createPerson(Id.createPersonId(id));
		PersonUtils.setAge(person, 37);
		person.getAttributes().putAttribute("carAvailability", "all");
		person.getAttributes().putAttribute("carPassengerAvailability", "none");
		person.getAttributes().putAttribute("bicycleAvailability", "none");
		person.getAttributes().putAttribute("householdIncomeEur",
				BraunschweigModeParameters.buildDefault().referenceHouseholdIncome_MU);
		person.getAttributes().putAttribute("ptSubscriptionType", "single_ticket");
		Plan plan = PopulationUtils.createPlan(person);
		person.addPlan(plan);
		for (int i = 0; i < 5; i++) {
			if (i > 0) {
				Leg leg = PopulationUtils.createLeg("walk");
				leg.setRoutingMode("walk");
				plan.addLeg(leg);
			}
			boolean home = i % 2 == 0;
			Activity activity = PopulationUtils.createActivityFromCoord(home ? "home" : "shop",
					new Coord(home ? 565600 : 570000, 5750000));
			activity.setLinkId(Id.createLinkId(home ? "a" : "b"));
			if (i < 4) {
				activity.setEndTime(34200 + i * 5400);
			}
			plan.addActivity(activity);
		}
		return plan;
	}

	private Injector injector() throws Exception {
		return injector(false);
	}

	private Injector injector(boolean standalone) throws Exception {
		return injector(standalone, true);
	}

	@Test
	public void configuredCoordinatorUsesRealDmcAndRechecksTheNextRound() throws Exception {
		var injector = injector(false, true, true);
		var scenario = injector.getInstance(Scenario.class);
		var household = householdWithOneCar(scenario);
		var car = scenario.getVehicles().getVehicles().get(Id.createVehicleId("shared"));
		var choice = injector.getInstance(HouseholdDayChoice.class);
		for (String id : List.of("A", "B")) {
			var input = day(id);
			var person = input.getPerson();
			person.getAttributes().putAttribute("hasLicense", "yes");
			scenario.getPopulation().addPerson(person);
			household.addMemberId(person.getId());
			var proposal = choice.evaluate(person, input, Set.of(), Map.of()).plan();
			assertEquals(List.of("car", "car", "car", "car"), modes(proposal));
			person.addPlan(proposal);
			person.setSelectedPlan(proposal);
		}
		var coordinator = injector.getInstance(HouseholdCoordinator.class);
		for (int round = 0; round < 2; round++) {
			coordinator.coordinate();
			int[] uses = new int[4];
			for (var person : scenario.getPopulation().getPersons().values()) {
				var trips = TripStructureUtils.getTrips(person.getSelectedPlan());
				assertEquals(4, trips.size());
				for (int i = 0; i < trips.size(); i++) {
					for (Leg leg : trips.get(i).getLegsOnly()) {
						if (leg.getMode().equals("car")) {
							uses[i]++;
							assertEquals(car.getId(), ((org.matsim.core.population.routes.NetworkRoute)
									leg.getRoute()).getVehicleId());
						}
					}
				}
			}
			org.junit.Assert.assertArrayEquals(new int[] {1, 1, 1, 1}, uses);
		}
	}

	@Test
	public void theDaysOfAHouseholdShareTheirRoutesAndNothingElseChanges() throws Exception {
		Injector injector = injector(false, true, true);
		var choice = injector.getInstance(HouseholdDayChoice.class);
		Plan input = atFacilities(day(), injector);
		for (int index : List.of(2, 6)) {
			input.getPlanElements().get(index).getAttributes()
					.putAttribute(ZoneParkingCarCostModel.ZONE_ATTRIBUTE, "fx_ev_street_v3");
		}
		Supplier<List<HouseholdDayChoice.Result>> days = () -> Stream.of(Set.<Integer>of(), Set.of(0, 1), Set.of(2, 3),
				Set.of(0, 1, 2, 3)).flatMap(denied -> Stream.of(true, false)
						.map(exempt -> choice.evaluate(input.getPerson(), input, denied, Map.of(0, exempt, 2, exempt))))
				.toList();
		var separate = days.get();
		int separateRequests = routed.size();
		routed.clear();
		var together = HouseholdRoutes.rememberDuring(days);

		assertEquals("no trip is routed twice for one time", Set.copyOf(routed).size(), routed.size());
		assertTrue(routed.size() + " of " + separateRequests, routed.size() * 5 < separateRequests);
		for (int i = 0; i < separate.size(); i++) {
			assertEquals(separate.get(i).utility(), together.get(i).utility(), 0.0);
			assertEquals(legs(separate.get(i).plan()), legs(together.get(i).plan()));
		}
		assertTrue("the tariff of the car still counts", together.get(0).utility() > together.get(1).utility());

		// The days have the car trips in common, but a vehicle may only be assigned to one of them.
		var first = (NetworkRoute) TripStructureUtils.getLegs(together.get(0).plan()).getFirst().getRoute();
		var second = (NetworkRoute) TripStructureUtils.getLegs(together.get(1).plan()).getFirst().getRoute();
		first.setVehicleId(Id.createVehicleId("assigned"));
		assertNull(second.getVehicleId());
	}

	@Test
	public void routesAreForgottenWithTheHouseholdBecauseTravelTimesChange() throws Exception {
		Injector injector = injector(false, true, true);
		var choice = injector.getInstance(HouseholdDayChoice.class);
		Plan input = atFacilities(day(), injector);
		Supplier<Double> travelTime = () -> TripStructureUtils.getLegs(choice.evaluate(input.getPerson(), input, Set.of(),
				Map.of()).plan()).getFirst().getTravelTime().seconds();
		assertEquals(1800, HouseholdRoutes.rememberDuring(travelTime), 0.0);
		carTravelTime_s = 2400;
		assertEquals(2400, HouseholdRoutes.rememberDuring(travelTime), 0.0);
		carTravelTime_s = 1200;
		assertEquals("nothing is remembered outside of a household", 1200, travelTime.get(), 0.0);
	}

	@Test
	public void theCoordinatorRoutesEachTripOnceInEachPass() throws Exception {
		Injector injector = injector(false, true, true);
		var scenario = injector.getInstance(Scenario.class);
		var household = householdWithOneCar(scenario);
		var choice = injector.getInstance(HouseholdDayChoice.class);
		for (String id : List.of("A", "B")) {
			var person = atFacilities(day(id), injector).getPerson();
			person.getAttributes().putAttribute("hasLicense", "yes");
			scenario.getPopulation().addPerson(person);
			household.addMemberId(person.getId());
		}
		var requests = new ArrayList<Integer>();
		for (int pass = 0; pass < 2; pass++) {
			for (var person : scenario.getPopulation().getPersons().values()) {
				var bothByCar = choice.evaluate(person, person.getSelectedPlan(), Set.of(), Map.of()).plan();
				assertEquals(List.of("car", "car", "car", "car"), modes(bothByCar));
				person.addPlan(bothByCar);
				person.setSelectedPlan(bothByCar);
			}
			routed.clear();
			injector.getInstance(HouseholdCoordinator.class).coordinate();
			assertEquals(Set.copyOf(routed).size(), routed.size());
			requests.add(routed.size());
		}
		assertTrue(requests.getFirst() > 0);
		assertEquals("the second pass starts without routes", requests.getFirst(), requests.getLast());
	}

	private static org.matsim.households.Household householdWithOneCar(Scenario scenario) {
		var households = scenario.getHouseholds();
		var household = households.getFactory().createHousehold(Id.create(1, org.matsim.households.Household.class));
		household.getAttributes().putAttribute("householdVehicleCountV1", 1);
		households.getHouseholds().put(household.getId(), household);
		var fleet = scenario.getVehicles();
		var type = fleet.getFactory().createVehicleType(Id.create("car_petrol", org.matsim.vehicles.VehicleType.class));
		fleet.addVehicleType(type);
		var car = fleet.getFactory().createVehicle(Id.createVehicleId("shared"), type);
		fleet.addVehicle(car);
		household.addVehicleId(car.getId());
		return household;
	}

	/** Gives the activities the facilities of the scenario, as in every eqasim population. */
	private static Plan atFacilities(Plan plan, Injector injector) {
		var facilities = injector.getInstance(Scenario.class).getActivityFacilities();
		for (var element : plan.getPlanElements()) {
			if (element instanceof Activity activity) {
				var id = Id.create(activity.getLinkId(), org.matsim.facilities.ActivityFacility.class);
				if (!facilities.getFacilities().containsKey(id)) {
					facilities.addActivityFacility(
							facilities.getFactory().createActivityFacility(id, activity.getCoord(), activity.getLinkId()));
				}
				activity.setFacilityId(id);
			}
		}
		return plan;
	}

	private static List<String> legs(Plan plan) {
		return TripStructureUtils.getLegs(plan).stream()
				.map(leg -> leg + " " + new TreeMap<>(leg.getAttributes().getAsMap())).toList();
	}

	/** The workers share every singleton of the real mode choice, so this covers more than the coordinator's own state. */
	@Test
	public void realDayChoicesDoNotDependOnTheNumberOfThreads() throws Exception {
		var results = new java.util.HashSet<List<String>>();
		for (int threads : List.of(1, 8)) {
			var injector = injector(false, true, true);
			injector.getInstance(Config.class).global().setNumberOfThreads(threads);
			var scenario = injector.getInstance(Scenario.class);
			var fleet = scenario.getVehicles();
			var type = fleet.getFactory().createVehicleType(Id.create("car_petrol", org.matsim.vehicles.VehicleType.class));
			fleet.addVehicleType(type);
			var choice = injector.getInstance(HouseholdDayChoice.class);
			for (int number = 1; number <= 60; number++) {
				var household = scenario.getHouseholds().getFactory()
						.createHousehold(Id.create(number, org.matsim.households.Household.class));
				household.getAttributes().putAttribute("householdVehicleCountV1", 1);
				scenario.getHouseholds().getHouseholds().put(household.getId(), household);
				var car = fleet.getFactory().createVehicle(Id.createVehicleId("car of " + number), type);
				fleet.addVehicle(car);
				household.addVehicleId(car.getId());
				for (String id : List.of(number + "A", number + "B")) {
					var person = day(id).getPerson();
					person.getAttributes().putAttribute("hasLicense", "yes");
					scenario.getPopulation().addPerson(person);
					household.addMemberId(person.getId());
					var proposal = choice.evaluate(person, person.getSelectedPlan(), Set.of(), Map.of()).plan();
					person.addPlan(proposal);
					person.setSelectedPlan(proposal);
				}
			}
			injector.getInstance(HouseholdCoordinator.class).coordinate();
			results.add(scenario.getPopulation().getPersons().values().stream().map(Person::getSelectedPlan)
					.map(plan -> plan.getPerson().getId() + " " + modes(plan) + " " + plan.getAttributes().getAttribute("utility"))
					.toList());
		}
		assertEquals(1, results.size());
		assertTrue("the shared car changes days", results.iterator().next().stream().anyMatch(day -> day.contains("pt")));
	}

	private Injector injector(boolean standalone, boolean cap) throws Exception {
		return injector(standalone, cap, false);
	}

	private Injector injector(boolean standalone, boolean cap, boolean sharing) throws Exception {
		CommandLine cmd = new CommandLine.Builder(new String[0]).allowAnyOption(true).build();
		BraunschweigConfigurator configurator = new BraunschweigConfigurator(cmd);
		Config config = ConfigUtils.createConfig();
		configurator.updateConfig(config);
		new GenerateConfig(cmd, "", 0.01, 0, 1).run(config);
		RunAdaptConfig.adaptConfiguration(config, "");
		config.global().setRandomSeed(SEED);
		config.controller().setOutputDirectory(folder.newFolder().toString());
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.controller().setLastIteration(0);
		Path scopes = folder.newFile().toPath();
		Files.writeString(scopes, "line_id,agency_id,agency_name,route_type,mode_class,tariff_scope\n"
				+ "line,1,fixture,2,rail,regional\n");
		VrbFareConfigGroup fare = new VrbFareConfigGroup();
		fare.setEnabled("true");
		fare.setDayTicketCapEnabled(Boolean.toString(cap));
		fare.setFareModelPath(resource("/vrb-zone-fares/vrb_fare_model_2026.json"));
		fare.setLineScopesPath(scopes.toString());
		fare.setLongDistanceRoutingSurchargeEnabled("false");
		config.addModule(fare);
		ParkingConfigGroup parking = new ParkingConfigGroup();
		parking.setEnabled("true");
		parking.setTariffsPath(resource("/parking/parking_tariffs_fixture.json"));
		config.addModule(parking);
		if (sharing) {
			config.addModule(new HouseholdVehicleConfigGroup());
		}
		configurator.updateConfig(config);
		DiscreteModeChoiceConfigGroup dmc = DiscreteModeChoiceConfigGroup.getOrCreate(config);
		List<String> constraints = new ArrayList<>(dmc.getTripConstraints());
		constraints.add(BraunschweigModeChoiceModule.HOUSEHOLD_CAR_TRIP_CONSTRAINT_NAME);
		constraints.add(BraunschweigModeChoiceModule.SAME_FACILITY_LEISURE_TRIP_CONSTRAINT_NAME);
		constraints.add(BraunschweigModeChoiceModule.STROLL_TRIP_CONSTRAINT_NAME);
		if (standalone) {
			dmc.setTourFinder(BraunschweigModeChoiceModule.ISOLATED_OUTSIDE_TOUR_FINDER_NAME);
			dmc.setTourConstraints(List.of(BraunschweigModeChoiceModule.BORDER_TOUR_VEHICLE_CONSTRAINT_NAME,
					ConstraintModule.FROM_TRIP_BASED));
		}
		dmc.setTripConstraints(constraints);

		Scenario scenario = ScenarioUtils.createScenario(config);
		configurator.configureScenario(scenario);
		TripRouter router = routes(config, scenario.getTransitSchedule());
		Controler controller = new Controler(scenario);
		configurator.configureController(controller);
		controller.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				bind(TripRouter.class).toInstance(router);
				if (standalone) {
					bind(KeptTripElements.class).toInstance(KeptTripElements.unchanged());
				}
			}
		});
		Injector injector = controller.getInjector();
		// Make choices unambiguous in the fixture, independent of the particular person ID index.
		BraunschweigModeParameters parameters = injector.getInstance(BraunschweigModeParameters.class);
		parameters.car.alpha_u = 100;
		parameters.walk.alpha_u = -100;
		return injector;
	}

	private String resource(String name) throws Exception {
		return Path.of(getClass().getResource(name).toURI()).toString();
	}

	private TripRouter routes(Config config, TransitSchedule schedule) {
		var factory = schedule.getFactory();
		TransitStopFacility a = factory.createTransitStopFacility(Id.create("a", TransitStopFacility.class),
				new Coord(565600, 5750000), false);
		TransitStopFacility b = factory.createTransitStopFacility(Id.create("b", TransitStopFacility.class),
				new Coord(570000, 5750000), false);
		for (TransitStopFacility stop : List.of(a, b)) {
			stop.getAttributes().putAttribute(VrbZoneFareCostModel.ZONE_ATTRIBUTE, "40");
			stop.setLinkId(Id.createLinkId(stop.getId().toString()));
			schedule.addStopFacility(stop);
		}
		TransitLine line = factory.createTransitLine(LINE);
		line.addRoute(factory.createTransitRoute(ROUTE, null, List.of(factory.createTransitRouteStop(a, 0, 0),
				factory.createTransitRouteStop(b, 600, 600)), "rail"));
		schedule.addTransitLine(line);

		TripRouter.Builder router = new TripRouter.Builder(config);
		// Deliberately reuse route objects to detect vehicle IDs leaking across calls or tours.
		Map<String, NetworkRoute> networkRoutes = new HashMap<>();
		for (String mode : List.of("car", "pt", "walk")) {
			router.setRoutingModule(mode, request -> {
				routed.add(request.getPerson().getId() + " " + mode + " " + request.getDepartureTime());
				Leg leg = PopulationUtils.createLeg(mode);
				leg.setDepartureTime(request.getDepartureTime());
				leg.setTravelTime(mode.equals("car") ? carTravelTime_s : 600);
				if (mode.equals("pt")) {
					var route = new DefaultTransitPassengerRoute(a.getLinkId(), b.getLinkId(), a.getId(), b.getId(),
							LINE, ROUTE);
					route.setBoardingTime(request.getDepartureTime());
					leg.setRoute(route);
				} else {
					var from = request.getFromFacility().getLinkId();
					var to = request.getToFacility().getLinkId();
					leg.setRoute(networkRoutes.computeIfAbsent(mode + from + to,
							key -> RouteUtils.createLinkNetworkRouteImpl(from, to)));
				}
				leg.getRoute().setDistance(4400);
				leg.getRoute().setTravelTime(leg.getTravelTime().seconds());
				return List.of(leg);
			});
		}
		return router.build();
	}
}
