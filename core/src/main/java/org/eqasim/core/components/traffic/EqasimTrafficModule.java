package org.eqasim.core.components.traffic;

import org.eqasim.core.components.config.EqasimConfigGroup;
import org.matsim.api.core.v01.network.Network;
import org.matsim.core.config.Config;
import org.matsim.core.config.groups.TravelTimeCalculatorConfigGroup;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.router.util.TravelTime;
import org.matsim.core.trafficmonitoring.FreeSpeedTravelTime;
import org.matsim.core.trafficmonitoring.TravelTimeCalculator;

import com.google.inject.Inject;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.Provider;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import com.google.inject.name.Names;

public class EqasimTrafficModule extends AbstractModule {
    @Override
    public void install() {
        bind(CrossingPenalty.class).to(AttributeCrossingPenalty.class);

        // MATSim's TravelTimeCalculatorModule binds the observed times. Modules that are registered later, such as the
        // volume-delay functions, replace these bindings.
        TravelTimeCalculatorConfigGroup config = getConfig().travelTimeCalculator();
        if (config.getSeparateModes() || config.isCalculateLinkTravelTimes()) {
            for (String mode : getConfig().routing().getNetworkModes()) {
                addTravelTimeBinding(mode).toProvider(new PlannedTravelTimeProvider(mode)).in(Singleton.class);
            }
        }
    }

    /** The times that MATSim observes for a mode, never below the empty link with its crossing penalty. */
    private static class PlannedTravelTimeProvider implements Provider<TravelTime> {
        private final String mode;

        @Inject
        private Injector injector;

        @Inject
        private Config config;

        @Inject
        private CrossingPenalty crossingPenalty;

        PlannedTravelTimeProvider(String mode) {
            this.mode = mode;
        }

        @Override
        public TravelTime get() {
            return new CrossingPenaltyTravelTime(getObserved(), crossingPenalty);
        }

        private TravelTime getObserved() {
            if (!config.travelTimeCalculator().getSeparateModes()) {
                return injector.getInstance(TravelTimeCalculator.class).getLinkTravelTimes();
            }
            if (config.travelTimeCalculator().getAnalyzedModes().contains(mode)) {
                return injector.getInstance(Key.get(TravelTimeCalculator.class, Names.named(mode))).getLinkTravelTimes();
            }
            // MATSim has no observer for a mode outside the analyzed modes
            return new FreeSpeedTravelTime();
        }
    }

    @Provides
    @Singleton
    AttributeCrossingPenalty providAttributeCrossingPenalty(Network network, DefaultCrossingPenalty delegate) {
        return AttributeCrossingPenalty.sbuild(network, delegate);
    }

    @Provides
    @Singleton
    DefaultCrossingPenalty provideDefaultCrossingPenalty(Network network, EqasimConfigGroup eqasimConfig) {
        return DefaultCrossingPenalty.build(network, eqasimConfig.getCrossingPenalty());
    }
}
