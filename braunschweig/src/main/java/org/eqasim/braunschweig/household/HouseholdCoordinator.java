package org.eqasim.braunschweig.household;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.eqasim.braunschweig.household.HouseholdSchedule.Car;
import org.eqasim.braunschweig.household.HouseholdSchedule.Day;
import org.eqasim.braunschweig.mode_choice.costs.DrivingCost;
import org.eqasim.braunschweig.mode_choice.costs.DrivingCostConfigGroup;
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
import org.matsim.vehicles.VehicleType;

import com.google.inject.Inject;
import com.google.inject.Provider;

/**
 * All personal choices have completed before this hook, including in the standalone pass.
 *
 * <p>The checks across households run on one thread before the first pass, and only then: members and cars stay the same
 * during a run. In every pass the workers begin with the households that have the longest tours. Their choices take longest,
 * and at the end of a pass they would keep the other threads waiting. A worker writes only the plans and attributes of its
 * household and an evaluation reads no other household, so the result depends neither on this order nor on the number of
 * threads.
 *
 * <p>A household without a lawful use of its cars stays unresolved: its members keep their selected days, all of them
 * drive routing cars of their own and the household carries the attribute {@value #UNRESOLVED}, until a later pass solves
 * it or none of its members needs a car any more. The workers only decide which households these are. Vehicle ids, new
 * vehicles and attributes follow on the calling thread after the pool has ended, in the order of the file. The message
 * about them counts the causes.
 *
 * <p>The run stops if the unresolved households exceed {@link HouseholdVehicleConfigGroup#getMaxUnresolvedShare()} of the
 * resident households with a driver. These are the households in which, in this pass, a member has a car leg or may get
 * one by a choice under the tariff of a household car.
 *
 * <p>With the module braunschweigDrivingCosts every household car must carry {@value #CAR_COST}, and the line of a pass
 * counts the car trips on household cars ({@code householdCarTrips}) and among them those whose car costs more than
 * {@value #COST_TOLERANCE_EUR_KM} EUR per km more or less than the person's {@code drivingCostPerKm}, with which the day
 * choice priced them ({@code otherCostCarTrips}). Trips on routing cars are in neither number. The count only reports: it
 * changes no allocation.
 *
 * <p>The standalone pass writes neither vehicles nor households. That needs no hand-over: the pass before iteration 0 of
 * the run coordinates again and creates the routing cars it needs.
 */
public final class HouseholdCoordinator implements BeforeMobsimListener, StandaloneModeChoicePerformer.AfterChoice {
    static final String STOCK_COUNT = "householdVehicleCountV1";
    static final String UNRESOLVED = "householdCarsUnresolved";
    private static final String SWITCH_THRESHOLD = "c1SwitchThreshold";
    /** Type of the cars that belong to no household and only make a person's car trips routable. */
    static final String ROUTING_CAR_TYPE = "default_car";
    private static final int NAMED_HOUSEHOLDS = 20;
    /** Vehicle attribute (java.lang.Double): cost per kilometre of the car, EUR per km. */
    private static final String CAR_COST = "driving_cost_eur_per_km";
    private static final double COST_TOLERANCE_EUR_KM = 0.01;

    @FunctionalInterface
    interface Evaluate {
        HouseholdDayChoice.Result run(Person person, Set<Integer> denied, Map<Integer, Boolean> prices);
    }

    private record Request(Set<Integer> denied, Map<Integer, Boolean> prices) {}

    /** One resident household that passed all checks. */
    private record Residents(Household home, List<Person> members, List<Car> cars) {}

    /** Why a household has no lawful use of its cars. The first that applies to one of its drivers counts. */
    private enum Cause {
        /** The selected day needs the car at a place where it is not, and no other day is lawful. */
        CAR_ELSEWHERE("a car is not where its driver needs it"),
        /** Every evaluated day breaks a rule, for example a fixed tour of a person who may not drive. */
        NO_DAY("a driver has no lawful day"),
        /** Every driver has a lawful day, but they do not fit together. */
        TOO_FEW_CARS("more cars needed at one time than there are");

        final String text;

