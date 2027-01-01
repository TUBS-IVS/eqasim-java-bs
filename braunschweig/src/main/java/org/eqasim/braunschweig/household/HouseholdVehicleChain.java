package org.eqasim.braunschweig.household;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ForkJoinPool;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.events.GenericEvent;
import org.matsim.api.core.v01.events.PersonStuckEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.core.mobsim.framework.MobsimAgent;
import org.matsim.core.mobsim.framework.MobsimDriverAgent;
import org.matsim.core.mobsim.qsim.QSim;
import org.matsim.core.mobsim.qsim.qnetsimengine.QLinkI;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.households.Household;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleUtils;

/** One iteration's ordered physical movements of one household car. */
final class HouseholdVehicleChain {
  /**
   * One drive. With {@code entersAgain}, the car was outside the area with its driver and starts
   * where the driver came in, see {@link CarLocation}.
   */
  record Use(
      Id<Person> person,
      int carLeg,
      double reservationStart,
      double planned,
      Id<Link> from,
      Id<Link> to,
      boolean endsAtHome,
      boolean entersAgain) {
    GenericEvent event(String type, double now, Id<Vehicle> vehicleId) {
      GenericEvent event = new GenericEvent(type, now);
      var attributes = event.getAttributes();
      attributes.put("person", person.toString());
      attributes.put("vehicle", vehicleId.toString());
      attributes.put("link", from.toString());
      attributes.put("carLeg", Integer.toString(carLeg));
      attributes.put("plannedDeparture", Double.toString(planned));
      return event;
    }
  }

  record Request(Use use, MobsimDriverAgent driver, double time) {
    GenericEvent ready(double now, Id<Vehicle> vehicleId) {
      GenericEvent event = use.event("householdVehicleReady", now, vehicleId);
      event.getAttributes().put("requestTime", Double.toString(time));
      event.getAttributes().put("resourceWait", Double.toString(now - time));
      return event;
    }
  }

  /**
   * The cars of one iteration: the ordered household cars, and the routing cars of the unresolved
   * households with the link of their first drive.
   */
  record Cars(
      Map<Id<Vehicle>, HouseholdVehicleChain> household, Map<Vehicle, Id<Link>> routing) {}

  final Vehicle vehicle;
  private final Id<Household> householdId;
  private final List<Use> uses = new ArrayList<>();
  private int next;
  private Request waiting;
  private Map<Use, Request> held = Map.of();

  private HouseholdVehicleChain(Vehicle vehicle, Id<Household> householdId) {
    this.vehicle = vehicle;
    this.householdId = householdId;
  }

  /**
   * Reads the households on all threads, because the cars of one household serve nobody else. The
   * cars are put together in the order of the file, whatever the number of threads.
   */
  static Cars prepare(Scenario scenario) {
    var households =
        scenario.getHouseholds().getHouseholds().values().stream()
            .filter(household -> !household.getVehicleIds().isEmpty() || unresolved(household))
            .toList();
    List<Cars> parts;
    try (var pool = new ForkJoinPool(scenario.getConfig().global().getNumberOfThreads())) {
      parts =
          pool.submit(
                  () ->
                      households.parallelStream()
                          .map(household -> prepare(scenario, household))
                          .toList())
              .join();
    }
    var cars = new HashMap<Id<Vehicle>, HouseholdVehicleChain>();
    var routing = new LinkedHashMap<Vehicle, Id<Link>>();
    for (Cars part : parts) {
      part.household()
          .forEach(
              (id, chain) -> {
                var other = cars.putIfAbsent(id, chain);
                if (other != null) {
                  throw other.failure("Also used by household " + chain.householdId);
                }
              });
      part.routing().forEach(routing::putIfAbsent);
    }
    return new Cars(cars, routing);
  }

