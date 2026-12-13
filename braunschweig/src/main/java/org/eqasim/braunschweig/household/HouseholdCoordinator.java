package org.eqasim.braunschweig.household;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.eqasim.braunschweig.household.HouseholdSchedule.Car;
import org.eqasim.braunschweig.household.HouseholdSchedule.Day;
import org.eqasim.braunschweig.parking.ZoneParkingCarCostModel;
import org.eqasim.core.standalone_mode_choice.StandaloneModeChoicePerformer;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.core.controler.events.BeforeMobsimEvent;
import org.matsim.core.controler.listener.BeforeMobsimListener;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.router.util.TravelTime;
import org.matsim.core.utils.timing.TimeInterpretation;
import org.matsim.core.utils.timing.TimeTracker;
import org.matsim.households.Household;
import org.matsim.vehicles.Vehicle;

import com.google.inject.Inject;
import com.google.inject.Provider;

/** All personal choices have completed before this hook, including in the standalone pass. */
public final class HouseholdCoordinator implements BeforeMobsimListener, StandaloneModeChoicePerformer.AfterChoice {
    static final String STOCK_COUNT = "householdVehicleCountV1";

    @FunctionalInterface
    interface Evaluate {
        HouseholdDayChoice.Result run(Person person, Set<Integer> denied, Map<Integer, Boolean> prices);
    }

    private record Request(Set<Integer> denied, Map<Integer, Boolean> prices) {}

    private final Scenario scenario;
    private final HouseholdSchedule schedule;
    private final TimeInterpretation interpretation;
    private final boolean evPricing;
    private final Evaluate evaluate;
    private int evaluations;

    @Inject
    public HouseholdCoordinator(Scenario scenario, Provider<HouseholdDayChoice> choices) {
        this(scenario, HouseholdVehicleConfigGroup.get(scenario.getConfig()).evPricing, new Evaluate() {
            private HouseholdDayChoice choice;

            @Override
            public HouseholdDayChoice.Result run(Person person, Set<Integer> denied, Map<Integer, Boolean> prices) {
                if (choice == null) {
                    choice = choices.get();
                }
                return choice.evaluate(person, person.getSelectedPlan(), denied, prices);
            }
        });
    }

    HouseholdCoordinator(Scenario scenario, boolean evPricing, Evaluate evaluate) {
        this.scenario = scenario;
        this.evPricing = evPricing;
        this.evaluate = evaluate;
        var config = scenario.getConfig();
        interpretation = TimeInterpretation.create(config);
        schedule = new HouseholdSchedule(interpretation, config.qsim().getTimeStepSize(),
                config.global().getRandomSeed());
    }

    @Override
    public void notifyBeforeMobsim(BeforeMobsimEvent event) {
        coordinate(event.getIteration() == 0 ? null : event.getServices().getLinkTravelTimes(), false);
    }

    @Override
    public void coordinate() {
        coordinate(null, true);
    }

    void refresh(Plan plan, TravelTime times) {
        var clock = new TimeTracker(interpretation);
        var network = scenario.getNetwork();
        for (var element : plan.getPlanElements()) {
            if (element instanceof Leg leg && TransportMode.car.equals(leg.getMode())
                    && leg.getRoute() instanceof NetworkRoute route) {
                double departure = clock.getTime().seconds();
                var vehicle = route.getVehicleId() == null ? null
                        : scenario.getVehicles().getVehicles().get(route.getVehicleId());
                double duration = RouteUtils.calcTravelTimeExcludingStartEndLink(route, departure,
                        plan.getPerson(), vehicle, network, times);
                if (!route.getLinkIds().isEmpty() || !route.getStartLinkId().equals(route.getEndLinkId())) {
                    duration += times.getLinkTravelTime(network.getLinks().get(route.getEndLinkId()),
                            departure + duration, plan.getPerson(), vehicle);
                }
                route.setTravelTime(duration);
                leg.setTravelTime(duration);
            }
            clock.addElement(element);
        }
    }

