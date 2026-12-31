package org.eqasim.braunschweig.household;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.junit.Assert;
import org.junit.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.events.BeforeMobsimEvent;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.facilities.ActivityFacility;
import org.matsim.households.Household;
import org.matsim.vehicles.VehicleType;

public class HouseholdCoordinatorTest {
    private static Scenario household(double start) {
        var scenario = scenario();
        addHousehold(scenario, 1, "shared", start);
        return scenario;
    }

    /** Household h has the drivers 2h-1 and 2h, whose days overlap, and one car. */
    private static Scenario conflictingHouseholds(int count) {
        var scenario = scenario();
        for (int home = 1; home <= count; home++) {
            addHousehold(scenario, home, "car of " + home, 200);
        }
        return scenario;
    }

    private static Scenario scenario() {
        var scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
        var vehicles = scenario.getVehicles();
        vehicles.addVehicleType(vehicles.getFactory().createVehicleType(Id.create("car_1", VehicleType.class)));
        return scenario;
    }

    private static void addHousehold(Scenario scenario, int number, String carId, double start) {
        var homes = scenario.getHouseholds();
        var home = homes.getFactory().createHousehold(Id.create(number, Household.class));
        home.getAttributes().putAttribute("householdVehicleCountV1", 1);
        homes.getHouseholds().put(home.getId(), home);
        for (var plan : List.of(HouseholdScheduleTest.commute(2 * number - 1, "H", 100, 400),
                HouseholdScheduleTest.commute(2 * number, "H", start, 700))) {
            var person = plan.getPerson();
            person.getAttributes().putAttribute("hasLicense", "yes");
            person.getAttributes().putAttribute("age", 40);
            person.getAttributes().putAttribute("carAvailability", "some");
            scenario.getPopulation().addPerson(person);
            home.getMemberIds().add(person.getId());
        }
        var vehicles = scenario.getVehicles();
        var type = vehicles.getVehicleTypes().get(Id.create("car_1", VehicleType.class));
        var car = vehicles.getFactory().createVehicle(Id.createVehicleId(carId), type);
        vehicles.addVehicle(car);
        home.getVehicleIds().add(car.getId());
    }

    private static int number(Person person) {
        return Integer.parseInt(person.getId().toString());
    }

    private static int home(Person person) {
        return (number(person) + 1) / 2;
    }

    private static List<String> modesAndVehicles(Scenario scenario) {
        return scenario.getPopulation().getPersons().values().stream()
                .flatMap(person -> TripStructureUtils.getLegs(person.getSelectedPlan()).stream())
                .map(leg -> leg.getMode() + " " + (leg.getRoute() instanceof NetworkRoute route ? route.getVehicleId() : null))
                .toList();
    }

    @Test
    public void manyHouseholdsGetTheSameDaysWithOneAndWithEightThreads() {
        var results = new HashSet<List<String>>();
        for (int threads : List.of(1, 8)) {
            var scenario = conflictingHouseholds(200);
            new HouseholdCoordinator(scenario, false,
                    () -> (person, denied, prices) -> day(person, denied, 1 + number(person) * 7 % 11), threads).coordinate();
            var days = modesAndVehicles(scenario);
            for (int home = 1; home <= 200; home++) {
                var legs = days.subList(4 * home - 4, 4 * home);
                Assert.assertEquals(2, legs.stream().filter(("car car of " + home)::equals).count());
                Assert.assertEquals(2, legs.stream().filter("walk null"::equals).count());
            }
            results.add(days);
        }
        Assert.assertEquals(1, results.size());
    }

    /** One worker's evaluator. The barrier only opens when as many workers as parties evaluate at the same time. */
    private static final class OwnedEvaluator implements HouseholdCoordinator.Evaluate {
        private final CyclicBarrier allWorkers;
        private Thread owner;
        private int calls;

        OwnedEvaluator(CyclicBarrier allWorkers) {
            this.allWorkers = allWorkers;
        }

        @Override
        public HouseholdDayChoice.Result run(Person person, Set<Integer> denied, Map<Integer, Boolean> prices) {
            if (owner == null) {
                owner = Thread.currentThread();
                try {
                    allWorkers.await(30, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException("The workers do not evaluate at the same time", e);
                }
            }
            Assert.assertSame(owner, Thread.currentThread());
            calls++;
            return day(person, denied, 10);
        }
    }