  private static Cars prepare(Scenario scenario, Household household) {
    var cars = new LinkedHashMap<Id<Vehicle>, HouseholdVehicleChain>();
    var routing = new LinkedHashMap<Vehicle, Id<Link>>();
    for (Id<Person> member : household.getMemberIds()) {
      Person person = scenario.getPopulation().getPersons().get(member);
      if (person == null || person.getSelectedPlan() == null) {
        throw new IllegalStateException("Missing household driver or selected plan for " + member);
      }
      addPlan(cars, routing, scenario, household, person);
    }
    var links = scenario.getNetwork().getLinks();
    // Keep an absence together, even when its final same-link leg and the next
    // driver's pickup have the same planned departure.
    var order =
        Comparator.comparingDouble(Use::reservationStart)
            .thenComparing(Use::person)
            .thenComparingInt(Use::carLeg);
    for (HouseholdVehicleChain chain : cars.values()) {
      chain.uses.sort(order);
      Id<Link> location = chain.first().from();
      for (Use use : chain.uses) {
        if (use.from() == null
            || use.to() == null
            || (!use.entersAgain() && !use.from().equals(location))
            || !links.containsKey(use.from())
            || !links.containsKey(use.to())) {
          throw chain.failure("Discontinuous car route at " + use);
        }
        location = use.to();
      }
      VehicleUtils.setInitialLinkId(chain.vehicle, chain.first().from());
    }
    routing.forEach(VehicleUtils::setInitialLinkId);
    return new Cars(cars, routing);
  }

  private static boolean unresolved(Household household) {
    return Boolean.TRUE.equals(
        household.getAttributes().getAttribute(HouseholdCoordinator.UNRESOLVED));
  }

  /**
   * Orders the household cars of a plan. A routing car is driven by its person only and left to the
   * ordinary departure handler, but only an unresolved household may use one.
   */
  private static void addPlan(
      Map<Id<Vehicle>, HouseholdVehicleChain> cars,
      Map<Vehicle, Id<Link>> routing,
      Scenario scenario,
      Household household,
      Person person) {
    int carLeg = 0;
    double reservationStart = Double.NaN;
    boolean visitedHome = false;
    var location = new CarLocation();
    for (var trip : TripStructureUtils.getTrips(person.getSelectedPlan())) {
      visitedHome |= "home".equals(trip.getOriginActivity().getType());
      boolean endsAtHome = "home".equals(trip.getDestinationActivity().getType());
      boolean drove = false;
      for (Leg leg : trip.getLegsOnly()) {
        if (!TransportMode.car.equals(leg.getMode())) {
          continue;
        }
        if (unresolved(household) && leg.getRoute() instanceof NetworkRoute route) {
          Vehicle car = scenario.getVehicles().getVehicles().get(route.getVehicleId());
          if (HouseholdCoordinator.isRoutingCar(car)) {
            routing.putIfAbsent(car, route.getStartLinkId());
            carLeg++;
            continue;
          }
        }
        double planned = leg.getDepartureTime().orElse(Double.NaN);
        if (!(leg.getRoute() instanceof NetworkRoute route)
            || route.getVehicleId() == null
            || !household.getVehicleIds().contains(route.getVehicleId())
            || !Double.isFinite(planned)) {
          throw new IllegalStateException(
              "Expected a timed household car route for " + person.getId() + ", car leg " + carLeg);
        }
        if (Double.isNaN(reservationStart)) {
          reservationStart = visitedHome ? planned : 0;
        }
        drove = true;
        Id<Vehicle> id = route.getVehicleId();
        HouseholdVehicleChain chain = cars.get(id);
        if (chain == null) {
          Vehicle vehicle = scenario.getVehicles().getVehicles().get(id);
          if (vehicle == null) {
            throw new IllegalStateException(
                "Missing household car " + id + " for " + person.getId());
          }
          chain = new HouseholdVehicleChain(vehicle, household.getId());
          cars.put(id, chain);
        }
        chain.uses.add(
            new Use(
                person.getId(),
                carLeg++,
                reservationStart,
                planned,
                route.getStartLinkId(),
                route.getEndLinkId(),
                endsAtHome,
                location.entersAgain(trip)));
        location.park(trip, route.getEndLinkId());
      }
      if (drove && endsAtHome) {
        reservationStart = Double.NaN;
        location = new CarLocation();
      }
      location.pass(trip);
    }
  }

  Use first() {
    return uses.getFirst();
  }

  /** How often the car comes back into the area with its driver. */
  long entries() {
    return uses.stream().filter(Use::entersAgain).count();
  }