    private void coordinate(TravelTime times, boolean initialChoice) {
        int households = 0;
        int repairs = 0;
        evaluations = 0;
        var stock = new HashSet<Id<Vehicle>>();
        var members = new HashSet<Id<Person>>();
        for (var home : scenario.getHouseholds().getHouseholds().values()) {
            home.getAttributes().removeAttribute("c1SwitchThreshold");
            var count = home.getAttributes().getAttribute(STOCK_COUNT);
            if (count == null && home.getVehicleIds().isEmpty() && home.getMemberIds().stream()
                    .map(scenario.getPopulation().getPersons()::get)
                    .allMatch(p -> p != null && PopulationUtils.getSubpopulation(p) != null)) {
                continue; // injected non-residents
            }
            if (!(count instanceof Number n) || n.intValue() != home.getVehicleIds().size()) {
                throw new IllegalStateException("Stale resident inventory for household " + home.getId());
            }
            var cars = new ArrayList<Car>();
            for (var id : home.getVehicleIds()) {
                var vehicle = scenario.getVehicles().getVehicles().get(id);
                if (!stock.add(id) || vehicle == null || "default_car".equals(vehicle.getType().getId().toString())) {
                    throw new IllegalStateException("Duplicate, absent or placeholder household vehicle " + id);
                }
                Object drive = vehicle.getAttributes().getAttribute("powertrain");
                if (evPricing && !(drive instanceof String)) {
                    throw new IllegalStateException("Missing powertrain for household vehicle " + id);
                }
                cars.add(new Car(id, evPricing && ("bev".equals(drive) || "phev".equals(drive))));
            }
            var drivers = new ArrayList<Day>();
            var reprice = new HashSet<Id<Person>>();
            var frozen = new HashSet<Id<Person>>();
            boolean mixed = evPricing && cars.stream().map(Car::exempt).distinct().count() > 1;
            for (var member : home.getMemberIds()) {
                var person = scenario.getPopulation().getPersons().get(member);
                if (!members.add(member) || person == null) {
                    throw new IllegalStateException("Missing or duplicate household member " + member);
                }
                var plan = person.getSelectedPlan();
                boolean drives = TripStructureUtils.getLegs(plan).stream()
                        .anyMatch(leg -> TransportMode.car.equals(leg.getMode()));
                boolean innovating = initialChoice || (times != null && plan.getScore() == null);
                if (mixed && innovating && eligible(person) && TripStructureUtils.getTrips(plan).stream().anyMatch(
                        trip -> trip.getDestinationActivity().getAttributes()
                                .getAttribute(ZoneParkingCarCostModel.ZONE_ATTRIBUTE) != null)) {
                    reprice.add(member);
                }
                if (drives || reprice.contains(member)) {
                    if (!innovating) {
                        frozen.add(member);
                    }
                    if (drives && times != null) {
                        refresh(plan, times);
                    }
                    var assigned = new HashMap<Integer, Boolean>();
                    if (mixed && !innovating) {
                        int index = 0;
                        for (var trip : TripStructureUtils.getTrips(plan)) {
                            for (var leg : trip.getLegsOnly()) {
                                if (TransportMode.car.equals(leg.getMode()) && leg.getRoute() instanceof NetworkRoute r) {
                                    for (var car : cars) {
                                        if (car.id().equals(r.getVehicleId())) {
                                            assigned.put(index, car.exempt());
                                        }
                                    }
                                }
                            }
                            index++;
                        }
                    }
                    drivers.add(schedule.read(plan, 0, assigned, defaultExempt(person)));
                }
            }
            households++;
            if (!drivers.isEmpty() && allocate(home, drivers, cars, reprice, frozen)) {
                repairs++;
            }
        }
        if (households == 0) {
            throw new IllegalStateException("Missing householdVehicleCountV1 inventory, regenerate the scenario");
        }
        LogManager.getLogger(getClass()).info("Resident households={}, repairs={}, extra DMC evaluations={}",
                households, repairs, evaluations);
    }

