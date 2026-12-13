package org.eqasim.braunschweig.household;

import com.google.inject.Singleton;
import com.google.inject.multibindings.OptionalBinder;
import org.eqasim.core.standalone_mode_choice.StandaloneModeChoicePerformer;
import org.matsim.core.controler.AbstractModule;

public final class HouseholdVehicleModule extends AbstractModule {
    @Override
    public void install() {
        bind(HouseholdCoordinator.class).in(Singleton.class);
        addControllerListenerBinding().to(HouseholdCoordinator.class);
        OptionalBinder.newOptionalBinder(binder(), StandaloneModeChoicePerformer.AfterChoice.class)
                .setBinding().to(HouseholdCoordinator.class);
    }
}