  /**
   * Asks for the car. QSim can request a departure and release a waiting driver on different worker
   * threads.
   *
   * @return the request if it is the driver's turn, otherwise null
   */
  synchronized Request request(MobsimDriverAgent driver, Id<Link> link, double now) {
    for (int i = next; i < uses.size(); i++) {
      Use use = uses.get(i);
      if (!use.person().equals(driver.getId())) {
        continue;
      }
      if (!use.from().equals(link) || !use.to().equals(driver.getDestinationLinkId())) {
        throw failure("Unexpected route for " + driver.getId() + " at " + link);
      }
      Request request = new Request(use, driver, now);
      if (i == next) {
        if (waiting != null) {
          throw failure("Duplicate request by " + driver.getId());
        }
        waiting = request;
        return request;
      }
      if (held.isEmpty()) {
        held = new HashMap<>();
      }
      if (held.putIfAbsent(use, request) != null) {
        throw failure("Duplicate request by " + driver.getId());
      }
      return null;
    }
    throw failure("Unscheduled request by " + driver.getId());
  }

  /** The driver gets the car. If the next one has already asked for it, that request joins the waiting ones. */
  synchronized void depart(Request request, Queue<Request> waitingForCar) {
    if (waiting != request) {
      throw failure("Unauthorized departure by " + request.driver().getId());
    }
    waiting = null;
    next++;
    if (!held.isEmpty() && next < uses.size()) {
      waiting = held.remove(uses.get(next));
      if (waiting != null) {
        waitingForCar.add(waiting);
      }
    }
  }

  /** Called after the last network step, before QSim clears queues and parked vehicles. */
  void finish(QSim qsim) {
    double now = qsim.getSimTimer().getTimeOfDay();
    if (next > 0) {
      checkLastMovement(qsim, now, uses.get(next - 1));
    }
    for (int i = next; i < uses.size(); i++) {
      Use use = uses.get(i);
      Request request = i == next ? waiting : held.get(use);
      GenericEvent event = use.event("householdVehicleUnresolved", now, vehicle.getId());
      event.getAttributes().put("chain", uses.toString());
      if (request == null) {
        event.getAttributes().put("reason", use.planned() > now ? "afterHorizon" : "notRequested");
      } else {
        event.getAttributes().put("reason", i == next ? "waitingForVehicle" : "waitingForOrder");
        event.getAttributes().put("requestTime", Double.toString(request.time()));
        // The normal network cleanup does not know drivers who wait for a household car.
        qsim.getEventsManager()
            .processEvent(
                new PersonStuckEvent(
                    now,
                    use.person(),
                    use.from(),
                    TransportMode.car,
                    "waitingForHouseholdVehicle"));
        qsim.getAgentCounter().incLost();
        qsim.getAgentCounter().decLiving();
      }
      qsim.getEventsManager().processEvent(event);
    }
  }

  private void checkLastMovement(QSim qsim, double now, Use last) {
    Id<Vehicle> id = vehicle.getId();
    QLinkI destination = (QLinkI) qsim.getNetsimNetwork().getNetsimLink(last.to());
    var registered = qsim.getVehicles().get(id);
    if (registered == null || destination.getParkedVehicle(id) != registered) {
      boolean open =
          next == uses.size()
              && registered != null
              && registered.getDriver() != null
              && registered.getDriver().getState() == MobsimAgent.State.LEG;
      GenericEvent event =
          last.event(open ? "householdVehicleOpen" : "householdVehicleUnresolved", now, id);
      event.getAttributes().put("reason", open ? "finalMovementInProgress" : "notParked");
      event.getAttributes().put("chain", uses.toString());
      qsim.getEventsManager().processEvent(event);
    } else if (next == uses.size() && !last.endsAtHome()) {
      GenericEvent event = last.event("householdVehicleOpen", now, id);
      event.getAttributes().put("reason", "parkedAway");
      event.getAttributes().put("link", last.to().toString());
      qsim.getEventsManager().processEvent(event);
    }
  }

  IllegalStateException failure(String reason) {
    return new IllegalStateException(
        reason
            + ", household "
            + householdId
            + ", vehicle "
            + vehicle.getId()
            + ", next index "
            + next
            + ", chain "
            + uses);
  }
}
