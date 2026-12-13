package org.eqasim.braunschweig.household;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.eqasim.braunschweig.mode_choice.BraunschweigModeChoiceModule;
import org.eqasim.core.simulation.mode_choice.EqasimModeChoiceModule;
import org.eqasim.core.simulation.mode_choice.filters.FilteredTripCounter;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.Population;
import org.matsim.api.core.v01.population.PopulationFactory;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceModel;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceModel.FallbackBehaviour;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceModel.NoFeasibleChoiceException;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.trip_based.candidates.TripCandidate;
import org.matsim.contribs.discrete_mode_choice.modules.ConstraintModule;
import org.matsim.contribs.discrete_mode_choice.modules.EstimatorModule;
import org.matsim.contribs.discrete_mode_choice.modules.ModelModule.ModelType;
import org.matsim.contribs.discrete_mode_choice.modules.SelectorModule;
import org.matsim.contribs.discrete_mode_choice.modules.config.DiscreteModeChoiceConfigGroup;
import org.matsim.contribs.discrete_mode_choice.replanning.DiscreteModeChoiceAlgorithm;
import org.matsim.contribs.discrete_mode_choice.replanning.TripListConverter;
import org.matsim.core.config.Config;

import com.google.inject.Inject;

/**
 * Evaluates one complete day using the regional DMC. Obtain one instance per worker before starting
 * parallel choice: its model owns a router and a person-scoped estimate cache.
 *
 * <p>For both supported estimators, each tour's utility is exactly the sum of its trip utilities.
 * The VRB estimator includes the marginal fare adjustment in the returned trip candidate. MATSim's
 * DiscreteModeChoiceAlgorithm writes the sum over just the selected trips to the plan's "utility"
 * attribute, including the re-estimated filtered tours that bypass the selector. KeepFilteredTripsModel
 * replaces their routed elements but preserves their utilities. No second choice or scoring pass is needed.
 */
public final class HouseholdDayChoice {
	public record Result(Plan plan, double utility) {
	}

	/** Only an infeasible alternative, never a routing, configuration or data error. */
	public static final class NoFeasibleDayException extends IllegalStateException {
		private NoFeasibleDayException(String message, Throwable cause) {
			super(message, cause);
		}
	}

	private record Request(Set<Integer> deniedCarTrips, Map<Integer, Boolean> evExemptions) {
	}

	private static final ScopedValue<Request> REQUEST = ScopedValue.newInstance();

	/** True only inside this worker's speculative DMC call, including an unrestricted comparison. */
	public static boolean isEvaluating() {
		return REQUEST.isBound();
	}

	/** Null keeps the ordinary person tariff when no vehicle class was specified for this trip. */
	public static Boolean evExemption(int tripIndex) {
		return isEvaluating() ? REQUEST.get().evExemptions().get(tripIndex) : null;
	}

	static Set<Integer> deniedCarTrips() {
		return isEvaluating() ? REQUEST.get().deniedCarTrips() : Set.of();
	}

	private final PopulationFactory populationFactory;
	private final DiscreteModeChoiceAlgorithm algorithm;
	private final DiscreteModeChoiceModel model;

	@Inject
	public HouseholdDayChoice(Config config, DiscreteModeChoiceModel model, Population population,
			TripListConverter converter) {
		requireComparableChoice(DiscreteModeChoiceConfigGroup.getOrCreate(config));
		this.model = model;
		populationFactory = population.getFactory();
		// MaximumSelector consumes no random draws. Eqasim applies its own keyed epsilons inside the estimator.
		algorithm = new DiscreteModeChoiceAlgorithm(new Random(config.global().getRandomSeed()), this::choose,
				populationFactory, converter);
	}