        Cause(String text) {
            this.text = text;
        }
    }

    private final Scenario scenario;
    private final HouseholdSchedule schedule;
    private final TimeInterpretation interpretation;
    private final boolean evPricing;
    private final boolean drivingCosts;
    private final Supplier<Evaluate> evaluators;
    private final int threads;
    /** The checked households, kept for the whole run. Empty before the first pass. */
    private List<Residents> residents = List.of();
    /** The indices of the same households in the order of work. */
    private int[] order;
    /** One evaluator per worker, kept for the whole run. Empty until a household needs a choice. */
    private List<Evaluate> workerEvaluators = List.of();

    @Inject
    public HouseholdCoordinator(Scenario scenario, Provider<HouseholdDayChoice> choices) {
        this(scenario, HouseholdVehicleConfigGroup.get(scenario.getConfig()).evPricing, () -> {
            var choice = choices.get();
            return (person, denied, prices) -> choice.evaluate(person, person.getSelectedPlan(), denied, prices);
        }, scenario.getConfig().global().getNumberOfThreads());
    }

    HouseholdCoordinator(Scenario scenario, boolean evPricing, Evaluate evaluate) {
        this(scenario, evPricing, () -> evaluate, 1);
    }

    /** @param evaluators called once per worker, never concurrently: a day choice owns a router and a cache */
    HouseholdCoordinator(Scenario scenario, boolean evPricing, Supplier<Evaluate> evaluators, int threads) {
        if (threads < 1) {
            throw new IllegalArgumentException(
                    "Coordinating household cars needs at least one thread (global.numberOfThreads), got " + threads);
        }
        this.scenario = scenario;
        this.evPricing = evPricing;
        this.evaluators = evaluators;
        this.threads = threads;
        var config = scenario.getConfig();
        drivingCosts = DrivingCostConfigGroup.active(config) != null;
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
        long start = System.nanoTime();
        if (residents.isEmpty()) {
            residents = check();
            order = longestToursFirst(residents);
        }
        var households = residents;
        var queue = new Queue(households, order, times, initialChoice);
        var workers = IntStream.range(0, threads).mapToObj(i -> new Worker(i, queue)).toList();
        var names = Thread.ofPlatform().daemon().name("household-cars-", 0).factory();
        // Closing the pool waits for its workers, so none still changes a plan after this method has ended.
        try (var pool = Executors.newFixedThreadPool(threads, names)) {
            try {
                workers.forEach(pool::execute);
                pool.shutdown();
                pool.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
            } finally {
                queue.cancelled = true;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while coordinating household cars", e);
        }
        queue.throwFirstFailure();
        var causes = new TreeMap<Integer, Cause>();
        workers.forEach(w -> causes.putAll(w.unresolved));
        var unresolved = causes.keySet().stream().map(households::get).toList();
        int driverHouseholds = workers.stream().mapToInt(w -> w.driverHouseholds).sum();
        // One parseable line per pass. The evaluation seconds are summed over all threads, without creating the evaluators.
        LogManager.getLogger(getClass()).info(String.format(Locale.ROOT, "Resident households=%d, repairs=%d, "
                + "extra DMC evaluations=%d, choiceHouseholds=%d, evaluationSeconds=%.3f, wallSeconds=%.3f, threads=%d, "
                + "unresolved=%d, driverHouseholds=%d",
                households.size(), workers.stream().mapToInt(w -> w.repairs).sum(),
                workers.stream().mapToInt(w -> w.evaluations).sum(), workers.stream().mapToInt(w -> w.choices).sum(),
                workers.stream().mapToLong(w -> w.evaluationNanos).sum() / 1e9, (System.nanoTime() - start) / 1e9, threads,
                unresolved.size(), driverHouseholds) + (drivingCosts ? otherCostCounts(workers) : ""));
        if (!unresolved.isEmpty()) {
            checkLimit(unresolved, causes.values(), driverHouseholds);
            unresolved.forEach(this::useRoutingCars);
        }
    }

    private static String otherCostCounts(List<Worker> workers) {
        long trips = workers.stream().mapToLong(w -> w.householdCarTrips).sum();
        long other = workers.stream().mapToLong(w -> w.otherCostCarTrips).sum();
        return String.format(Locale.ROOT, ", householdCarTrips=%d, otherCostCarTrips=%d, otherCostPercent=%.2f", trips,
                other, trips == 0 ? 0.0 : 100.0 * other / trips);
    }

    /** Adds the car trips of a solved household whose car is one of its own to the counters of the worker. */
    private void countOtherCosts(Residents household, Worker worker) {
        var vehicles = scenario.getVehicles().getVehicles();
        for (var person : household.members()) {
            for (var route : carRoutes(person)) {
                var id = route.getVehicleId();
                if (household.cars().stream().noneMatch(car -> car.id().equals(id))) {
                    continue;
                }
                worker.householdCarTrips++;
                double carCost = (Double) vehicles.get(id).getAttributes().getAttribute(CAR_COST); // checked with the stock
                if (Math.abs(carCost - DrivingCost.ofPerson(person)) > COST_TOLERANCE_EUR_KM + 1e-12) {
                    worker.otherCostCarTrips++;
                }
            }
        }
    }

    private void checkLimit(List<Residents> unresolved, Collection<Cause> causes, int driverHouseholds) {
        double share = (double) unresolved.size() / driverHouseholds;
        double limit = HouseholdVehicleConfigGroup.get(scenario.getConfig()).getMaxUnresolvedShare();
        String message = String.format(Locale.ROOT, "No lawful whole-day allocation of the household cars for %d of %d "
                + "resident households with a driver (share %.6f, maxUnresolvedShare %s; %s): %s%s", unresolved.size(),
                driverHouseholds, share, limit, Stream.of(Cause.values()).filter(causes::contains)
                        .map(cause -> cause.text + " " + Collections.frequency(causes, cause))
                        .collect(Collectors.joining(", ")),
                unresolved.stream().limit(NAMED_HOUSEHOLDS)
                        .map(household -> household.home().getId().toString()).collect(Collectors.joining(", ")),
                unresolved.size() > NAMED_HOUSEHOLDS ? ", ..." : "");
        if (share > limit) {
            throw new IllegalStateException(message);
        }
        LogManager.getLogger(getClass()).warn(message);
    }

    /** Also the owner of a household car leaves it at home, so no car of the household has to be handed over. */
    private void useRoutingCars(Residents household) {
        for (var person : household.members()) {
            var routes = carRoutes(person);
            if (!routes.isEmpty()) {
                var car = routingCar(person.getId());
                routes.forEach(route -> route.setVehicleId(car));
            }
        }
        household.home().getAttributes().putAttribute(UNRESOLVED, true);
    }

    private Id<Vehicle> routingCar(Id<Person> person) {
        var vehicles = scenario.getVehicles();
        var own = vehicles.getVehicles().get(Id.createVehicleId(person + ":car"));
        if (isRoutingCar(own)) {
            return own.getId();
        }
        var id = Id.createVehicleId(person + ":routing");
        if (!vehicles.getVehicles().containsKey(id)) {
            var type = vehicles.getVehicleTypes().get(Id.create(ROUTING_CAR_TYPE, VehicleType.class));
            if (type == null) {
                throw new IllegalStateException("Missing vehicle type " + ROUTING_CAR_TYPE + " for the routing car " + id);
            }
            vehicles.addVehicle(vehicles.getFactory().createVehicle(id, type));
        }
        return id;
    }

    static boolean isRoutingCar(Vehicle vehicle) {
        return vehicle != null && ROUTING_CAR_TYPE.equals(vehicle.getType().getId().toString());
    }

    private static List<NetworkRoute> carRoutes(Person person) {
        var routes = new ArrayList<NetworkRoute>();
        int index = 0;
        for (var trip : TripStructureUtils.getTrips(person.getSelectedPlan())) {
            for (var leg : trip.getLegsOnly()) {
                if (TransportMode.car.equals(leg.getMode())) {
                    routes.add(HouseholdSchedule.carRoute(leg, person.getId(), index));
                }
            }
            index++;
        }
        return routes;
    }

    /** Everything that needs a view across households, before the first of them is changed. */
    private List<Residents> check() {
        var households = new ArrayList<Residents>();
        var stock = new HashSet<Id<Vehicle>>();
        var members = new HashSet<Id<Person>>();
        for (var home : scenario.getHouseholds().getHouseholds().values()) {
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
                if (!stock.add(id) || vehicle == null || isRoutingCar(vehicle)) {
                    throw new IllegalStateException("Duplicate, absent or placeholder household vehicle " + id);
                }
                Object drive = vehicle.getAttributes().getAttribute("powertrain");
                if (evPricing && !(drive instanceof String)) {
                    throw new IllegalStateException("Missing powertrain for household vehicle " + id);
                }
                if (drivingCosts) {
                    DrivingCost.require(vehicle.getAttributes().getAttribute(CAR_COST),
                            "household vehicle " + id + ": " + CAR_COST);
                }
                cars.add(new Car(id, evPricing && ("bev".equals(drive) || "phev".equals(drive))));
            }
            var persons = new ArrayList<Person>();
            for (var member : home.getMemberIds()) {
                var person = scenario.getPopulation().getPersons().get(member);
                if (!members.add(member) || person == null) {
                    throw new IllegalStateException("Missing or duplicate household member " + member);
                }
                Object declared = person.getAttributes().getAttribute("householdId");
                if (declared != null && !home.getId().toString().equals(declared.toString())) {
                    throw new IllegalStateException("Resident " + member + " declares household " + declared
                            + " but is listed in " + home.getId());
                }
                persons.add(person);
            }
            households.add(new Residents(home, persons, cars));
        }
        if (households.isEmpty()) {
            throw new IllegalStateException("Missing householdVehicleCountV1 inventory, regenerate the scenario");
        }
        for (Person person : scenario.getPopulation().getPersons().values()) {
            if (PopulationUtils.getSubpopulation(person) == null && !members.contains(person.getId())) {
                throw new IllegalStateException("Resident " + person.getId() + " missing from household inventory");
            }
        }
        return households;
    }

