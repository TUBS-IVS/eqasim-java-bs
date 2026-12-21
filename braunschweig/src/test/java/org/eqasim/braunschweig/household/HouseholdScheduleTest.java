package org.eqasim.braunschweig.household;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Assert;
import org.junit.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.utils.timing.TimeInterpretation;

public class HouseholdScheduleTest {
    private final HouseholdSchedule schedule = new HouseholdSchedule(
            TimeInterpretation.create(ConfigUtils.createConfig()), 1, 1234);
    private final HouseholdSchedule.Car petrol = new HouseholdSchedule.Car(Id.createVehicleId("petrol"), false);
    private final HouseholdSchedule.Car electric = new HouseholdSchedule.Car(Id.createVehicleId("bev"), true);

    static Plan commute(int id, String home, double start, double back) {
        var person = PopulationUtils.getFactory().createPerson(Id.createPersonId(id));
        var plan = PopulationUtils.createPlan(person);
        person.addPlan(plan);
        var h = Id.createLinkId(home);
        var w = Id.createLinkId("W");
        var origin = PopulationUtils.createActivityFromLinkId("home", h);
        origin.setEndTime(start);
        plan.addActivity(origin);
        addCar(plan, home, "W");
        var work = PopulationUtils.createActivityFromLinkId("work", w);
        work.setEndTime(back);
        plan.addActivity(work);
        addCar(plan, "W", home);
        plan.addActivity(PopulationUtils.createActivityFromLinkId("home", h));
        return plan;
    }

    private static void addCar(Plan plan, String from, String to) {
        var leg = PopulationUtils.createLeg("car");
        var route = RouteUtils.createLinkNetworkRouteImpl(Id.createLinkId(from), Id.createLinkId(to));
        route.setVehicleId(Id.createVehicleId("wrong"));
        route.setTravelTime(100);
        leg.setTravelTime(100);
        leg.setRoute(route);
        plan.addLeg(leg);
    }

    private HouseholdSchedule.Day day(Plan plan, double utility) {
        return schedule.read(plan, utility, Map.of(), false);
    }

    @Test
    public void carStaysAtWorkAndCanBeHandedOverAtHomeAtExactRelease() {
        var a = day(commute(1, "H", 100, 400), 5);
        var b = day(commute(2, "H", 220, 280), 4);
        Assert.assertEquals(1, a.claims().size());
        Assert.assertEquals(Set.of(0, 1), a.claims().getFirst().trips());
        Assert.assertNull(schedule.choose(List.of(List.of(a), List.of(b)), List.of(petrol)));
        var after = day(commute(2, "H", 500, 720), 4);
        var choice = schedule.choose(List.of(List.of(a), List.of(after)), List.of(petrol));
        Assert.assertNotNull(choice);
        Assert.assertEquals(2, choice.bindings().size());
        choice.bind();
        for (var claim : choice.bindings().keySet()) {
            for (NetworkRoute route : claim.routes()) {
                Assert.assertEquals(petrol.id(), route.getVehicleId());
            }
        }
        var elsewhere = day(commute(3, "other", 500, 710), 4);
        Assert.assertNull(schedule.choose(List.of(List.of(a), List.of(elsewhere)), List.of(petrol)));
    }

    @Test
    public void comparesWholeDayUtilityLossAndPreservesPriceClass() {
        var a = day(commute(1, "H", 100, 500), 8);
        var b = day(commute(2, "H", 200, 400), 5);
        var walkA = new HouseholdSchedule.Day(a.plan(), 7, List.of());
        var walkB = new HouseholdSchedule.Day(b.plan(), 2, List.of());
        var choice = schedule.choose(List.of(List.of(a, walkA), List.of(b, walkB)), List.of(petrol));
        Assert.assertEquals(List.of(walkA, b), choice.days());
        var priced = schedule.read(a.plan(), 8, Map.of(0, true, 1, true), false);
        var both = schedule.choose(List.of(List.of(priced), List.of(b)), List.of(petrol, electric));
        Assert.assertEquals(electric, both.bindings().get(priced.claims().getFirst()));
        Assert.assertEquals(petrol, both.bindings().get(b.claims().getFirst()));
        Assert.assertNull(schedule.choose(List.of(List.of(priced)), List.of(petrol)));
    }

    @Test
    public void aRealOverlapCannotBeWaivedForTheSameDriver() {
        var a = day(commute(1, "H", 100, 400.25), 1);
        var b = day(commute(1, "H", 500, 900), 1);
        Assert.assertFalse(b.claims().getFirst().follows(a.claims().getFirst()));
    }

    @Test
    public void rejectsDisconnectedPickupAndRoundsOccupancyOutwards() {
        var plan = commute(1, "H", 100, 400.25);
        var a = day(plan, 1);
        var b = day(commute(2, "H", 500.8, 900), 2);
        Assert.assertNull(schedule.choose(List.of(List.of(a), List.of(b)), List.of(petrol)));
        a.claims().getFirst().routes().getLast().setStartLinkId(Id.createLinkId("other"));
        Assert.assertThrows(IllegalArgumentException.class, () -> day(plan, 1));
    }
}