	private static void requireComparableChoice(DiscreteModeChoiceConfigGroup dmc) {
		if (dmc.getModelType() != ModelType.Tour || !SelectorModule.MAXIMUM.equals(dmc.getSelector())
				|| dmc.getFallbackBehaviour() != FallbackBehaviour.EXCEPTION
				|| !EqasimModeChoiceModule.UTILITY_ESTIMATOR_NAME.equals(dmc.getTripEstimator())
				|| !(EstimatorModule.CUMULATIVE.equals(dmc.getTourEstimator())
						|| BraunschweigModeChoiceModule.DAY_TICKET_CAP_TOUR_ESTIMATOR_NAME.equals(dmc.getTourEstimator()))) {
			throw new IllegalStateException("Household day comparison requires tour-based eqasim DMC with the maximum "
					+ "selector, exception fallback and cumulative or day-ticket-cap tour utilities");
		}
		String name = BraunschweigModeChoiceModule.HOUSEHOLD_CAR_TRIP_CONSTRAINT_NAME;
		if (Collections.frequency(dmc.getTripConstraints(), name) != 1
				|| Collections.frequency(dmc.getTourConstraints(), ConstraintModule.FROM_TRIP_BASED) != 1) {
			throw new IllegalStateException("Household day comparison requires " + name + " in tripConstraints and "
					+ ConstraintModule.FROM_TRIP_BASED + " in tourConstraints exactly once");
		}
	}

	/**
	 * Uses zero-based trip indices in the original full day, including protected trips. Supply a Boolean
	 * for each differently priced driver trip, including false for a non-exempt vehicle. Unspecified trips
	 * keep the ordinary person tariff. The returned plan belongs to the original person, is unscored and is not selected.
	 *
	 * @throws NoFeasibleDayException if no choice satisfies the restrictions
	 */
	public Result evaluate(Person person, Plan input, Set<Integer> deniedCarTrips, Map<Integer, Boolean> evExemptions) {
		if (input.getPerson() != null && !person.getId().equals(input.getPerson().getId())) {
			throw new IllegalArgumentException("Plan does not belong to person " + person.getId());
		}
		// A fresh person reference clears PersonScopedCachedTripEstimator even across alternatives of one
		// person. The same MATSim ID preserves epsilons. Parking checks the selected last activity by identity.
		Plan candidate = HouseholdPlanCopy.forChoice(populationFactory, person, input);
		candidate.setScore(null); // The previous execution score belongs to the input.
		candidate.getAttributes().removeAttribute("utility");
		Request request = new Request(Set.copyOf(deniedCarTrips), Map.copyOf(evExemptions));
		ScopedValue.where(REQUEST, request).run(() ->
				FilteredTripCounter.withoutCounting(() -> algorithm.run(candidate)));
		if (!(candidate.getAttributes().getAttribute("utility") instanceof Double utility) || !Double.isFinite(utility)) {
			throw new IllegalStateException("DMC returned no finite day utility for person " + person.getId());
		}
		// The router may reuse a route. A later assignment of vehicle IDs must affect only this result.
		return new Result(HouseholdPlanCopy.copyPlan(candidate, person), utility);
	}

	private List<TripCandidate> choose(Person person, List<DiscreteModeChoiceTrip> trips, Random random) {
		Request request = REQUEST.get();
		validateIndices(person, trips.size(), request.deniedCarTrips());
		validateIndices(person, trips.size(), request.evExemptions().keySet());

		List<TripCandidate> selected;
		try {
			selected = model.chooseModes(person, trips, random);
		} catch (NoFeasibleChoiceException failure) {
			throw new NoFeasibleDayException("No feasible DMC day for person " + person.getId()
					+ " with car denied on trips " + request.deniedCarTrips(), failure);
		}
		// Filtered tours bypass the constraint. Check the actual elements after eqasim's kept-trip policy.
		for (int index : request.deniedCarTrips()) {
			if (HouseholdCarTripConstraint.usesCar(selected.get(index))) {
				throw new NoFeasibleDayException("Person " + person.getId() + " retains a car on denied trip " + index, null);
			}
		}
		return selected;
	}

	private static void validateIndices(Person person, int tripCount, Set<Integer> indices) {
		for (int index : indices) {
			if (index < 0 || index >= tripCount) {
				throw new IllegalArgumentException("Person " + person.getId() + " has " + tripCount
						+ " trips, invalid trip index " + index);
			}
		}
	}
}
