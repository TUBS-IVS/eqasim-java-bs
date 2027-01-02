package org.eqasim.braunschweig.travel_time;

import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.core.config.Config;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.router.util.TravelTime;

import com.google.inject.Key;
import com.google.inject.name.Names;

/**
 * Gives the network modes without vehicles of their own on the road the link travel times of the car (eqasim-bs#829).
 *
 * With travelTimeCalculator.separateModes the travel times of cars and trucks are measured apart. MATSim then also
 * gives each other network mode, such as car_passenger, its own observer. No vehicle of that mode ever enters a
 * link, so its travel times would stay at free flow and a passenger would seem faster than the driver. Without
 * separateModes all modes share one observer and this module changes nothing.
 */
public class RoadlessModeTravelTimeModule extends AbstractModule {
	private static final Logger logger = LogManager.getLogger(RoadlessModeTravelTimeModule.class);

	/** Network modes that the QSim does not move on links, without the car itself. Empty without separate travel times. */
	static Set<String> roadlessModes(Config config) {
		Set<String> modes = new TreeSet<>();
		if (config.travelTimeCalculator().getSeparateModes()) {
			modes.addAll(config.routing().getNetworkModes());
			modes.removeAll(config.qsim().getMainModes());
			modes.remove(TransportMode.car);
		}
		return modes;
	}

	@Override
	public void install() {
		Set<String> modes = roadlessModes(getConfig());
		for (String mode : modes) {
			addTravelTimeBinding(mode).to(Key.get(TravelTime.class, Names.named(TransportMode.car)));
		}
		if (!modes.isEmpty()) {
			logger.info("Separate travel times per mode: {} use the link travel times of the car", modes);
		}
	}
}
