package org.eqasim.braunschweig.household;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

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
        var scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
        var homes = scenario.getHouseholds();
        var home = homes.getFactory().createHousehold(Id.create(1, Household.class));
        home.getAttributes().putAttribute("householdVehicleCountV1", 1);
        homes.getHouseholds().put(home.getId(), home);
        for (var plan : List.of(HouseholdScheduleTest.commute(1, "H", 100, 400),
                HouseholdScheduleTest.commute(2, "H", start, 700))) {
            var person = plan.getPerson();
            person.getAttributes().putAttribute("hasLicense", "yes");
            person.getAttributes().putAttribute("age", 40);
            person.getAttributes().putAttribute("carAvailability", "some");
            scenario.getPopulation().addPerson(person);
            home.getMemberIds().add(person.getId());
        }
        var vehicles = scenario.getVehicles();
        var type = vehicles.getFactory().createVehicleType(Id.create("car_1", VehicleType.class));
        vehicles.addVehicleType(type);
        var car = vehicles.getFactory().createVehicle(Id.createVehicleId("shared"), type);
        vehicles.addVehicle(car);
        home.getVehicleIds().add(car.getId());
        return scenario;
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
