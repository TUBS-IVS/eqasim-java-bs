package org.eqasim.braunschweig.household;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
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
import org.eqasim.braunschweig.mode_choice.costs.DrivingCostConfigGroup;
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
        var scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig(new HouseholdVehicleConfigGroup()));
        var vehicles = scenario.getVehicles();
        for (var type : List.of("car_1", "default_car")) {
            vehicles.addVehicleType(vehicles.getFactory().createVehicleType(Id.create(type, VehicleType.class)));
        }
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
                    + ", choiceHouseholds=200, evaluationSeconds=(\\d+\\.\\d+), wallSeconds=(\\d+\\.\\d+), threads=8, unresolved=0, driverHouseholds=200")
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
        logTo(lines, action);
        Assert.assertEquals(1, lines.size());
        return lines.getFirst();
    }

    private static void logTo(List<String> lines, Runnable action) {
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

    /** The choices for a long tour take longest. At the end of a pass they would keep all other threads waiting. */
    @Test
    public void householdsWithTheLongestToursComeFirst() {
        var order = new LinkedHashSet<Integer>();
        new HouseholdCoordinator(longTourInHouseholdThree(), false, (person, denied, prices) -> {
            order.add(home(person));
            return day(person, denied, 10);
        }).coordinate();
        Assert.assertEquals(List.of(3, 1, 2, 4), List.copyOf(order));
    }

    @Test
    public void theFirstFailureOfTheFileIsNamedAlsoWhenALaterHouseholdFailsBefore() {
        var order = new LinkedHashSet<Integer>();
        var coordinator = new HouseholdCoordinator(longTourInHouseholdThree(), false, (person, denied, prices) -> {
            order.add(home(person));
            if (home(person) >= 2) {
                throw new IllegalArgumentException("broken route");
            }
            return day(person, denied, 10);
        });
        var failure = Assert.assertThrows(IllegalStateException.class, coordinator::coordinate);
        Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("household 2:"));
        Assert.assertEquals("no work on households after the failed one", List.of(3, 1, 2), List.copyOf(order));
    }

    /** Four households with two trips a day. One member of the third goes out for lunch and makes three. */
    private static Scenario longTourInHouseholdThree() {
        var scenario = conflictingHouseholds(4);
        var walk = PopulationUtils.createLeg("walk");
        walk.setTravelTime(10);
        var lunch = PopulationUtils.createActivityFromLinkId("leisure", Id.createLinkId("W"));
        lunch.setEndTime(450);
        plan(scenario, 5).getPlanElements().addAll(3, List.of(walk, lunch));
        return scenario;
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

    /** Members and cars stay the same during a run, and in a full population the checks take seconds on one thread. */
    @Test
    public void laterPassesDoNotRepeatTheChecks() {
        var scenario = conflictingHouseholds(3);
        var coordinator = new HouseholdCoordinator(scenario, false, (person, denied, prices) -> day(person, denied, 10));
        coordinator.coordinate();
        home(scenario, 1).getAttributes().putAttribute("householdVehicleCountV1", 2);
        coordinator.coordinate();
        Assert.assertThrows("a new run checks", IllegalStateException.class,
                new HouseholdCoordinator(scenario, false, (person, denied, prices) -> day(person, denied, 10))::coordinate);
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
            HouseholdVehicleConfigGroup.get(scenario.getConfig()).setPreference(value);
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

    /** Every evaluated day keeps the car, whatever is denied. */
    private static HouseholdDayChoice.Result protectedDay(Person person, Set<Integer> denied, Map<Integer, Boolean> prices) {
        return day(person, Set.of(), 5);
    }

    private static HouseholdVehicleConfigGroup settings(Scenario scenario) {
        return HouseholdVehicleConfigGroup.get(scenario.getConfig());
    }

    private static Household home(Scenario scenario, int number) {
        return scenario.getHouseholds().getHouseholds().get(Id.create(number, Household.class));
    }

    private static Plan plan(Scenario scenario, int person) {
        return scenario.getPopulation().getPersons().get(Id.createPersonId(person)).getSelectedPlan();
    }

    private static void addVehicle(Scenario scenario, String id, String type) {
        var vehicles = scenario.getVehicles();
        vehicles.addVehicle(vehicles.getFactory().createVehicle(Id.createVehicleId(id),
                vehicles.getVehicleTypes().get(Id.create(type, VehicleType.class))));
    }

    /** Both car legs of the person use this car of this type and have the departure times of the plan. */
    private static void assertDrives(Scenario scenario, int person, String car, String type) {
        var legs = TripStructureUtils.getLegs(plan(scenario, person));
        Assert.assertEquals(2, legs.size());
        for (var leg : legs) {
            Assert.assertEquals("car", leg.getMode());
            Assert.assertEquals(car, ((NetworkRoute) leg.getRoute()).getVehicleId().toString());
            Assert.assertTrue(leg.getDepartureTime().isDefined());
        }
        Assert.assertEquals(type, scenario.getVehicles().getVehicles().get(Id.createVehicleId(car)).getType().getId().toString());
    }

    @Test
    public void anUnsolvableHouseholdKeepsItsDaysOnRoutingCarsBelowTheLimit() {
        var scenario = scenario();
        addHousehold(scenario, 1, "1:car", 200);
        addHousehold(scenario, 2, "3:car", 500);
        addVehicle(scenario, "2:car", "default_car");
        addVehicle(scenario, "4:car", "default_car");
        settings(scenario).setMaxUnresolvedShare(0.5);
        plan(scenario, 1).setScore(17.0);
        var lines = new ArrayList<String>();
        logTo(lines, new HouseholdCoordinator(scenario, false, HouseholdCoordinatorTest::protectedDay)::coordinate);

        assertDrives(scenario, 1, "1:routing", "default_car"); // the household car belongs to this person
        assertDrives(scenario, 2, "2:car", "default_car");
        assertDrives(scenario, 3, "3:car", "car_1");
        assertDrives(scenario, 4, "3:car", "car_1");
        Assert.assertEquals(17.0, plan(scenario, 1).getScore(), 0);
        Assert.assertEquals(true, home(scenario, 1).getAttributes().getAttribute("householdCarsUnresolved"));
        Assert.assertNull(home(scenario, 2).getAttributes().getAttribute("householdCarsUnresolved"));
        Assert.assertEquals(5, scenario.getVehicles().getVehicles().size());
        Assert.assertEquals(2, lines.size());
        Assert.assertTrue(lines.getFirst(), lines.getFirst().endsWith("unresolved=1, driverHouseholds=2"));
        Assert.assertTrue(lines.getLast(), lines.getLast().contains("1 of 2") && lines.getLast().endsWith(": 1"));
    }

    @Test
    public void aDayThatCannotBeReadIsUnresolvedToo() {
        var scenario = household(500);
        settings(scenario).setMaxUnresolvedShare(1);
        // The return leaves from a place where the car is not.
        ((NetworkRoute) TripStructureUtils.getLegs(plan(scenario, 1)).getLast().getRoute()).setStartLinkId(Id.createLinkId("other"));
        new HouseholdCoordinator(scenario, false, HouseholdCoordinatorTest::protectedDay).coordinate();
        assertDrives(scenario, 1, "1:routing", "default_car");
        assertDrives(scenario, 2, "2:routing", "default_car");
        Assert.assertEquals(true, home(scenario, 1).getAttributes().getAttribute("householdCarsUnresolved"));
    }

    @Test
    public void aDriverWhoComesBackElsewhereOverTheBorderKeepsTheCarAllDay() {
        var scenario = household(250);
        // The first person is away from 100 to 310, out at one place and back in at another. The day is fixed.
        PopulationUtils.copyFromTo(HouseholdScheduleTest.dayWith(1, HouseholdScheduleTest.car("outside", "exit"),
                HouseholdScheduleTest.beyond("entry"), HouseholdScheduleTest.car("home", "H")), plan(scenario, 1));
        new HouseholdCoordinator(scenario, false, (person, denied, prices) -> number(person) == 1
                ? protectedDay(person, denied, prices) : day(person, denied, 10)).coordinate();
        for (var leg : TripStructureUtils.getLegs(plan(scenario, 1))) {
            Assert.assertTrue("outside".equals(leg.getMode()) || "shared".equals(
                    ((NetworkRoute) leg.getRoute()).getVehicleId().toString()));
        }
        Assert.assertTrue(TripStructureUtils.getLegs(plan(scenario, 2)).stream().allMatch(l -> l.getMode().equals("walk")));
        Assert.assertNull(home(scenario, 1).getAttributes().getAttribute("householdCarsUnresolved"));
    }

    @Test
    public void aProtectedTourOfAnIneligibleDriverIsUnresolvedToo() {
        var scenario = household(500);
        settings(scenario).setMaxUnresolvedShare(1);
        plan(scenario, 2).getPerson().getAttributes().putAttribute("hasLicense", "no");
        new HouseholdCoordinator(scenario, false, HouseholdCoordinatorTest::protectedDay).coordinate();
        assertDrives(scenario, 1, "1:routing", "default_car");
        assertDrives(scenario, 2, "2:routing", "default_car");
    }

    @Test
    public void aSolvedHouseholdLosesTheMark() {
        var scenario = household(200);
        settings(scenario).setMaxUnresolvedShare(1);
        var coordinator = new HouseholdCoordinator(scenario, false, HouseholdCoordinatorTest::protectedDay);
        coordinator.coordinate();
        assertDrives(scenario, 2, "2:routing", "default_car");
        end(plan(scenario, 2).getPerson(), 500, 700);
        coordinator.coordinate();
        assertDrives(scenario, 1, "shared", "car_1");
        assertDrives(scenario, 2, "shared", "car_1");
        Assert.assertNull(home(scenario, 1).getAttributes().getAttribute("householdCarsUnresolved"));

        end(plan(scenario, 2).getPerson(), 200, 700);
        coordinator.coordinate();
        Assert.assertNotNull(home(scenario, 1).getAttributes().getAttribute("householdCarsUnresolved"));
        for (int person : List.of(1, 2)) {
            var walking = day(plan(scenario, person).getPerson(), Set.of(0, 1), 0).plan();
            PopulationUtils.copyFromTo(walking, plan(scenario, person));
        }
        coordinator.coordinate();
        Assert.assertNull("nobody drives", home(scenario, 1).getAttributes().getAttribute("householdCarsUnresolved"));
    }

    @Test
    public void theRunStopsAboveTheLimitAndNamesTheHouseholds() {
        for (int threads : List.of(1, 8)) {
            var scenario = conflictingHouseholds(25);
            addHousehold(scenario, 26, "car of 26", 500);
            var visited = ConcurrentHashMap.<Integer>newKeySet();
            var failure = Assert.assertThrows(IllegalStateException.class, new HouseholdCoordinator(scenario, false,
                    () -> (person, denied, prices) -> {
                        visited.add(home(person));
                        return protectedDay(person, denied, prices);
                    }, threads)::coordinate);
            Assert.assertEquals(25, visited.size());
            Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("25 of 26")
                    && failure.getMessage().contains("share 0.961538") && failure.getMessage().contains("maxUnresolvedShare 0.0")
                    && failure.getMessage().endsWith(": 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, ..."));
        }
    }

    @Test
    public void theMessageCountsWhyHouseholdsStayUnresolved() {
        var scenario = conflictingHouseholds(6);
        for (int home : List.of(2, 3)) { // the return leaves from a place where the car is not
            ((NetworkRoute) TripStructureUtils.getLegs(plan(scenario, 2 * home)).getLast().getRoute())
                    .setStartLinkId(Id.createLinkId("other"));
        }
        plan(scenario, 8).getPerson().getAttributes().putAttribute("hasLicense", "no");
        var failure = Assert.assertThrows(IllegalStateException.class, new HouseholdCoordinator(scenario, false,
                () -> (person, denied, prices) -> home(person) == 6 ? day(person, denied, 10)
                        : protectedDay(person, denied, prices), 2)::coordinate);
        Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("5 of 6")
                && failure.getMessage().contains("a car is not where its driver needs it 2, a driver has no lawful day 1, "
                        + "more cars needed at one time than there are 2")
                && failure.getMessage().endsWith(": 1, 2, 3, 4, 5"));
    }

    @Test
    public void aBrokenRouteStaysAnErrorAndComesBeforeTheLimit() {
        var scenario = conflictingHouseholds(3);
        // Household 2 cannot be read, and behind the unreachable car one of its routes is missing.
        var legs = TripStructureUtils.getLegs(plan(scenario, 3));
        var elements = plan(scenario, 3).getPlanElements();
        elements.addAll(HouseholdScheduleTest.commute(3, "H", 900, 1200).getPlanElements().subList(1, 5));
        ((Activity) elements.get(4)).setEndTime(900);
        ((NetworkRoute) legs.getLast().getRoute()).setStartLinkId(Id.createLinkId("other"));
        TripStructureUtils.getLegs(plan(scenario, 3)).getLast().setRoute(null);
        var failure = Assert.assertThrows(IllegalStateException.class,
                new HouseholdCoordinator(scenario, false, HouseholdCoordinatorTest::protectedDay)::coordinate);
        Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("household 2:"));
        Assert.assertEquals("Missing physical car route for 3 trip 3", failure.getCause().getMessage());
    }

    @Test
    public void oneAndEightThreadsGiveTheSameMarksAndRoutingCars() {
        var results = new HashSet<List<Object>>();
        for (int threads : List.of(1, 8)) {
            var scenario = conflictingHouseholds(200);
            settings(scenario).setMaxUnresolvedShare(0.5);
            new HouseholdCoordinator(scenario, false, () -> (person, denied, prices) -> home(person) % 4 == 0
                    ? protectedDay(person, denied, prices) : day(person, denied, 10), threads).coordinate();
            var marked = scenario.getHouseholds().getHouseholds().values().stream()
                    .filter(home -> home.getAttributes().getAttribute("householdCarsUnresolved") != null)
                    .map(home -> home.getId().toString()).toList();
            Assert.assertEquals(50, marked.size());
            var cars = List.copyOf(scenario.getVehicles().getVehicles().keySet());
            Assert.assertEquals(300, cars.size());
            results.add(List.of(marked, cars, modesAndVehicles(scenario)));
        }
        Assert.assertEquals(1, results.size());
    }

    /**
     * The day choice prices the own car of a person, the allocation hands out any household car. The line of a pass counts
     * the car trips whose car costs more than 0.01 EUR/km more or less than the person's own.
     */
    @Test
    public void theLineCountsTheCarTripsPricedWithAnotherCarsCostWhateverTheThreads() {
        var ends = new HashSet<String>();
        for (int threads : List.of(1, 8)) {
            var scenario = scenario();
            var drivingCosts = new DrivingCostConfigGroup();
            drivingCosts.setEnabled("true");
            scenario.getConfig().addModule(drivingCosts);
            for (int home = 1; home <= 20; home++) {
                addHousehold(scenario, home, "car of " + home, 500);
            }
            addHousehold(scenario, 21, "car of 21", 200); // unresolved, its members drive routing cars
            settings(scenario).setMaxUnresolvedShare(0.5);
            for (Person person : scenario.getPopulation().getPersons().values()) {
                person.getAttributes().putAttribute("drivingCostPerKm", number(person) % 2 == 1 ? 0.13 : 0.20);
            }
            scenario.getVehicles().getVehicles().values().forEach(
                    car -> car.getAttributes().putAttribute("driving_cost_eur_per_km", 0.135));
            var lines = new ArrayList<String>();
            logTo(lines, new HouseholdCoordinator(scenario, false, () -> (person, denied, prices) -> home(person) == 21
                    ? protectedDay(person, denied, prices) : day(person, denied, 10), threads)::coordinate);
            ends.add(lines.getFirst().substring(lines.getFirst().indexOf("driverHouseholds=")));
        }
        Assert.assertEquals(Set.of("driverHouseholds=21, householdCarTrips=80, otherCostCarTrips=40, otherCostPercent=50.00"),
                ends);
    }

    @Test
    public void aHouseholdCarWithoutADrivingCostIsRefused() {
        var scenario = household(500);
        var drivingCosts = new DrivingCostConfigGroup();
        drivingCosts.setEnabled("true");
        scenario.getConfig().addModule(drivingCosts);
        var failure = Assert.assertThrows(IllegalStateException.class,
                new HouseholdCoordinator(scenario, false, HouseholdCoordinatorTest::protectedDay)::coordinate);
        Assert.assertTrue(failure.getMessage(), failure.getMessage().contains("driving_cost_eur_per_km")
                && failure.getMessage().contains("shared"));
    }

    @Test
    public void theLimitIsAShareAndDefaultsToZero() {
        var settings = new HouseholdVehicleConfigGroup();
        Assert.assertEquals("0.0", settings.getValue("maxUnresolvedShare"));
        settings.addParam("maxUnresolvedShare", "0.001");
        Assert.assertEquals(0.001, settings.getMaxUnresolvedShare(), 0);
        for (double value : List.of(-0.1, 1.1, Double.NaN, Double.POSITIVE_INFINITY)) {
            Assert.assertThrows(IllegalArgumentException.class, () -> settings.setMaxUnresolvedShare(value));
        }
    }
}
