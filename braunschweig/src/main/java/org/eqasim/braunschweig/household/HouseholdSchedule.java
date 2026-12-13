package org.eqasim.braunschweig.household;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.network.Link;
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

    record Claim(Id<Person> person, Set<Integer> trips, List<NetworkRoute> routes,
                 double start, double release, boolean exempt) {
        Id<Link> origin() {
            return routes.getFirst().getStartLinkId();
        }

        Id<Link> destination() {
            return routes.getLast().getEndLinkId();
        }

        boolean follows(Claim previous) {
            return previous.release <= start && previous.destination().equals(origin());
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

    Day read(Plan plan, double utility, Map<Integer, Boolean> prices, boolean defaultExempt) {
        var time = new TimeTracker(interpretation);
        var person = plan.getPerson().getId();
        var claims = new ArrayList<Claim>();
        var routes = new ArrayList<NetworkRoute>();
        var used = new LinkedHashSet<Integer>();
        double start = 0;
        double parked = 0;
        boolean exempt = false;
        int index = 0;
        boolean visitedHome = false;
        for (var trip : TripStructureUtils.getTrips(plan)) {
            time.addActivity(trip.getOriginActivity());
            boolean home = "home".equals(trip.getOriginActivity().getType());
            visitedHome |= home;
            for (var element : trip.getTripElements()) {
                if (element instanceof Leg leg && TransportMode.car.equals(leg.getMode())) {
                    if (!(leg.getRoute() instanceof NetworkRoute route) || route.getStartLinkId() == null
                            || route.getEndLinkId() == null) {
                        throw new IllegalArgumentException("Missing physical car route for " + person + " trip " + index);
                    }
                    boolean price = prices.getOrDefault(index, defaultExempt);
                    if (routes.isEmpty()) {
                        if (visitedHome && !home) {
                            throw new InfeasibleChain("Unreachable pickup for " + person + " trip " + index);
                        }
                        start = home ? Math.floor(time.getTime().seconds() / step) * step : 0;
                        exempt = price;
                    } else if (!routes.getLast().getEndLinkId().equals(route.getStartLinkId()) || price != exempt) {
                        throw new InfeasibleChain("Incompatible car continuation for " + person + " trip " + index);
                    }
                    used.add(index);
                    routes.add(route);
                    parked = Math.ceil(time.addLeg(leg).seconds() / step) * step;
                } else {
                    time.addElement(element);
                }
            }
            if (!routes.isEmpty() && "home".equals(trip.getDestinationActivity().getType())
                    && used.contains(index)) {
                claims.add(new Claim(person, Set.copyOf(used), List.copyOf(routes), start, parked, exempt));
                routes.clear();
                used.clear();
            }
            index++;
        }
        if (!routes.isEmpty()) {
            claims.add(new Claim(person, Set.copyOf(used), List.copyOf(routes), start, Double.POSITIVE_INFINITY, exempt));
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
                place(days, utility, claims, new HashMap<>(), new LinkedHashMap<>(), 0, seed);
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
            if (best != null && utility == best.utility && changes > best.changes) {
                return;
            }
            if (claims.size() == assignments.size()) {
                if (best == null || utility > best.utility || (utility == best.utility
                        && (changes < best.changes || (changes == best.changes && tie < best.tie)))) {
                    best = new Choice(List.copyOf(days), Map.copyOf(assignments), utility, changes, tie);
                }
                return;
            }
            var next = claims.get(assignments.size());
            for (var car : cars) {
                var previous = latest.get(car);
                if (next.exempt != car.exempt || (previous != null && !next.follows(previous))) {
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
                long order = new java.util.SplittableRandom(tie ^ next.person.toString().hashCode()
                        ^ ((long) car.id.toString().hashCode() << 32)).nextLong();
                place(days, utility, claims, latest, assignments, changes + delta, order);
                assignments.remove(next);
                latest.put(car, previous);
            }
        }
    }
}