    /** The activities of a plan do not change during a run, and with them the number of its trips. */
    private static int[] longestToursFirst(List<Residents> households) {
        int[] lengths = households.stream().mapToInt(HouseholdCoordinator::longestTour).toArray();
        return IntStream.range(0, lengths.length).boxed().sorted(Comparator.comparingInt(index -> -lengths[index]))
                .mapToInt(Integer::intValue).toArray();
    }

    /** The largest number of trips that a member makes before coming home. */
    private static int longestTour(Residents household) {
        int longest = 0;
        for (var person : household.members()) {
            int trips = 0;
            for (var trip : TripStructureUtils.getTrips(person.getSelectedPlan())) {
                trips++;
                longest = Math.max(longest, trips);
                if ("home".equals(trip.getDestinationActivity().getType())) {
                    trips = 0;
                }
            }
        }
        return longest;
    }

    /** The households of one pass in the order of the file, the order of work, and the first of the file that failed. */
    private static final class Queue {
        final List<Residents> households;
        private final int[] order;
        final TravelTime times;
        final boolean initialChoice;
        volatile boolean cancelled;
        private final AtomicInteger next = new AtomicInteger();
        private volatile int failedIndex = Integer.MAX_VALUE;
        private Throwable failure;

        Queue(List<Residents> households, int[] order, TravelTime times, boolean initialChoice) {
            this.households = households;
            this.order = order;
            this.times = times;
            this.initialChoice = initialChoice;
        }