    private boolean defaultExempt(Person person) {
        return evPricing && Boolean.TRUE.equals(person.getAttributes().getAttribute("parkingEvExempt"));
    }

    private static boolean eligible(Person person) {
        var attributes = person.getAttributes();
        var availability = attributes.getAttribute("carAvailability");
        return "yes".equals(attributes.getAttribute("hasLicense"))
                && attributes.getAttribute("age") instanceof Number age && age.intValue() >= 18
                && ("all".equals(availability) || "some".equals(availability));
    }

    private boolean allocate(Household home, List<Day> proposed, List<Car> cars, Set<Id<Person>> reprice,
                             Set<Id<Person>> frozen) {
        var options = proposed.stream().map(List::of).toList();
        var choice = proposed.stream().allMatch(day -> eligible(day.plan().getPerson()))
                ? schedule.choose(options, cars) : null;
        boolean repair = choice == null;
        if (repair || !reprice.isEmpty()) {
            var alternatives = new ArrayList<List<Day>>();
            var unchanged = proposed.stream().filter(d -> frozen.contains(d.plan().getPerson().getId())).toList();
            for (Day day : proposed) {
                var person = day.plan().getPerson();
                boolean affected = reprice.contains(person.getId()) || !eligible(person)
                        || (repair && (cars.isEmpty() || contested(day,
                                frozen.contains(person.getId()) ? unchanged : proposed, cars)));
                alternatives.add(affected ? alternatives(day, cars) : List.of(day));
            }
            choice = schedule.choose(alternatives, cars);
            if (choice != null && cars.size() == 1 && proposed.size() == 2) {
                choice = applyPreference(home, proposed, alternatives, cars, choice);
            }
        }
        if (choice == null) {
            throw new IllegalStateException("No lawful whole-day allocation for household " + home.getId()
                    + ", vehicles " + home.getVehicleIds() + ", members " + home.getMemberIds());
        }
        choice.bind();
        for (var day : choice.days()) {
            Plan plan = day.plan();
            Plan selected = plan.getPerson().getSelectedPlan();
            if (selected != plan) {
                PopulationUtils.copyFromTo(plan, selected);
                selected.setScore(null);
            }
            // QSim orders requests by the final sequential departure, not a stale route hint.
            var time = new TimeTracker(interpretation);
            for (var element : selected.getPlanElements()) {
                if (element instanceof Leg leg && TransportMode.car.equals(leg.getMode())) {
                    leg.setDepartureTime(time.getTime().seconds());
                }
                time.addElement(element);
            }
        }
        return repair;
    }

    private static boolean contested(Day day, List<Day> proposed, List<Car> cars) {
        for (var claim : day.claims()) {
            if (cars.stream().noneMatch(car -> car.exempt() == claim.exempt())) {
                return true;
            }
            for (var other : proposed) {
                if (other != day && other.claims().stream().anyMatch(c -> c.exempt() == claim.exempt()
                        && !c.follows(claim) && !claim.follows(c))) {
                    return true;
                }
            }
        }
        return false;
    }

