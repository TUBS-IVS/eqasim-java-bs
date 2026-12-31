package org.eqasim.braunschweig.household;

import com.google.inject.Inject;
import org.eqasim.braunschweig.household.HouseholdVehicleChain.Request;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.network.Link;
import org.matsim.core.config.groups.QSimConfigGroup;
import org.matsim.core.config.groups.QSimConfigGroup.VehicleBehavior;
import org.matsim.core.mobsim.framework.MobsimAgent;
import org.matsim.core.mobsim.framework.MobsimDriverAgent;
import org.matsim.core.mobsim.qsim.InternalInterface;
import org.matsim.core.mobsim.qsim.interfaces.MobsimEngine;
import org.matsim.core.mobsim.qsim.qnetsimengine.NetworkModeDepartureHandler;
import org.matsim.core.mobsim.qsim.qnetsimengine.NetworkModeDepartureHandlerDefaultImpl;
import org.matsim.core.mobsim.qsim.qnetsimengine.QLinkI;
import org.matsim.core.mobsim.qsim.qnetsimengine.QVehicle;

/**
 * Only the next driver may join MATSim's per-vehicle waiting queue. A car that was outside the area
 * with its driver starts where the driver came in.
 */
final class HouseholdVehicleDepartures implements NetworkModeDepartureHandler, MobsimEngine {
  private final HouseholdVehicleSource source;
  private final NetworkModeDepartureHandlerDefaultImpl stock;
  private final VehicleBehavior behavior;

  @Inject
  HouseholdVehicleDepartures(
      HouseholdVehicleSource source,
      NetworkModeDepartureHandlerDefaultImpl stock,
      QSimConfigGroup config) {
    this.source = source;
    this.stock = stock;
    this.behavior = config.getVehicleBehavior();
  }

  @Override
  public boolean handleDeparture(double now, MobsimAgent agent, Id<Link> link) {
    if (TransportMode.car.equals(agent.getMode()) && agent instanceof MobsimDriverAgent driver) {
      HouseholdVehicleChain car = source.cars.get(driver.getPlannedVehicleId());
      if (car != null) {
        Request request = car.request(driver, link, now);
        if (request != null) {
          dispatch(now, request);
        }
        return true;
      }
    }
    return stock.handleDeparture(now, agent, link);
  }

  @Override
  public void doSimStep(double now) {
    // QNetsimEngineModule registers the departure handler immediately after the network engine.
    // Its workers have joined, so we can safely touch another QLink even for a same-step return.
    Request request;
    while ((request = source.eligible.poll()) != null) {
      dispatch(now, request);
    }
  }

  @Override
  public void setInternalInterface(InternalInterface internalInterface) {}

  private void dispatch(double now, Request request) {
    MobsimDriverAgent driver = request.driver();
    Id<Link> linkId = request.use().from();
    if (request.use().entersAgain()) {
      // The driver comes from a teleported leg, so no network worker is running that could use either link.
      QVehicle car = source.takeFromExit(driver.getPlannedVehicleId());
      car.setDriver(driver);
      driver.setVehicle(car);
      source.link(linkId).letVehicleDepart(car);
      return;
    }
    if (behavior != VehicleBehavior.wait) {
      // Apply exactly the QSim wait branch to household cars without changing other modes.
      QLinkI link = source.link(linkId);
      if (link.getParkedVehicle(driver.getPlannedVehicleId()) == null) {
        link.registerDriverAgentWaitingForCar(driver);
        return;
      }
    }
    stock.handleDeparture(now, driver, linkId);
  }
}
