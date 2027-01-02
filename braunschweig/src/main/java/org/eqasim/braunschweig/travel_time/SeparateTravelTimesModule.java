package org.eqasim.braunschweig.travel_time;

import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.core.config.Config;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.router.util.TravelTime;
import org.matsim.core.trafficmonitoring.FreeSpeedTravelTime;
import org.matsim.core.trafficmonitoring.TravelTimeCalculator;

import com.google.inject.Inject;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import com.google.inject.name.Names;

/**
 * Link travel times of the modes other than the car when each mode is measured apart (eqasim-bs#829).
 *
 * With travelTimeCalculator.separateModes MATSim gives each network mode its own observer, which answers with free flow
 * for a link and time bin in which no vehicle of the mode was seen. Two groups need more than that:
 * <ul>
 * <li>Network modes without vehicles on the road, such as car_passenger, are never seen. They get the times of the
 * car, otherwise a passenger would seem faster than the driver.</li>
 * <li>Other modes on the road, such as truck, are seen on few links. They get the time of {@link SlowerModeTravelTime},
 * otherwise a jam of cars without a truck in it would look free and attract trucks.</li>
 * </ul>
 * Without separateModes all modes share one observer and this module changes nothing.
 */
public class SeparateTravelTimesModule extends AbstractModule {
	private static final Logger logger = LogManager.getLogger(SeparateTravelTimesModule.class);

	/** Network modes that the QSim does not move on links, without the car itself. Empty without separate travel times. */
	static Set<String> roadlessModes(Config config) {
		Set<String> modes = networkModes(config);
		modes.removeAll(config.qsim().getMainModes());
		return modes;
	}

	/** Network modes that the QSim moves on links, without the car itself. Empty without separate travel times. */
	static Set<String> otherRoadModes(Config config) {
		Set<String> modes = networkModes(config);
		modes.retainAll(config.qsim().getMainModes());
		return modes;
	}

	private static Set<String> networkModes(Config config) {
		Set<String> modes = new TreeSet<>();
		if (config.travelTimeCalculator().getSeparateModes()) {
			modes.addAll(config.routing().getNetworkModes());
			modes.remove(TransportMode.car);
		}
		return modes;
	}

	@Override
	public void install() {
		Set<String> roadless = roadlessModes(getConfig());
		for (String mode : roadless) {
			addTravelTimeBinding(mode).to(Key.get(TravelTime.class, Names.named(TransportMode.car)));
		}
		Set<String> others = otherRoadModes(getConfig());
		for (String mode : others) {
			boolean observed = !getConfig().travelTimeCalculator().isFilterModes()
					|| getConfig().travelTimeCalculator().getAnalyzedModes().contains(mode);
			addTravelTimeBinding(mode).toProvider(new SlowerModeTravelTimeProvider(mode, observed)).in(Singleton.class);
		}
		if (!roadless.isEmpty() || !others.isEmpty()) {
			logger.info("Separate travel times per mode: {} use the link travel times of the car, {} the larger of their own "
					+ "and the car's", roadless, others);
		}
	}

	private static class SlowerModeTravelTimeProvider implements Provider<TravelTime> {
		private final String mode;
		private final boolean observed;

		@Inject
		private Injector injector;

		SlowerModeTravelTimeProvider(String mode, boolean observed) {
			this.mode = mode;
			this.observed = observed;
		}

		@Override
		public TravelTime get() {
			// MATSim observes only the analysed modes. Another mode still has to see the delay of the car.
			TravelTime own = observed
					? injector.getInstance(Key.get(TravelTimeCalculator.class, Names.named(mode))).getLinkTravelTimes()
					: new FreeSpeedTravelTime();
			return new SlowerModeTravelTime(own, injector.getInstance(Key.get(TravelTime.class, Names.named(TransportMode.car))));
		}
	}
}
