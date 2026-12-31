package org.eqasim.braunschweig.household;

import com.google.inject.Inject;
import org.eqasim.braunschweig.household.HouseholdVehicleChain.Request;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.network.Link;
import org.matsim.core.mobsim.framework.MobsimAgent;
import org.matsim.core.mobsim.framework.MobsimDriverAgent;
import org.matsim.core.mobsim.qsim.InternalInterface;
import org.matsim.core.mobsim.qsim.QSim;
import org.matsim.core.mobsim.qsim.interfaces.MobsimEngine;
import org.matsim.core.mobsim.qsim.qnetsimengine.NetworkModeDepartureHandler;
import org.matsim.core.mobsim.qsim.qnetsimengine.NetworkModeDepartureHandlerDefaultImpl;
import org.matsim.core.mobsim.qsim.qnetsimengine.QLinkI;
import org.matsim.core.mobsim.qsim.qnetsimengine.QVehicle;

/**
 * Hands the household cars over in the planned order. A driver who is not next, or whose car is not
 * parked at the pickup yet, waits here and not in MATSim's queue on the link: that queue serves
 * drivers in the order they come, and links with lanes report to no vehicle handler who took a car.
 */
final class HouseholdVehicleDepartures implements NetworkModeDepartureHandler, MobsimEngine {
  private final HouseholdVehicleSource source;
  private final NetworkModeDepartureHandlerDefaultImpl stock;
  private final QSim qsim;

  @Inject
  HouseholdVehicleDepartures(
      HouseholdVehicleSource source, NetworkModeDepartureHandlerDefaultImpl stock, QSim qsim) {
    this.source = source;
    this.stock = stock;
    this.qsim = qsim;
  }

  @Override
  public boolean handleDeparture(double now, MobsimAgent agent, Id<Link> link) {
    if (TransportMode.car.equals(agent.getMode()) && agent instanceof MobsimDriverAgent driver) {
      HouseholdVehicleChain chain = source.cars.get(driver.getPlannedVehicleId());
      if (chain != null) {
        Request request = chain.request(driver, link, now);
        if (request != null && !handOver(now, request)) {
          source.waitingForCar.add(request);
        }
        return true;
      }
    }
    return stock.handleDeparture(now, agent, link);
  }

  @Override
  public void doSimStep(double now) {
    // QNetsimEngineModule registers the departure handler immediately after the network engine. Its
    // workers have joined, so we can safely touch every QLink, and a car parked in this step is there.
    source.waitingForCar.removeIf(request -> handOver(now, request));
  }

  @Override
  public void setInternalInterface(InternalInterface internalInterface) {}

  /** Returns false if the car is not parked at the pickup. */
  private boolean handOver(double now, Request request) {
    MobsimDriverAgent driver = request.driver();
    HouseholdVehicleChain chain = source.cars.get(driver.getPlannedVehicleId());
    QLinkI pickup = source.link(request.use().from());
    // A driver who comes back into the area has just ended a teleported leg. No network worker is
    // running then that could use the link on which the car left.
    QVehicle car =
        request.use().entersAgain()
            ? source.takeFromExit(chain)
            : pickup.removeParkedVehicle(chain.vehicle.getId());
    if (car == null) {
      return false;
    }
    chain.depart(request, source.waitingForCar);
    car.setDriver(driver);
    driver.setVehicle(car);
    pickup.letVehicleDepart(car);
    // The driver has the car. Traffic entry may still be delayed by capacity.
    qsim.getEventsManager().processEvent(request.ready(now, car.getId()));
    return true;
  }
}
