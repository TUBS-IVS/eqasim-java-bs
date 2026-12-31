package org.eqasim.braunschweig.household;

import java.util.Map;

import com.google.inject.Provider;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import com.google.inject.multibindings.OptionalBinder;
import org.eqasim.core.components.config.EqasimConfigGroup;
import org.eqasim.core.simulation.mode_choice.EqasimModeChoiceModule;
import org.eqasim.core.simulation.mode_choice.epsilon.EpsilonProvider;
import org.eqasim.core.simulation.mode_choice.utilities.EqasimUtilityEstimator;
import org.eqasim.core.simulation.mode_choice.utilities.UtilityEstimator;
import org.eqasim.core.simulation.policies.utility.UtilityPenalty;
import org.eqasim.core.standalone_mode_choice.StandaloneModeChoicePerformer;
import org.matsim.contribs.discrete_mode_choice.modules.config.DiscreteModeChoiceConfigGroup;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.router.TripRouter;
import org.matsim.core.utils.timing.TimeInterpretation;
import org.matsim.facilities.ActivityFacilities;

public final class HouseholdVehicleModule extends AbstractModule {
    @Override
    public void install() {
        bind(HouseholdCoordinator.class).in(Singleton.class);
        addControllerListenerBinding().to(HouseholdCoordinator.class);
        OptionalBinder.newOptionalBinder(binder(), StandaloneModeChoicePerformer.AfterChoice.class)
                .setBinding().to(HouseholdCoordinator.class);
    }

    /** The estimator of every eqasim run, but the alternative days of one household share their routes. */
    @Provides
    EqasimUtilityEstimator provideUtilityEstimator(TripRouter tripRouter, ActivityFacilities facilities,
            Map<String, Provider<UtilityEstimator>> estimators, EqasimConfigGroup config,
            TimeInterpretation timeInterpretation, DiscreteModeChoiceConfigGroup dmcConfig,
            EpsilonProvider epsilonProvider, UtilityPenalty utilityPenalty) {
        return new EqasimModeChoiceModule().provideModularUtilityEstimator(HouseholdRoutes.around(tripRouter), facilities,
                estimators, config, timeInterpretation, dmcConfig, epsilonProvider, utilityPenalty);
    }
}
