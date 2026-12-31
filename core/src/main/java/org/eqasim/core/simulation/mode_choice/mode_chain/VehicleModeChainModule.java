package org.eqasim.core.simulation.mode_choice.mode_chain;

import org.matsim.contribs.discrete_mode_choice.components.tour_finder.TourFinder;
import org.matsim.contribs.discrete_mode_choice.model.mode_availability.ModeAvailability;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.ModeChainGeneratorFactory;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourBasedModel;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourConstraintFactory;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourEstimator;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourFilter;
import org.matsim.contribs.discrete_mode_choice.model.utilities.UtilitySelectorFactory;
import org.matsim.contribs.discrete_mode_choice.modules.config.DiscreteModeChoiceConfigGroup;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.utils.timing.TimeInterpretation;

import com.google.inject.Provides;

/**
 * Replaces the TourBasedModel binding of the DMC contrib's ModelModule by the same model without the mode chains that its
 * vehicle rule rejects (see {@link VehicleModeChainGenerator}). The choices are the same.
 *
 * <p>It must be added as an overriding module after the DiscreteModeChoiceModule, as EqasimConfigurator does. Like the
 * contrib's provider it is unscoped: every model has factories of its own.
 */
public final class VehicleModeChainModule extends AbstractModule {
	@Override
	public void install() {
		// Only the provider below
	}

	@Provides
	TourBasedModel provideTourBasedModel(ModeAvailability modeAvailability, TourFilter tourFilter,
			TourEstimator tourEstimator, TourConstraintFactory tourConstraintFactory, TourFinder tourFinder,
			UtilitySelectorFactory selectorFactory, ModeChainGeneratorFactory modeChainGeneratorFactory,
			DiscreteModeChoiceConfigGroup dmcConfig, TimeInterpretation timeInterpretation) {
		VehicleModeChains chains = new VehicleModeChains(tourConstraintFactory, modeChainGeneratorFactory);
		return new TourBasedModel(tourEstimator, modeAvailability, chains, tourFinder, tourFilter, selectorFactory, chains,
				dmcConfig.getFallbackBehaviour(), timeInterpretation);
	}
}
