package org.eqasim.braunschweig.household;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.PopulationFactory;
import org.matsim.core.population.PopulationUtils;
import org.matsim.utils.objectattributes.attributable.Attributable;
import org.matsim.vehicles.PersonVehicleTypes;
import org.matsim.vehicles.PersonVehicles;

/** MATSim copies routes and attribute containers, but shares the values inside those containers. */
final class HouseholdPlanCopy {
	private HouseholdPlanCopy() {
	}

	static Plan forChoice(PopulationFactory factory, Person person, Plan input) {
		Person copy = factory.createPerson(person.getId());
		copyAttributes(person, copy);
		Plan candidate = copyPlan(input, copy);
		copy.addPlan(candidate);
		return candidate;
	}

	static Plan copyPlan(Plan input, Person owner) {
		Plan candidate = PopulationUtils.createPlan(owner);
		PopulationUtils.copyFromTo(input, candidate);
		copyAttributes(input, candidate);
		for (int i = 0; i < input.getPlanElements().size(); i++) {
			copyAttributes(input.getPlanElements().get(i), candidate.getPlanElements().get(i));
		}
		return candidate;
	}

	private static void copyAttributes(Attributable source, Attributable target) {
		source.getAttributes().getAsMap().forEach((key, value) ->
				target.getAttributes().putAttribute(key, copyValue(value)));
	}

	private static Object copyValue(Object value) {
		if (value != null && value.getClass().isArray()) {
			int length = Array.getLength(value);
			Object copy = Array.newInstance(value.getClass().componentType(), length);
			System.arraycopy(value, 0, copy, 0, length);
			return copy;
		}
		return switch (value) {
			case PersonVehicles vehicles -> new PersonVehicles(new LinkedHashMap<>(vehicles.getModeVehicles()));
			case PersonVehicleTypes types -> {
				var copy = new PersonVehicleTypes();
				copy.putModeVehicleTypes(types.getModeVehicleTypes());
				yield copy;
			}
			case List<?> list -> {
				var copy = new ArrayList<>(list.size());
				list.forEach(item -> copy.add(copyValue(item)));
				yield copy;
			}
			case Set<?> set -> {
				var copy = new LinkedHashSet<>();
				set.forEach(item -> copy.add(copyValue(item)));
				yield copy;
			}
			case Map<?, ?> map -> {
				var copy = new LinkedHashMap<>();
				map.forEach((key, item) -> copy.put(key, copyValue(item)));
				yield copy;
			}
			case null, default -> value;
		};
	}
}
