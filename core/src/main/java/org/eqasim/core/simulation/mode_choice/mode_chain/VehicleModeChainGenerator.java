package org.eqasim.core.simulation.mode_choice.mode_chain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.matsim.api.core.v01.BasicLocation;
import org.matsim.api.core.v01.Id;
import org.matsim.contribs.discrete_mode_choice.components.constraints.VehicleTourConstraint;
import org.matsim.contribs.discrete_mode_choice.components.utils.LocationUtils;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.ModeChainGenerator;

/**
 * The mode chains of the DMC contrib's DefaultModeChainGenerator, in the same order, without the chains that a
 * {@link VehicleTourConstraint} rejects.
 *
 * <p>DefaultModeChainGenerator builds every combination of the available modes and leaves it to the constraints to reject
 * the unlawful ones. Their number grows with the power of the trips: a tour of ten trips has 9,765,625 combinations of five
 * modes. Most of them use a car or a bicycle where it cannot be. In the 1 % population of eqasim-bs, the 17 tours of nine
 * and ten trips have 75 % of the 66 million combinations of all 13,493 tours, and 2 % of the combinations respect the rule.
 *
 * <p>This generator chooses the modes from the last trip to the first and gives up a combination as soon as a vehicle
 * cannot be where a later trip needs it. The first trip changes fastest, as in DefaultModeChainGenerator, so a selector
 * sees the same candidates in the same order. The rule, for each vehicle mode by itself:
 * <ul>
 * <li>its first trip starts at the base of the vehicle or is the first trip of the tour;</li>
 * <li>its last trip ends at the base or is the last trip of the tour;</li>
 * <li>every other trip starts where the vehicle was left.</li>
 * </ul>
 */
public final class VehicleModeChainGenerator implements ModeChainGenerator {
	private static final int NONE = -1;

	private final List<String> modes;
	/** The number of the vehicle that each mode uses, or NONE. */
	private final int[] vehicles;
	private final int numberOfVehicles;

	/** The places of the tour as numbers. All are zero if no vehicle can be chosen: then nobody asks for them. */
	private final int[] origins;
	private final int[] destinations;
	/** For each place the first trip that ends there, or the number of trips. */
	private final int[] firstArrivals;
	/** The base of the vehicles, or NONE if the tour does not touch it. */
	private final int base;

	private final Search search;

	public VehicleModeChainGenerator(Collection<String> availableModes, List<DiscreteModeChoiceTrip> tour,
			VehicleTourConstraint rule) {
		modes = new ArrayList<>(availableModes);
		vehicles = new int[modes.size()];
		List<String> vehicleModes = new ArrayList<>();
		for (int mode = 0; mode < vehicles.length; mode++) {
			String name = modes.get(mode);
			if (rule.getRestrictedModes().contains(name) && !vehicleModes.contains(name)) {
				vehicleModes.add(name);
			}
			vehicles[mode] = vehicleModes.indexOf(name);
		}
		numberOfVehicles = vehicleModes.size();

		origins = new int[tour.size()];
		destinations = new int[tour.size()];
		firstArrivals = new int[2 * tour.size()];
		Arrays.fill(firstArrivals, tour.size());
		Map<Id<? extends BasicLocation>, Integer> places = new HashMap<>();
		if (numberOfVehicles > 0) {
			for (int trip = 0; trip < tour.size(); trip++) {
				origins[trip] = number(places, LocationUtils.getLocationId(tour.get(trip).getOriginActivity()));
				destinations[trip] = number(places, LocationUtils.getLocationId(tour.get(trip).getDestinationActivity()));
				firstArrivals[destinations[trip]] = Math.min(firstArrivals[destinations[trip]], trip);
			}
		}
		base = places.getOrDefault(rule.getVehicleLocationId(), NONE);
		search = new Search();
	}

	private static int number(Map<Id<? extends BasicLocation>, Integer> places, Id<? extends BasicLocation> place) {
		Integer number = places.putIfAbsent(place, places.size());
		return number == null ? places.size() - 1 : number;
	}

	/** Counts the chains by building all of them, whatever the generator has returned so far. */
	@Override
	public long getNumberOfAlternatives() {
		long count = 0;
		for (Search all = new Search(); all.found; all.advance(0)) {
			count++;
		}
		return count;
	}

	@Override
	public boolean hasNext() {
		return search.found;
	}

	@Override
	public List<String> next() {
		if (!search.found) {
			throw new NoSuchElementException();
		}
		List<String> chain = new ArrayList<>(search.chosen.length);
		for (int mode : search.chosen) {
			chain.add(modes.get(mode));
		}
		search.advance(0);
		return chain;
	}

	/** A position in the sequence of the lawful chains. */
	private final class Search {
		/** The number of the mode of each trip, NONE before its first one. */
		private final int[] chosen = new int[origins.length];
		/** Where a vehicle has to be before a trip, so that this trip and the later ones can use it as chosen, or NONE. */
		private final int[][] needed = new int[origins.length + 1][numberOfVehicles];
		private boolean found;

		Search() {
			Arrays.fill(chosen, NONE);
			Arrays.fill(needed[origins.length], NONE);
			advance(origins.length - 1);
		}

		/** Goes on to the next lawful chain by giving another mode to the trip, or to later ones if it has had them all. */
		void advance(int trip) {
			found = false;
			while (trip < chosen.length) {
				chosen[trip]++;
				if (chosen[trip] == modes.size()) {
					chosen[trip] = NONE;
					trip++;
				} else if (isPossible(trip)) {
					if (trip == 0) {
						found = true;
						return;
					}
					trip--;
				}
			}
		}

		/** Whether the mode of the trip suits those of the later trips and an earlier one can bring the vehicles here. */
		private boolean isPossible(int trip) {
			int driven = vehicles[chosen[trip]];
			for (int vehicle = 0; vehicle < numberOfVehicles; vehicle++) {
				int place = needed[trip + 1][vehicle];
				if (vehicle == driven) {
					boolean endsWell = place == NONE ? destinations[trip] == base || trip == chosen.length - 1
							: destinations[trip] == place;
					if (!endsWell) {
						return false;
					}
					place = origins[trip];
				}
				needed[trip][vehicle] = place;

				boolean startsTour = vehicle == driven && trip == 0;
				if (place != NONE && place != base && !startsTour && firstArrivals[place] >= trip) {
					return false;
				}
			}
			return true;
		}
	}
}