        /**
         * The index of the next household, or -1. After a failure only the households before it in the file go on, so the
         * first failure of the file is found whatever the order of work and the number of threads.
         */
        int take() {
            while (!cancelled) {
                int position = next.getAndIncrement();
                if (position >= order.length) {
                    break;
                }
                if (order[position] <= failedIndex) {
                    return order[position];
                }
            }
            return -1;
        }

        synchronized void fail(int index, Throwable cause) {
            var other = cause;
            if (index < failedIndex) {
                other = failure;
                failedIndex = index;
                failure = cause;
            }
            // Nothing is lost when several households fail. One throwable cannot suppress itself.
            if (other != null && other != failure) {
                failure.addSuppressed(other);
            }
        }

        synchronized void throwFirstFailure() {
            if (failure == null) {
                return;
            }
            var id = households.get(failedIndex).home().getId();
            if (failure instanceof Error error) {
                LogManager.getLogger(HouseholdCoordinator.class).error("Error while coordinating the cars of household {}", id);
                throw error;
            }
            throw new IllegalStateException("Cannot coordinate the cars of household " + id + ": " + failure, failure);
        }
    }

    /**
     * All evaluators are created together on the first need. A new router advances the seed counter of MatsimRandom, so
     * thread timing must not decide how many are created.
     */
    private synchronized Evaluate evaluator(int worker) {
        if (workerEvaluators.isEmpty()) {
            workerEvaluators = Stream.generate(evaluators).limit(threads).toList();
        }
        return workerEvaluators.get(worker);
    }

