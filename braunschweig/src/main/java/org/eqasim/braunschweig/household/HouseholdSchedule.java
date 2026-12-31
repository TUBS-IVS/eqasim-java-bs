package org.eqasim.braunschweig.household;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eqasim.braunschweig.parking.ZoneParkingCarCostModel;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.utils.timing.TimeInterpretation;
import org.matsim.core.utils.timing.TimeTracker;
import org.matsim.vehicles.Vehicle;

/** Physical custody is continuous between home returns, including non-driving time. */
final class HouseholdSchedule {
    record Car(Id<Vehicle> id, boolean exempt) {}

    static final class InfeasibleChain extends IllegalArgumentException {
        InfeasibleChain(String message) {
            super(message);
        }
    }

    // A claim without a priced destination can use either class of car.
    record Claim(Id<Person> person, Set<Integer> trips, List<NetworkRoute> routes,
                 double start, double parked, double release, Boolean exempt) {
        boolean accepts(Car car) {
            return exempt == null || exempt == car.exempt;
        }

        Id<Link> origin() {
            return routes.getFirst().getStartLinkId();
        }

        Id<Link> destination() {
            return routes.getLast().getEndLinkId();
        }

        boolean follows(Claim previous) {
            // TimeTracker already sequences a single driver's legs. Only a handover
            // to another driver needs the conservative simulation-step boundary.
            double available = person.equals(previous.person) ? previous.parked : previous.release;
            return available <= start && previous.destination().equals(origin());
        }
    }

    record Day(Plan plan, double utility, List<Claim> claims) {
        Day {
            if (!Double.isFinite(utility)) {
                throw new IllegalArgumentException("Non-finite day utility for " + plan.getPerson().getId());
            }
        }
    }

    record Choice(List<Day> days, Map<Claim, Car> bindings, double utility, int changes, long tie) {
        void bind() {
            bindings.forEach((claim, car) -> claim.routes.forEach(route -> route.setVehicleId(car.id)));
        }
    }

    private final TimeInterpretation interpretation;
    private final double step;
    private final long seed;

    HouseholdSchedule(TimeInterpretation interpretation, double step, long seed) {
        this.interpretation = interpretation;
        this.step = step;
        this.seed = seed;
    }

    static boolean hasZone(Activity destination) {
        return destination.getAttributes().getAttribute(ZoneParkingCarCostModel.ZONE_ATTRIBUTE) != null;
    }

    private static boolean samePlace(Activity home, Activity origin) {
        if (home.getFacilityId() != null && origin.getFacilityId() != null) {
            return home.getFacilityId().equals(origin.getFacilityId());
        }
        return home.getLinkId() != null && home.getLinkId().equals(origin.getLinkId());
    }

    /** The route of a car leg. Without one the input is broken, which is never an unsolvable day. */
    static NetworkRoute carRoute(Leg leg, Id<Person> person, int trip) {
        if (!(leg.getRoute() instanceof NetworkRoute route) || route.getStartLinkId() == null
                || route.getEndLinkId() == null) {
            throw new IllegalArgumentException("Missing physical car route for " + person + " trip " + trip);
        }
        return route;
    }