    private HouseholdSchedule.Choice applyPreference(Household home, List<Day> proposed, List<List<Day>> options,
            List<Car> cars, HouseholdSchedule.Choice ordinary) {
        Object attribute = home.getAttributes().getAttribute("usualCarUsePair");
        if (!(attribute instanceof String pair) || ordinary.bindings().size() != 1
                || proposed.stream().anyMatch(day -> day.claims().size() != 1 || !eligible(day.plan().getPerson()))) {
            return ordinary;
        }
        String[] ids = pair.split(",", -1);
        var a = proposed.getFirst().claims().getFirst();
        var b = proposed.getLast().claims().getFirst();
        if (ids.length != 2 || !Set.of(a.person().toString(), b.person().toString()).containsAll(List.of(ids))
                || ids[0].equals(ids[1]) || !ordinary.bindings().keySet().iterator().next().person().toString().equals(ids[1])
                || !a.origin().equals(b.origin()) || a.release() <= b.start() || b.release() <= a.start()) {
            return ordinary;
        }
        // Reuse already priced, complete days. Require a lawful alternative with H as sole driver.
        var opposite = schedule.choose(options.stream().map(days -> days.stream().filter(day ->
                day.claims().size() == (day.plan().getPerson().getId().toString().equals(ids[0]) ? 1 : 0))
                .toList()).toList(), cars);
        if (opposite == null) {
            return ordinary;
        }
        double gap = ordinary.utility() - opposite.utility();
        home.getAttributes().putAttribute("c1SwitchThreshold", gap);
        return HouseholdVehicleConfigGroup.get(scenario.getConfig()).getPreference() > gap ? opposite : ordinary;
    }

    /** Explore only distinct whole-day refusals and price classes exposed by the evaluated days. */
    private List<Day> alternatives(Day proposed, List<Car> cars) {
        var person = proposed.plan().getPerson();
        boolean allowed = eligible(person) && !cars.isEmpty();
        boolean defaultPrice = defaultExempt(person);
        var prices = new LinkedHashSet<Boolean>();
        cars.forEach(car -> prices.add(car.exempt()));
        var pending = new ArrayDeque<Request>();
        var seen = new HashSet<Request>();
        var result = new ArrayList<Day>();
        var denyAll = new HashSet<Integer>();
        for (int i = 0; i < TripStructureUtils.getTrips(proposed.plan()).size(); i++) {
            denyAll.add(i);
        }
        pending.add(new Request(Set.copyOf(denyAll), Map.of()));
        if (allowed) {
            pending.add(new Request(Set.of(), Map.of()));
            expand(proposed, new Request(Set.of(), Map.of()), prices, defaultPrice, pending);
            if (prices.size() > 1) {
                var opposite = new HashMap<Integer, Boolean>();
                denyAll.forEach(index -> opposite.put(index, !defaultPrice));
                pending.add(new Request(Set.of(), Map.copyOf(opposite)));
            }
        }
        while (!pending.isEmpty()) {
            Request request = pending.removeFirst();
            if (!seen.add(request)) {
                continue;
            }
            HouseholdDayChoice.Result candidate;
            try {
                evaluations++;
                candidate = evaluate.run(person, request.denied, request.prices);
            } catch (HouseholdDayChoice.NoFeasibleDayException e) {
                continue;
            }
            Day day;
            try {
                day = schedule.read(candidate.plan(), candidate.utility(), request.prices, defaultPrice);
            } catch (HouseholdSchedule.InfeasibleChain e) {
                // A revised tour can join two spans priced for different vehicles.
                continue;
            }
            if (day.claims().stream().anyMatch(c -> c.trips().stream().anyMatch(request.denied::contains))) {
                continue;
            }
            result.add(day);
            expand(day, request, prices, defaultPrice, pending);
        }
        return result;
    }

    private static void expand(Day day, Request request, Set<Boolean> prices, boolean defaultPrice,
                               ArrayDeque<Request> pending) {
        for (var claim : day.claims()) {
            var denied = new HashSet<>(request.denied);
            denied.addAll(claim.trips());
            var remaining = new HashMap<>(request.prices);
            claim.trips().forEach(remaining::remove);
            pending.add(new Request(Set.copyOf(denied), Map.copyOf(remaining)));
            for (boolean price : prices) {
                if (price != claim.exempt()) {
                    var changed = new HashMap<>(request.prices);
                    for (int index : claim.trips()) {
                        if (price == defaultPrice) {
                            changed.remove(index);
                        } else {
                            changed.put(index, price);
                        }
                    }
                    pending.add(new Request(request.denied, Map.copyOf(changed)));
                }
            }
        }
    }
}