    @Test
    public void everyWorkerOwnsOneEvaluatorForTheWholeRunAndTheLogCountsAllOfThem() {
        var created = new ArrayList<OwnedEvaluator>();
        var barrier = new CyclicBarrier(8);
        var scenario = conflictingHouseholds(200);
        var coordinator = new HouseholdCoordinator(scenario, false, () -> {
            created.add(new OwnedEvaluator(barrier));
            return created.getLast();
        }, 8);
        var people = scenario.getPopulation().getPersons().values();
        for (Person person : people) {
            if (number(person) % 2 == 0) {
                end(person, 500, 700);
            }
        }
        coordinator.coordinate();
        Assert.assertEquals("no household needs a choice", 0, created.size());

        for (int round = 0; round < 2; round++) {
            for (Person person : people) {
                PopulationUtils.copyFromTo(HouseholdScheduleTest.commute(number(person), "H",
                        number(person) % 2 == 0 ? 200 : 100, 700).getPerson().getSelectedPlan(), person.getSelectedPlan());
            }
            created.forEach(evaluator -> {
                evaluator.owner = null;
                evaluator.calls = 0;
            });
            var line = logged(coordinator::coordinate);
            Assert.assertEquals(8, created.size());
            var threads = created.stream().map(evaluator -> evaluator.owner).toList();
            Assert.assertEquals(8, new HashSet<>(threads).size());
            Assert.assertTrue(threads.stream().allMatch(t -> t.isDaemon() && t.getName().startsWith("household-cars-")));
            int calls = created.stream().mapToInt(evaluator -> evaluator.calls).sum();
            var numbers = Pattern.compile("Resident households=200, repairs=200, extra DMC evaluations=" + calls
                    + ", choiceHouseholds=200, evaluationSeconds=(\\d+\\.\\d+), wallSeconds=(\\d+\\.\\d+), threads=8")
                    .matcher(line);
            Assert.assertTrue(line, numbers.matches());
        }
    }

    private static void end(Person person, double home, double work) {
        var elements = person.getSelectedPlan().getPlanElements();
        ((Activity) elements.get(0)).setEndTime(home);
        ((Activity) elements.get(2)).setEndTime(work);
    }

