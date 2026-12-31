package org.eqasim.braunschweig.household;

import com.google.inject.Singleton;
import com.google.inject.name.Names;
import org.eqasim.core.simulation.vdf.engine.VDFEngineConfigGroup;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.core.config.Config;
import org.matsim.core.config.groups.QSimConfigGroup.VehiclesSource;
import org.matsim.core.mobsim.qsim.AbstractQSimModule;
import org.matsim.core.mobsim.qsim.PopulationModule;
import org.matsim.core.mobsim.qsim.components.QSimComponentsConfig;
import org.matsim.core.mobsim.qsim.qnetsimengine.NetworkModeDepartureHandler;
import org.matsim.core.mobsim.qsim.qnetsimengine.NetworkModeDepartureHandlerDefaultImpl;
import org.matsim.core.mobsim.qsim.qnetsimengine.QNetsimEngineModule;

/**
 * Register this overriding QSim module and {@link #configure} together for physical sharing. The
 * selected plans must have final network routes, vehicle IDs and planned car departure times before
 * QSim is built. Each QSim rebuilds the order from these times, breaking ties by person ID and then
 * plan order. Personal vehicle mappings and the global vehicle behavior stay unchanged.
 *
 * <p>A car that leaves the simulated area with its driver stays parked on the link where it left.
 * When the driver has come back in, it starts on the link where the driver did so, see {@link
 * CarLocation}.
 *
 * <p>The routing cars of an unresolved household, see {@link HouseholdCoordinator}, are parked where
 * their first drive starts and depart like any other car under the global vehicle behavior. With
 * {@code teleport}, the default, a day whose next drive starts elsewhere still runs. With {@code
 * wait} its driver stays waiting at the pickup.
 *
 * <p>The time of {@code householdVehicleReady} is the actual handover to the driver. Its {@code
 * plannedDeparture}, {@code requestTime} and {@code resourceWait} are in seconds, and {@code
 * carLeg} is the zero-based car leg index within the person's plan. Use MATSim's {@code
 * VehicleEntersTraffic} event for network entry. At the horizon, {@code householdVehicleOpen}
 * describes a final movement still in progress or ending away from home. Outstanding requests and
 * missing movements appear as {@code householdVehicleUnresolved} with a reason and the chain.
 */
public final class HouseholdVehicleQSimModule extends AbstractQSimModule {
  private static final String COMPONENT = "BraunschweigHouseholdVehicles";

  public static void configure(QSimComponentsConfig components, Config config) {
    var vdf = config.getModules().get(VDFEngineConfigGroup.GROUP_NAME);
    if (!"qsim".equals(config.controller().getMobsim())
        || !config.qsim().getMainModes().contains(TransportMode.car)
        || (vdf instanceof VDFEngineConfigGroup engine
            && engine.getModes().contains(TransportMode.car))
        || config.qsim().getVehiclesSource() != VehiclesSource.fromVehiclesData
        || !components.hasNamedComponent(QNetsimEngineModule.COMPONENT_NAME)
        || !components.hasNamedComponent(PopulationModule.COMPONENT_NAME)) {
      throw new IllegalStateException(
          "Household cars require physical car QSim, population placement and fromVehiclesData");
    }
    components.addNamedComponent(COMPONENT);
  }

  static void checkOrder(QSimComponentsConfig components) {
    var active = components.getActiveComponents();
    int population = active.indexOf(Names.named(PopulationModule.COMPONENT_NAME));
    if (population < 0 || active.indexOf(Names.named(COMPONENT)) <= population) {
      throw new IllegalStateException(
          "Household vehicle placement must run after population insertion");
    }
  }

  @Override
  protected void configureQSim() {
    bind(HouseholdVehicleSource.class).in(Singleton.class);
    addQSimComponentBinding(COMPONENT).to(HouseholdVehicleSource.class);
    addVehicleHandlerBinding().to(HouseholdVehicleSource.class);
    bind(NetworkModeDepartureHandlerDefaultImpl.class);
    bind(NetworkModeDepartureHandler.class).to(HouseholdVehicleDepartures.class);
  }
}