    Day read(Plan plan, double utility, Map<Integer, Boolean> prices, boolean defaultExempt) {
        var time = new TimeTracker(interpretation);
        var person = plan.getPerson().getId();
        var claims = new ArrayList<Claim>();
        var routes = new ArrayList<NetworkRoute>();
        var used = new LinkedHashSet<Integer>();
        double start = 0;
        double parked = 0;
        Boolean exempt = null;
        int index = 0;
        Activity home = null;
        for (var trip : TripStructureUtils.getTrips(plan)) {
            var origin = trip.getOriginActivity();
            time.addActivity(origin);
            if ("home".equals(origin.getType())) {
                home = origin;
            }
            for (var element : trip.getTripElements()) {
                if (element instanceof Leg leg && TransportMode.car.equals(leg.getMode())) {
                    var route = carRoute(leg, person, index);
                    if (routes.isEmpty()) {
                        if (home != null && home != origin && !samePlace(home, origin)) {
                            throw new InfeasibleChain("Unreachable pickup for " + person + " trip " + index);
                        }
                        start = home == null ? 0 : time.getTime().seconds();
                        exempt = null;
                    } else if (!routes.getLast().getEndLinkId().equals(route.getStartLinkId())) {
                        throw new InfeasibleChain("Incompatible car continuation for " + person + " trip " + index);
                    }
                    if (hasZone(trip.getDestinationActivity()) || prices.containsKey(index)) {
                        boolean price = prices.getOrDefault(index, defaultExempt);
                        if (exempt != null && price != exempt) {
                            throw new InfeasibleChain("Incompatible parking tariffs for " + person + " trip " + index);
                        }
                        exempt = price;
                    }
                    used.add(index);
                    routes.add(route);
                    parked = time.addLeg(leg).seconds();
                } else {
                    time.addElement(element);
                }
            }
            if (!routes.isEmpty() && "home".equals(trip.getDestinationActivity().getType())
                    && used.contains(index)) {
                claims.add(new Claim(person, Set.copyOf(used), List.copyOf(routes), start, parked,
                        Math.ceil(parked / step) * step, exempt));
                routes.clear();
                used.clear();
            }
            index++;
        }
        if (!routes.isEmpty()) {
            claims.add(new Claim(person, Set.copyOf(used), List.copyOf(routes), start,
                    Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, exempt));
        }
        return new Day(plan, utility, List.copyOf(claims));
    }

    /** Search complete evaluated days only. A vehicle is never released by the end of a single leg. */
    Choice choose(List<List<Day>> options, List<Car> cars) {
        var search = new Search(options, cars);
        search.consider(new ArrayList<>(), 0);
        return search.best;
    }

    private final class Search {
        final List<List<Day>> options;
        final List<Car> cars;
        final double[] upper;
        Choice best;

        Search(List<List<Day>> options, List<Car> cars) {
            this.options = options;
            this.cars = cars;
            upper = new double[options.size() + 1];
            for (int i = options.size() - 1; i >= 0; i--) {
                upper[i] = upper[i + 1] + options.get(i).stream().mapToDouble(Day::utility).max()
                        .orElse(Double.NEGATIVE_INFINITY);
            }
        }

        void consider(List<Day> days, double utility) {
            int index = days.size();
            if (best != null && utility + upper[index] < best.utility) {
                return;
            }
            if (index == options.size()) {
                var claims = days.stream().flatMap(day -> day.claims.stream())
                        .sorted(Comparator.comparingDouble(Claim::start).thenComparing(Claim::person)).toList();
                // Break equal-utility driver choices before consulting personal routing IDs.
                long tie = seed;
                for (var claim : claims) {
                    tie = new java.util.SplittableRandom(tie ^ claim.person.toString().hashCode()
                            ^ ((long) claim.trips.hashCode() << 32)).nextLong();
                }
                place(days, utility, claims, new HashMap<>(), new LinkedHashMap<>(), 0, tie);
                return;
            }
            for (Day day : options.get(index)) {
                days.add(day);
                consider(days, utility + day.utility);
                days.removeLast();
            }
        }

        void place(List<Day> days, double utility, List<Claim> claims, Map<Car, Claim> latest,
                   Map<Claim, Car> assignments, int changes, long tie) {
            if (best != null && utility == best.utility
                    && (tie > best.tie || (tie == best.tie && changes >= best.changes))) {
                return;
            }
            if (claims.size() == assignments.size()) {
                if (best == null || utility >= best.utility) {
                    best = new Choice(List.copyOf(days), Map.copyOf(assignments), utility, changes, tie);
                }
                return;
            }
            var next = claims.get(assignments.size());
            for (var car : cars) {
                var previous = latest.get(car);
                if (!next.accepts(car) || (previous != null && !next.follows(previous))) {
                    continue;
                }
                int delta = 0;
                for (var route : next.routes) {
                    if (route.getVehicleId() != null && !car.id.equals(route.getVehicleId())) {
                        delta++;
                    }
                }
                latest.put(car, next);
                assignments.put(next, car);
                place(days, utility, claims, latest, assignments, changes + delta, tie);
                assignments.remove(next);
                latest.put(car, previous);
            }
        }
    }
}
