package org.eqasim.core.simulation.mode_choice.mode_chain;

import java.util.List;
import java.util.Optional;

import org.matsim.contribs.discrete_mode_choice.components.constraints.VehicleTourConstraint;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourConstraint;

/** A tour constraint that leaves some tours to the DMC contrib's vehicle rule and decides the others in another way. */
public interface VehicleRuleByTour extends TourConstraint {
	/**
	 * The vehicle rule that decides the tour, or empty if another rule does. This constraint must reject every mode chain of
	 * the tour that the returned rule rejects, because {@link VehicleModeChainGenerator} does not build those chains.
	 */
	Optional<VehicleTourConstraint> vehicleRule(List<DiscreteModeChoiceTrip> tour);
}
