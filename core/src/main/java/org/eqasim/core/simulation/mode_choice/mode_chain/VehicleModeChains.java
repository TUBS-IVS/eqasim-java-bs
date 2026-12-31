package org.eqasim.core.simulation.mode_choice.mode_chain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.matsim.api.core.v01.population.Person;
import org.matsim.contribs.discrete_mode_choice.components.constraints.VehicleTourConstraint;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.constraints.CompositeTourConstraint;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.DefaultModeChainGenerator;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.ModeChainGenerator;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.ModeChainGeneratorFactory;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourConstraint;
import org.matsim.contribs.discrete_mode_choice.model.tour_based.TourConstraintFactory;

/**
 * Takes the vehicle rule of a tour from the tour constraint of a model to its mode chains.
 *
 * <p>The contrib's TourBasedModel first creates the constraint for the whole plan of a person and then a generator for each
 * of its tours. The rule needs the base of the vehicles, which follows from the whole plan, while a generator only gets its
 * tour. This class is therefore both factories of one model and keeps the latest constraint in between. A tour without the
 * vehicle rule gets the chains of the configured generator. The constraint still checks every chain.
 *
 * <p>Not thread-safe, like the model that owns it.
 */
final class VehicleModeChains implements TourConstraintFactory, ModeChainGeneratorFactory {
	private final TourConstraintFactory constraints;
	private final ModeChainGeneratorFactory generators;
	private Person person;
	private TourConstraint constraint;

	VehicleModeChains(TourConstraintFactory constraints, ModeChainGeneratorFactory generators) {
		this.constraints = constraints;
		this.generators = generators;
	}

	@Override
	public TourConstraint createConstraint(Person person, List<DiscreteModeChoiceTrip> planTrips,
			Collection<String> availableModes) {
		this.person = person;
		constraint = constraints.createConstraint(person, planTrips, availableModes);
		return constraint;
	}

	@Override
	public ModeChainGenerator createModeChainGenerator(Collection<String> availableModes, Person person,
			List<DiscreteModeChoiceTrip> tour) {
		if (person != this.person) {
			throw new IllegalStateException("The mode chains of person " + person.getId()
					+ " were asked for without creating the tour constraint of this person first");
		}
		// Another generator than the contrib's default may build other chains, so it stays in charge.
		Optional<VehicleTourConstraint> rule = generators instanceof DefaultModeChainGenerator.Factory
				? vehicleRule(constraint, tour) : Optional.empty();
		return rule.isPresent() ? new VehicleModeChainGenerator(availableModes, tour, rule.get())
				: generators.createModeChainGenerator(availableModes, person, tour);
	}

	/** A composite rejects what any of its constraints rejects, so one vehicle rule among them is enough. */
	private static Optional<VehicleTourConstraint> vehicleRule(TourConstraint constraint, List<DiscreteModeChoiceTrip> tour) {
		return switch (constraint) {
		case CompositeTourConstraint all -> all.getConstraints().stream()
				.flatMap(one -> vehicleRule(one, tour).stream()).findFirst();
		case VehicleTourConstraint rule -> Optional.of(rule);
		case VehicleRuleByTour byTour -> byTour.vehicleRule(tour);
		default -> Optional.empty();
		};
	}
}