    /** The one line the coordinator logs while the action runs. */
    private static String logged(Runnable action) {
        var lines = new ArrayList<String>();
        var appender = new AbstractAppender("household-coordinator-test", null, null, false, null) {
            @Override
            public void append(LogEvent event) {
                lines.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        var logger = (Logger) LogManager.getLogger(HouseholdCoordinator.class);
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.removeAppender(appender);
            appender.stop();
        }
        Assert.assertEquals(1, lines.size());
        return lines.getFirst();
    }

    @Test
    public void aFailingHouseholdStopsTheIterationAndIsNamed() {
        for (int threads : List.of(1, 8)) {
            var scenario = conflictingHouseholds(50);
            var evaluated = ConcurrentHashMap.<Integer>newKeySet();
            var laterFailure = new CountDownLatch(threads == 1 ? 0 : 1);
            var coordinator = new HouseholdCoordinator(scenario, false, () -> (person, denied, prices) -> {
                evaluated.add(home(person));
                if (home(person) == 7) {
                    await(laterFailure);
                    throw new IllegalArgumentException("broken route");
                }
                if (home(person) == 8) {
                    laterFailure.countDown();
                    throw new IllegalArgumentException("a later household that fails first");
                }
                return day(person, denied, 10);
            }, threads);
            var failure = Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
            Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("household 7:"));
            Assert.assertEquals("broken route", failure.getCause().getMessage());
            // Everything before the failed household is finished, whoever failed first.
            for (int home = 1; home < 7; home++) {
                var legs = modesAndVehicles(scenario).subList(4 * home - 4, 4 * home);
                Assert.assertEquals(2, legs.stream().filter(("car car of " + home)::equals).count());
            }
            if (threads == 1) {
                Assert.assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7), evaluated);
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            Assert.assertTrue(latch.await(30, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void anErrorIsPassedOnAndAnInterruptEndsTheIterationWithTheFlagSet() {
        var error = new StackOverflowError("router");
        var broken = new HouseholdCoordinator(conflictingHouseholds(3), false, () -> (person, denied, prices) -> {
            throw error;
        }, 2);
        Assert.assertSame(error, Assert.assertThrows(StackOverflowError.class, broken::coordinate));

        var interrupted = new HouseholdCoordinator(conflictingHouseholds(3), false,
                () -> (person, denied, prices) -> day(person, denied, 10), 2);
        Thread.currentThread().interrupt();
        try {
            Assert.assertThrows(IllegalStateException.class, interrupted::coordinate);
        } finally {
            Assert.assertTrue(Thread.interrupted());
        }
    }

    @Test
    public void allChecksComeBeforeTheWorkOnTheFirstHousehold() {
        var scenario = conflictingHouseholds(3);
        scenario.getPopulation().addPerson(HouseholdScheduleTest.commute(99, "H", 900, 1100).getPerson());
        var before = modesAndVehicles(scenario);
        var coordinator = new HouseholdCoordinator(scenario, false, (person, denied, prices) -> day(person, denied, 10));
        Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
        Assert.assertEquals(before, modesAndVehicles(scenario));
    }

    @Test
    public void refusesLessThanOneThread() {
        var failure = Assert.assertThrows(IllegalArgumentException.class, () -> new HouseholdCoordinator(household(500),
                false, () -> (person, denied, prices) -> day(person, denied, 10), 0));
        Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("0"));
    }

    @Test
    public void noExtraChoicesUntilAConflictAndOnlyTheLosingDriverChangesMode() {
        var scenario = household(500);
        var calls = new AtomicInteger();
        var coordinator = new HouseholdCoordinator(scenario, false, (person, denied, prices) -> {
            calls.incrementAndGet();
            var plan = PopulationUtils.createPlan(person);
            PopulationUtils.copyFromTo(person.getSelectedPlan(), plan);
            for (var trip : denied) {
                for (Leg leg : TripStructureUtils.getTrips(plan).get(trip).getLegsOnly()) {
                    leg.setMode("walk");
                    leg.setRoute(null);
                }
            }
            double loss = person.getId().equals(Id.createPersonId(1)) ? 5 : 2;
            return new HouseholdDayChoice.Result(plan, denied.isEmpty() ? 10 : 10 - loss);
        });
        coordinator.coordinate();
        Assert.assertEquals(0, calls.get());
        var a = scenario.getPopulation().getPersons().get(Id.createPersonId(1)).getSelectedPlan();
        var b = scenario.getPopulation().getPersons().get(Id.createPersonId(2)).getSelectedPlan();
        for (var plan : List.of(a, b)) {
            for (var leg : TripStructureUtils.getLegs(plan)) {
                Assert.assertEquals("shared", ((NetworkRoute) leg.getRoute()).getVehicleId().toString());
                Assert.assertTrue(leg.getDepartureTime().isDefined());
            }
        }
        TripStructureUtils.getTrips(a).getLast().getOriginActivity().setEndTime(450);
        coordinator.coordinate();
        Assert.assertEquals(4, calls.get());
        Assert.assertTrue(TripStructureUtils.getLegs(b).stream().allMatch(l -> l.getMode().equals("walk")));
        Assert.assertTrue(TripStructureUtils.getLegs(a).stream().allMatch(l -> l.getMode().equals("car")));
    }

    @Test
    public void aSeparateEveningDriverIsNotReplannedDuringAMorningConflict() {
        var scenario = household(200);
        var evening = HouseholdScheduleTest.commute(3, "H", 900, 1100).getPerson();
        evening.getAttributes().putAttribute("age", 42);
        evening.getAttributes().putAttribute("hasLicense", "yes");
        evening.getAttributes().putAttribute("carAvailability", "some");
        scenario.getPopulation().addPerson(evening);
        scenario.getHouseholds().getHouseholds().values().iterator().next().addMemberId(evening.getId());
        new HouseholdCoordinator(scenario, false, (person, denied, prices) -> {
            Assert.assertNotSame(evening, person);
            return day(person, denied, 10);
        }).coordinate();
    }

    private static HouseholdDayChoice.Result day(Person person, Set<Integer> denied, double utility) {
        var plan = PopulationUtils.createPlan(person);
        PopulationUtils.copyFromTo(person.getSelectedPlan(), plan);
        for (var index : denied) {
            for (Leg leg : TripStructureUtils.getTrips(plan).get(index).getLegsOnly()) {
                leg.setMode("walk");
                leg.setRoute(null);
            }
        }
        return new HouseholdDayChoice.Result(plan, denied.isEmpty() ? utility : 0);
    }

    @Test
    public void pickupAfterAStrollRequiresTheCarToBeAtTheSamePlace() {
        for (boolean samePlace : List.of(true, false)) {
            var scenario = household(500);
            var plan = scenario.getPopulation().getPersons().get(Id.createPersonId(1)).getSelectedPlan();
            var home = (Activity) plan.getPlanElements().getFirst();
            home.setFacilityId(Id.create("home", ActivityFacility.class));
            home.setEndTime(60);
            var walk = PopulationUtils.createLeg("walk");
            walk.setTravelTime(40);
            var leisure = PopulationUtils.createActivityFromLinkId("leisure", home.getLinkId());
            leisure.setFacilityId(Id.create(samePlace ? "home" : "other", ActivityFacility.class));
            leisure.setEndTime(100);
            plan.getPlanElements().addAll(1, List.of(walk, leisure));
            new HouseholdCoordinator(scenario, false, (p, denied, prices) -> day(p, denied, 10)).coordinate();
            var afterWalk = TripStructureUtils.getLegs(plan).get(1);
            Assert.assertEquals(samePlace ? "car" : "walk", afterWalk.getMode());
            if (samePlace) {
                Assert.assertEquals(Id.createVehicleId("shared"), ((NetworkRoute) afterWalk.getRoute()).getVehicleId());
            }
        }
    }

    @Test
    public void swappingPersonalRouteIdsDoesNotDecideAnEqualUtilityConflict() {
        var winners = new HashSet<Id<Person>>();
        for (int holder : List.of(1, 2)) {
            var scenario = household(200);
            var people = scenario.getPopulation().getPersons().values();
            for (Person person : people) {
                var id = person.getId().equals(Id.createPersonId(holder)) ? "shared" : "placeholder";
                for (Leg leg : TripStructureUtils.getLegs(person.getSelectedPlan())) {
                    ((NetworkRoute) leg.getRoute()).setVehicleId(Id.createVehicleId(id));
                }
            }
            new HouseholdCoordinator(scenario, false, (p, denied, prices) -> day(p, denied, 10)).coordinate();
            var drivers = people.stream().filter(p -> TripStructureUtils.getLegs(p.getSelectedPlan())
                    .getFirst().getMode().equals("car")).toList();
            Assert.assertEquals(1, drivers.size());
            winners.add(drivers.getFirst().getId());
        }
        Assert.assertEquals(1, winners.size());
    }

    @Test
    public void soleElectricCarCanChangeANonDriversChoiceAndKeepItsScoreNextRound() {
        var scenario = household(500);
        var ev = scenario.getVehicles().getVehicles().get(Id.createVehicleId("shared"));
        ev.getAttributes().putAttribute("powertrain", "bev");
        var owner = scenario.getPopulation().getPersons().get(Id.createPersonId(1));
        owner.getAttributes().putAttribute("parkingEvExempt", true);
        var borrower = scenario.getPopulation().getPersons().get(Id.createPersonId(2));
        Plan input = borrower.getSelectedPlan();
        TripStructureUtils.getTrips(input).getFirst().getDestinationActivity()
                .getAttributes().putAttribute("parkingZone", "A");
        Plan driving = day(borrower, Set.of(), 10).plan();
        PopulationUtils.copyFromTo(day(borrower, Set.of(0, 1), 0).plan(), input);
        var coordinator = new HouseholdCoordinator(scenario, true, (p, denied, prices) -> {
            Assert.assertSame(borrower, p);
            return denied.isEmpty() && prices.getOrDefault(0, false)
                    ? new HouseholdDayChoice.Result(driving, 10) : day(p, denied, 0);
        });
        coordinator.coordinate();
        var leg = TripStructureUtils.getLegs(input).getFirst();
        Assert.assertEquals("car", leg.getMode());
        Assert.assertEquals(ev.getId(), ((NetworkRoute) leg.getRoute()).getVehicleId());
        input.setScore(17.0);
        coordinator.notifyBeforeMobsim(new BeforeMobsimEvent(null, 0, false));
        Assert.assertEquals(17.0, input.getScore(), 0);
    }

    @Test
    public void aConflictDiscoveredAfterRepricingComparesBothDriversLosses() {
        var scenario = household(200);
        var ev = scenario.getVehicles().getVehicles().get(Id.createVehicleId("shared"));
        ev.getAttributes().putAttribute("powertrain", "bev");
        var owner = scenario.getPopulation().getPersons().get(Id.createPersonId(1));
        owner.getAttributes().putAttribute("parkingEvExempt", true);
        var borrower = scenario.getPopulation().getPersons().get(Id.createPersonId(2));
        Plan input = borrower.getSelectedPlan();
        TripStructureUtils.getTrips(input).getFirst().getDestinationActivity()
                .getAttributes().putAttribute("parkingZone", "A");
        var driving = day(borrower, Set.of(), 3);
        PopulationUtils.copyFromTo(day(borrower, Set.of(0, 1), 0).plan(), input);
        new HouseholdCoordinator(scenario, true, (p, denied, prices) -> {
            if (p == owner) {
                var candidate = day(p, denied, 10);
                return new HouseholdDayChoice.Result(candidate.plan(), denied.isEmpty() ? 10 : 9);
            }
            return denied.isEmpty() && prices.getOrDefault(0, false) ? driving : day(p, denied, 0);
        }).coordinate();
        Assert.assertEquals("walk", TripStructureUtils.getLegs(owner.getSelectedPlan()).getFirst().getMode());
        Assert.assertEquals("car", TripStructureUtils.getLegs(input).getFirst().getMode());
    }

    @Test
    public void residentsMustBelongToTheirDeclaredHouseholdEvenAcrossTheCordon() {
        var scenario = household(500);
        var home = scenario.getHouseholds().getHouseholds().values().iterator().next();
        var person = scenario.getPopulation().getPersons().get(Id.createPersonId(2));
        person.getAttributes().putAttribute("isOutside", true);
        person.getAttributes().putAttribute("householdId", 1);
        home.getMemberIds().remove(person.getId());
        var coordinator = new HouseholdCoordinator(scenario, false, (p, denied, prices) -> day(p, denied, 10));
        Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
        home.addMemberId(person.getId());
        person.getAttributes().putAttribute("householdId", 2);
        Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
        person.getAttributes().putAttribute("householdId", 1);
        coordinator.coordinate();
    }

    @Test
    public void aLoneDriverOnlyNeedsTheTwoPricesForOneZonedStop() {
        var scenario = household(500);
        addFuelCarAndElectrifyOriginal(scenario);
        var first = scenario.getPopulation().getPersons().get(Id.createPersonId(1));
        var second = scenario.getPopulation().getPersons().get(Id.createPersonId(2));
        var plan = first.getSelectedPlan();
        var next = second.getSelectedPlan().getPlanElements();
        ((Activity) plan.getPlanElements().getLast()).setEndTime(500);
        plan.getPlanElements().addAll(next.subList(1, next.size()));
        scenario.getHouseholds().getHouseholds().values().iterator().next().getMemberIds().remove(second.getId());
        scenario.getPopulation().removePerson(second.getId());
        TripStructureUtils.getTrips(plan).getFirst().getDestinationActivity()
                .getAttributes().putAttribute("parkingZone", "A");
        var calls = new AtomicInteger();
        new HouseholdCoordinator(scenario, true, (p, denied, prices) -> {
            calls.incrementAndGet();
            return day(p, denied, prices.getOrDefault(0, false) ? 10 : 9);
        }).coordinate();
        Assert.assertEquals(2, calls.get());
        Assert.assertEquals(Id.createVehicleId("shared"),
                ((NetworkRoute) TripStructureUtils.getLegs(plan).getFirst().getRoute()).getVehicleId());
        Assert.assertTrue(TripStructureUtils.getLegs(plan).stream().allMatch(l -> l.getMode().equals("car")));
    }

    private static void addFuelCarAndElectrifyOriginal(Scenario scenario) {
        var home = scenario.getHouseholds().getHouseholds().values().iterator().next();
        var vehicles = scenario.getVehicles();
        var ev = vehicles.getVehicles().get(Id.createVehicleId("shared"));
        ev.getAttributes().putAttribute("powertrain", "bev");
        var fuel = vehicles.getFactory().createVehicle(Id.createVehicleId("fuel"), ev.getType());
        fuel.getAttributes().putAttribute("powertrain", "petrol");
        vehicles.addVehicle(fuel);
        home.addVehicleId(fuel.getId());
        home.getAttributes().putAttribute("householdVehicleCountV1", 2);
    }

    @Test
    public void exemptCarGoesToTheMoreExpensiveDestinationEvenWhenBothCarsFit() {
        var scenario = household(200);
        addFuelCarAndElectrifyOriginal(scenario);
        var ev = scenario.getVehicles().getVehicles().get(Id.createVehicleId("shared"));
        var first = scenario.getPopulation().getPersons().get(Id.createPersonId(1));
        var second = scenario.getPopulation().getPersons().get(Id.createPersonId(2));
        first.getAttributes().putAttribute("parkingEvExempt", true);
        second.getAttributes().putAttribute("parkingEvExempt", false);
        for (var person : List.of(first, second)) {
            TripStructureUtils.getTrips(person.getSelectedPlan()).getFirst().getDestinationActivity()
                    .getAttributes().putAttribute("parkingZone", "A");
        }
        new HouseholdCoordinator(scenario, true, (person, denied, prices) -> {
            boolean free = prices.getOrDefault(0, person == first);
            return day(person, denied, free ? 10 : person == first ? 9 : 4);
        }).coordinate();
        var taken = (NetworkRoute) TripStructureUtils.getLegs(second.getSelectedPlan()).getFirst().getRoute();
        Assert.assertEquals(ev.getId(), taken.getVehicleId());
    }

    @Test
    public void preferenceMustStrictlyExceedTheVerifiedUtilityGap() {
        for (double value : List.of(0.0, 0.25, 0.375)) {
            var scenario = household(200);
            var home = scenario.getHouseholds().getHouseholds().values().iterator().next();
            home.getAttributes().putAttribute("usualCarUsePair", "2,1");
            var config = new HouseholdVehicleConfigGroup();
            config.setPreference(value);
            scenario.getConfig().addModule(config);
            new HouseholdCoordinator(scenario, false, (person, denied, prices) ->
                    day(person, denied, person.getId().equals(Id.createPersonId(1)) ? 5 : 4.75)).coordinate();
            var person = scenario.getPopulation().getPersons().get(Id.createPersonId(2));
            Assert.assertEquals(0.25, home.getAttributes().getAttribute("c1SwitchThreshold"));
            Assert.assertEquals(value > 0.25 ? "car" : "walk",
                    TripStructureUtils.getLegs(person.getSelectedPlan()).getFirst().getMode());
        }
    }

    @Test
    public void aMissingMarkerCannotHideASecondResidentHousehold() {
        var scenario = household(500);
        var homes = scenario.getHouseholds();
        var other = homes.getFactory().createHousehold(Id.create(2, Household.class));
        var member = HouseholdScheduleTest.commute(3, "H", 900, 1100).getPerson();
        scenario.getPopulation().addPerson(member);
        other.addMemberId(member.getId());
        homes.getHouseholds().put(other.getId(), other);
        var coordinator = new HouseholdCoordinator(scenario, false, (p, denied, prices) -> day(p, denied, 10));
        Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
        PopulationUtils.putSubpopulation(member, "incommuter");
        coordinator.coordinate();
    }

    @Test
    public void refusesStaleInventoryAndImpossibleProtectedClaims() {
        var scenario = household(260);
        var coordinator = new HouseholdCoordinator(scenario, false,
                (person, denied, prices) -> new HouseholdDayChoice.Result(person.getSelectedPlan(), 5));
        Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
        scenario.getHouseholds().getHouseholds().values().iterator().next().getVehicleIds().clear();
        Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
    }
}