    /** Works on one household after the other. Its counters are read after the pool has ended. */
    private final class Worker implements Runnable {
        final int number;
        final Queue queue;
        Evaluate evaluate;
        /** The households without a lawful day by their index. */
        final Map<Integer, Cause> unresolved = new HashMap<>();
        int driverHouseholds;
        int repairs;
        int choices;
        int evaluations;
        long evaluationNanos;
        long householdCarTrips;
        long otherCostCarTrips;

        Worker(int number, Queue queue) {
            this.number = number;
            this.queue = queue;
        }

        @Override
        public void run() {
            for (int index = queue.take(); index >= 0; index = queue.take()) {
                var household = queue.households.get(index);
                try {
                    var cause = HouseholdRoutes.rememberDuring(
                            () -> coordinate(household, queue.times, queue.initialChoice, this));
                    if (cause != null) {
                        unresolved.put(index, cause);
                    } else if (drivingCosts) {
                        countOtherCosts(household, this);
                    }
                } catch (Throwable e) { // kept for the calling thread, errors included
                    queue.fail(index, e);
                }
            }
        }

        HouseholdDayChoice.Result evaluate(Person person, Request request) {
            if (evaluate == null) {
                evaluate = evaluator(number);
            }
            evaluations++;
            long start = System.nanoTime();
            try {
                return evaluate.run(person, request.denied, request.prices);
            } finally {
                evaluationNanos += System.nanoTime() - start;
            }
        }
    }

