package org.eqasim.braunschweig.household;

import com.google.inject.Inject;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import org.apache.logging.log4j.LogManager;
import org.eqasim.braunschweig.household.HouseholdVehicleChain.Request;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.core.mobsim.framework.AgentSource;
import org.matsim.core.mobsim.framework.events.MobsimBeforeCleanupEvent;
import org.matsim.core.mobsim.framework.listeners.MobsimBeforeCleanupListener;
import org.matsim.core.mobsim.qsim.QSim;
import org.matsim.core.mobsim.qsim.components.QSimComponentsConfig;
import org.matsim.core.mobsim.qsim.qnetsimengine.QLinkI;
import org.matsim.core.mobsim.qsim.qnetsimengine.QVehicle;
import org.matsim.core.mobsim.qsim.qnetsimengine.QVehicleFactory;
import org.matsim.core.mobsim.qsim.qnetsimengine.vehicle_handler.VehicleHandler;
import org.matsim.vehicles.Vehicle;

/** Completes population placement and observes the actual handover on the QLink. */
final class HouseholdVehicleSource
    implements AgentSource, VehicleHandler, MobsimBeforeCleanupListener {
  final Map<Id<Vehicle>, HouseholdVehicleChain> cars;
  private final Map<Vehicle, Id<Link>> routingCars;
  final Queue<Request> eligible = new ConcurrentLinkedQueue<>();
  private final QSim qsim;
  private final QVehicleFactory factory;
  private boolean placed;

  @Inject
  HouseholdVehicleSource(QSim qsim, QVehicleFactory factory, QSimComponentsConfig components) {
    HouseholdVehicleQSimModule.checkOrder(components);
    this.qsim = qsim;
    this.factory = factory;
    // Components are built before any AgentSource runs. Population placement reads initialLinkId.
    var prepared = HouseholdVehicleChain.prepare(qsim.getScenario());
    cars = prepared.household();
    routingCars = prepared.routing();
  }

  @Override
  public void insertAgentsIntoMobsim() {
    int supplemented = 0;
    for (HouseholdVehicleChain car : cars.values()) {
      if (park(car.vehicle, car.first().from(), car::failure)) {
        supplemented++;
      }
    }
    // Population placement skips a car that is not the one in the person's vehicle map.
    for (var car : routingCars.entrySet()) {
      park(
          car.getKey(),
          car.getValue(),
          reason -> new IllegalStateException(reason + ", routing car " + car.getKey().getId()));
    }
    placed = true;
    LogManager.getLogger(HouseholdVehicleSource.class)
        .info(
            "Used household cars: {} already parked, {} supplemental",
            cars.size() - supplemented,
            supplemented);
    LogManager.getLogger(HouseholdVehicleSource.class)
        .info(
            "Household cars coming back into the area with their driver: {} drives of {} cars",
            cars.values().stream().mapToLong(HouseholdVehicleChain::entries).sum(),
            cars.values().stream().filter(car -> car.entries() > 0).count());
    if (!routingCars.isEmpty()) {
      LogManager.getLogger(HouseholdVehicleSource.class)
          .info("Routing cars of unresolved households: {}", routingCars.size());
    }
  }

  /** Returns whether the population had not placed the car yet. */
  private boolean park(
      Vehicle car, Id<Link> start, Function<String, IllegalStateException> failure) {
    var registered = qsim.getVehicles();
    Id<Vehicle> id = car.getId();
    QLinkI link = link(start);
    boolean missing = !registered.containsKey(id);
    if (missing) {
      if (link.getParkedVehicle(id) != null) {
        throw failure.apply("Unregistered vehicle already parked at " + start);
      }
      QVehicle vehicle = factory.createQVehicle(car);
      vehicle.setCurrentLinkId(start);
      qsim.addParkedVehicle(vehicle, start);
    }
    var vehicle = registered.get(id);
    if (vehicle == null
        || vehicle.getVehicle() != car
        || !start.equals(vehicle.getCurrentLinkId())
        || link.getParkedVehicle(id) != vehicle) {
      throw failure.apply("Vehicle not physically parked at " + start);
    }
    return missing;
  }

  QLinkI link(Id<Link> id) {
    if (!(qsim.getNetsimNetwork().getNetsimLink(id) instanceof QLinkI link)) {
      throw new IllegalStateException("Missing physical QSim link " + id);
    }
    return link;
  }

  /** Takes a car that has left the area with its driver from the link on which it did so. */
  QVehicle takeFromExit(Id<Vehicle> id) {
    var vehicle = qsim.getVehicles().get(id);
    QVehicle parked = link(vehicle.getCurrentLinkId()).removeParkedVehicle(id);
    if (parked != vehicle) {
      throw cars.get(id).failure("Not parked on " + vehicle.getCurrentLinkId() + " while outside");
    }
    return parked;
  }

  @Override
  public void handleVehicleDeparture(QVehicle vehicle, Link link) {
    HouseholdVehicleChain car = cars.get(vehicle.getId());
    if (car != null) {
      Request request = car.depart(vehicle.getDriver(), link.getId(), eligible);
      // QLink has handed the car to the driver. Traffic entry may still be delayed by capacity.
      qsim.getEventsManager()
          .processEvent(request.ready(qsim.getSimTimer().getTimeOfDay(), vehicle.getId()));
    }
  }

  @Override
  public VehicleArrival handleVehicleArrival(QVehicle vehicle, Link link) {
    HouseholdVehicleChain car = cars.get(vehicle.getId());
    if (car != null) {
      car.checkArrival(vehicle.getDriver(), link.getId());
    }
    // The parking handler decides when parking finishes.
    return null;
  }

  @Override
  public void handleInitialVehicleArrival(QVehicle vehicle, Link link) {}

  @Override
  public void notifyMobsimBeforeCleanup(MobsimBeforeCleanupEvent event) {
    if (placed) {
      for (HouseholdVehicleChain car : cars.values()) {
        car.finish(qsim, eligible);
      }
    }
  }
}
