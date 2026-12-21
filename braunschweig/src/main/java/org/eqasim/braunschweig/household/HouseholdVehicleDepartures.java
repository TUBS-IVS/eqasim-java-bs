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

/** Only the next driver may join MATSim's per-vehicle waiting queue. */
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
        if (car.request(driver, link, now)) {
          dispatch(now, driver, link);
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
      dispatch(now, request.driver(), request.use().from());
    }
  }

  @Override
  public void setInternalInterface(InternalInterface internalInterface) {}

  private void dispatch(double now, MobsimDriverAgent driver, Id<Link> linkId) {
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