    /** @return why the household has no lawful use of its cars, or null if it has one */
    private Cause coordinate(Residents household, TravelTime times, boolean initialChoice, Worker worker) {
        // Results of an earlier pass
        household.home().getAttributes().removeAttribute(SWITCH_THRESHOLD);
        household.home().getAttributes().removeAttribute(UNRESOLVED);
        var cars = household.cars();
        var drivers = new ArrayList<Day>();
        var broken = new HashSet<Id<Person>>();
        var reconsider = new HashSet<Id<Person>>();
        var frozen = new HashSet<Id<Person>>();
        for (var person : household.members()) {
            var member = person.getId();
            var plan = person.getSelectedPlan();
            boolean drives = TripStructureUtils.getLegs(plan).stream()
                    .anyMatch(leg -> TransportMode.car.equals(leg.getMode()));
            boolean innovating = initialChoice || (times != null && plan.getScore() == null);
            boolean personalPrice = defaultExempt(person);
            if (evPricing && innovating && eligible(person)
                    && cars.stream().anyMatch(car -> car.exempt() != personalPrice)
                    && TripStructureUtils.getTrips(plan).stream()
                            .anyMatch(trip -> HouseholdSchedule.hasZone(trip.getDestinationActivity()))) {
                reconsider.add(member);
            }
            if (drives || reconsider.contains(member)) {
                if (!innovating) {
                    frozen.add(member);
                }
                if (drives && times != null) {
                    refresh(plan, times);
                }
                var assigned = new HashMap<Integer, Boolean>();
                if (evPricing && !innovating) {
                    int index = 0;
                    for (var trip : TripStructureUtils.getTrips(plan)) {
                        if (!HouseholdSchedule.hasZone(trip.getDestinationActivity())) {
                            index++;
                            continue;
                        }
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
                try {
                    drivers.add(schedule.read(plan, 0, assigned, personalPrice));
                } catch (HouseholdSchedule.InfeasibleChain e) {
                    // Keep the original plan as input only. It must be replaced by a lawful DMC day.
                    broken.add(member);
                    reconsider.add(member);
                    drivers.add(new Day(plan, 0, List.of()));
                }
            }
        }
        if (drivers.isEmpty()) {
            return null;
        }
        worker.driverHouseholds++;
        var cause = allocate(household.home(), drivers, cars, broken, reconsider, frozen, worker);
        if (cause == null) {
            return null;
        }
        for (var person : household.members()) {
            carRoutes(person); // a missing route is broken input and must not hide behind the unsolvable day
            setDepartures(person.getSelectedPlan());
        }
        return cause;
    }

    /** QSim orders requests by the final sequential departure, not a stale route hint. */
    private void setDepartures(Plan plan) {
        var time = new TimeTracker(interpretation);
        for (var element : plan.getPlanElements()) {
            if (element instanceof Leg leg && TransportMode.car.equals(leg.getMode())) {
                leg.setDepartureTime(time.getTime().seconds());
            }
            time.addElement(element);
        }
    }

    private boolean defaultExempt(Person person) {
        return evPricing && Boolean.TRUE.equals(person.getAttributes()
                .getAttribute(ZoneParkingCarCostModel.EV_EXEMPT_ATTRIBUTE));
    }

    private static boolean eligible(Person person) {
        var attributes = person.getAttributes();
        var availability = attributes.getAttribute("carAvailability");
        return "yes".equals(attributes.getAttribute("hasLicense"))
                && attributes.getAttribute("age") instanceof Number age && age.intValue() >= 18
                && ("all".equals(availability) || "some".equals(availability));
    }

    /** @return why there is no lawful choice, or null if there is one. Without one the selected plans are unchanged. */
    private Cause allocate(Household home, List<Day> proposed, List<Car> cars, Set<Id<Person>> broken,
                           Set<Id<Person>> reconsider, Set<Id<Person>> frozen, Worker worker) {
        var options = proposed.stream().map(List::of).toList();
        var choice = proposed.stream().allMatch(day -> eligible(day.plan().getPerson()))
                ? schedule.choose(options, cars) : null;
        boolean repair = choice == null;
        var alternatives = new ArrayList<>(options);
        if (repair || !reconsider.isEmpty()) {
            worker.choices++;
            var unchanged = proposed.stream().filter(d -> frozen.contains(d.plan().getPerson().getId())).toList();
            var pending = new ArrayDeque<Integer>();
            var unexamined = new ArrayList<Integer>();
            for (int i = 0; i < proposed.size(); i++) {
                var day = proposed.get(i);
                var person = day.plan().getPerson();
                boolean affected = reconsider.contains(person.getId()) || !eligible(person)
                        || (repair && (cars.isEmpty() || contested(day,
                                frozen.contains(person.getId()) ? unchanged : proposed, cars)));
                if (affected) {
                    pending.add(i);
                } else if (!frozen.contains(person.getId())) {
                    unexamined.add(i);
                }
            }
            // A new tariff can turn a walk into a competing car claim. Compare the
            // other driver's loss too, including conflicts exposed by revised days.
            while (!pending.isEmpty()) {
                int i = pending.removeFirst();
                var revised = alternatives(proposed.get(i), cars, repair || proposed.size() > 1, worker);
                alternatives.set(i, revised);
                for (var it = unexamined.iterator(); it.hasNext();) {
                    int other = it.next();
                    if (contested(proposed.get(other), revised, cars)) {
                        pending.add(other);
                        it.remove();
                    }
                }
            }
            choice = schedule.choose(alternatives, cars);
            if (choice == null && !repair && proposed.size() == 1) {
                // A price change can produce an unreachable pickup. Retry with car refusals.
                choice = schedule.choose(List.of(alternatives(proposed.getFirst(), cars, true, worker)), cars);
            }
            if (choice != null && cars.size() == 1 && proposed.size() == 2) {
                choice = applyPreference(home, proposed, alternatives, cars, choice);
            }
        }
        if (choice == null) {
            return IntStream.range(0, proposed.size()).filter(i -> alternatives.get(i).isEmpty())
                    .mapToObj(i -> broken.contains(proposed.get(i).plan().getPerson().getId())
                            ? Cause.CAR_ELSEWHERE : Cause.NO_DAY)
                    .min(Comparator.naturalOrder()).orElse(Cause.TOO_FEW_CARS);
        }
        if (repair) {
            worker.repairs++;
        }
        choice.bind();
        for (var day : choice.days()) {
            Plan plan = day.plan();
            Plan selected = plan.getPerson().getSelectedPlan();
            if (selected != plan) {
                PopulationUtils.copyFromTo(plan, selected);
                selected.setScore(null);
            }
            setDepartures(selected);
        }
        return null;
    }

    private static boolean contested(Day day, List<Day> proposed, List<Car> cars) {
        for (var claim : day.claims()) {
            if (cars.stream().noneMatch(claim::accepts)) {
                return true;
            }
            for (var other : proposed) {
                if (other != day && other.claims().stream().anyMatch(c ->
                        (c.exempt() == null || claim.exempt() == null || c.exempt().equals(claim.exempt()))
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
        home.getAttributes().putAttribute(SWITCH_THRESHOLD, gap);
        return HouseholdVehicleConfigGroup.get(scenario.getConfig()).getPreference() > gap ? opposite : ordinary;
    }

    /** Explore only distinct whole-day refusals and price classes exposed by the evaluated days. */
    private List<Day> alternatives(Day proposed, List<Car> cars, boolean allowRefusals, Worker worker) {
        var person = proposed.plan().getPerson();
        boolean allowed = eligible(person) && !cars.isEmpty();
        boolean defaultPrice = defaultExempt(person);
        var prices = new LinkedHashSet<Boolean>();
        cars.forEach(car -> prices.add(car.exempt()));
        var pending = new ArrayDeque<Request>();
        var seen = new HashSet<Request>();
        var result = new ArrayList<Day>();
        var denyAll = new HashSet<Integer>();
        var trips = TripStructureUtils.getTrips(proposed.plan());
        var zoned = new HashSet<Integer>();
        for (int i = 0; i < trips.size(); i++) {
            denyAll.add(i);
            if (evPricing && HouseholdSchedule.hasZone(trips.get(i).getDestinationActivity())) {
                zoned.add(i);
            }
        }
        if (allowRefusals) {
            pending.add(new Request(Set.copyOf(denyAll), Map.of()));
        }
        if (allowed) {
            if (prices.contains(defaultPrice) || zoned.isEmpty()) {
                var ordinary = new Request(Set.of(), Map.of());
                pending.add(ordinary);
                expand(proposed, ordinary, zoned, prices, defaultPrice, allowRefusals, pending);
            }
            if (prices.contains(!defaultPrice) && !zoned.isEmpty()) {
                var opposite = new HashMap<Integer, Boolean>();
                zoned.forEach(index -> opposite.put(index, !defaultPrice));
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
                candidate = worker.evaluate(person, request);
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
            expand(day, request, zoned, prices, defaultPrice, allowRefusals, pending);
        }
        return result;
    }

    private static void expand(Day day, Request request, Set<Integer> zoned, Set<Boolean> prices, boolean defaultPrice,
                               boolean allowRefusals, ArrayDeque<Request> pending) {
        for (var claim : day.claims()) {
            if (allowRefusals) {
                var denied = new HashSet<>(request.denied);
                denied.addAll(claim.trips());
                var remaining = new HashMap<>(request.prices);
                claim.trips().forEach(remaining::remove);
                pending.add(new Request(Set.copyOf(denied), Map.copyOf(remaining)));
            }
            for (boolean price : prices) {
                if (claim.exempt() != null && price != claim.exempt()) {
                    var changed = new HashMap<>(request.prices);
                    for (int index : claim.trips()) {
                        if (!zoned.contains(index)) {
                            continue;
                        }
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
