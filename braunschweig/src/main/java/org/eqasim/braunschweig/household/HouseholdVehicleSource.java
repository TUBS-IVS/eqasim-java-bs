package org.eqasim.braunschweig.household;

import com.google.inject.Inject;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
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
    cars = HouseholdVehicleChain.prepare(qsim.getScenario());
  }

  @Override
  public void insertAgentsIntoMobsim() {
    var registered = qsim.getVehicles();
    int supplemented = 0;
    for (HouseholdVehicleChain car : cars.values()) {
      Id<Vehicle> id = car.vehicle.getId();
      Id<Link> start = car.first().from();
      QLinkI link = link(start);
      if (!registered.containsKey(id)) {
        if (link.getParkedVehicle(id) != null) {
          throw car.failure("Unregistered vehicle already parked at " + start);
        }
        QVehicle vehicle = factory.createQVehicle(car.vehicle);
        vehicle.setCurrentLinkId(start);
        qsim.addParkedVehicle(vehicle, start);
        supplemented++;
      }
      var vehicle = registered.get(id);
      if (vehicle == null
          || vehicle.getVehicle() != car.vehicle
          || !start.equals(vehicle.getCurrentLinkId())
          || link.getParkedVehicle(id) != vehicle) {
        throw car.failure("Vehicle not physically parked at " + start);
      }
    }
    placed = true;
    LogManager.getLogger(HouseholdVehicleSource.class)
        .info(
            "Used household cars: {} already parked, {} supplemental",
            cars.size() - supplemented,
            supplemented);
  }

  QLinkI link(Id<Link> id) {
    if (!(qsim.getNetsimNetwork().getNetsimLink(id) instanceof QLinkI link)) {
      throw new IllegalStateException("Missing physical QSim link " + id);
    }
    return link;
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
