package org.eqasim.braunschweig.household;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.constraints.AbstractTripConstraint;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.TripConstraint;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.TripConstraintFactory;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.candidates.RoutedTripCandidate;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.candidates.TripCandidate;

/** Driver restrictions for one household alternative. Ordinary DMC choices are unrestricted. */
public final class HouseholdCarTripConstraint extends AbstractTripConstraint {
	private final Set<Integer> deniedCarTrips;

	private HouseholdCarTripConstraint(Set<Integer> deniedCarTrips) {
		this.deniedCarTrips = deniedCarTrips;
	}

	@Override
	public boolean validateBeforeEstimation(DiscreteModeChoiceTrip trip, String mode, List<String> previousModes) {
		return !TransportMode.car.equals(mode) || !deniedCarTrips.contains(trip.getIndex());
	}

	@Override
	public boolean validateAfterEstimation(DiscreteModeChoiceTrip trip, TripCandidate candidate,
			List<TripCandidate> previousTrips) {
		return !deniedCarTrips.contains(trip.getIndex()) || !usesCar(candidate);
	}

	static boolean usesCar(TripCandidate candidate) {
		return TransportMode.car.equals(candidate.getMode())
				|| candidate instanceof RoutedTripCandidate routed && routed.getRoutedPlanElements().stream()
						.anyMatch(element -> element instanceof Leg leg && TransportMode.car.equals(leg.getMode()));
	}

	public static final class Factory implements TripConstraintFactory {
		@Override
		public TripConstraint createConstraint(Person person, List<DiscreteModeChoiceTrip> trips,
				Collection<String> availableModes) {
			return new HouseholdCarTripConstraint(HouseholdDayChoice.deniedCarTrips());
		}
	}
}
