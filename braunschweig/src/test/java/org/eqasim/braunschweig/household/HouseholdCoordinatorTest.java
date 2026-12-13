package org.eqasim.braunschweig.household;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Assert;
import org.junit.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.scenario.ScenarioUtils;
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

    private static HouseholdDayChoice.Result day(org.matsim.api.core.v01.population.Person person,
            java.util.Set<Integer> denied, double utility) {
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
    public void exemptCarGoesToTheMoreExpensiveDestinationEvenWhenBothCarsFit() {
        var scenario = household(200);
        var home = scenario.getHouseholds().getHouseholds().values().iterator().next();
        var vehicles = scenario.getVehicles();
        var ev = vehicles.getVehicles().get(Id.createVehicleId("shared"));
        ev.getAttributes().putAttribute("powertrain", "bev");
        var fuel = vehicles.getFactory().createVehicle(Id.createVehicleId("fuel"), ev.getType());
        fuel.getAttributes().putAttribute("powertrain", "petrol");
        vehicles.addVehicle(fuel);
        home.addVehicleId(fuel.getId());
        home.getAttributes().putAttribute("householdVehicleCountV1", 2);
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
