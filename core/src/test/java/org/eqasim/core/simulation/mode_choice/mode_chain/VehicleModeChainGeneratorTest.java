package org.eqasim.core.simulation.mode_choice.mode_chain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;

import org.junit.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.contribs.discrete_mode_choice.components.constraints.VehicleTourConstraint;
import org.matsim.contribs.discrete_mode_choice.model.DiscreteModeChoiceTrip;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.DefaultModeChainGenerator;
import org.matsim.contribs.discrete_mode_choice.model.mode_chain.ModeChainGenerator;
import org.matsim.core.population.PopulationUtils;
import org.matsim.facilities.ActivityFacility;
import org.matsim.utils.objectattributes.attributable.AttributesImpl;

/** The generator must give exactly the chains, in the order, that the DMC contrib's generator and vehicle rule give together. */
public class VehicleModeChainGeneratorTest {
	private static final List<String> VEHICLES = List.of("bicycle", "car");
	private static final List<List<String>> MODE_SETS = List.of(List.of("bicycle", "pt", "car", "car_passenger", "walk"),
			List.of("car", "walk"), List.of("walk", "bicycle"), List.of("car", "bicycle"), List.of("car"),
			List.of("pt", "walk"));

	/** Every tour of up to four trips through three places, with the base of the vehicles at each of them or elsewhere. */
	@Test
	public void givesTheLawfulChainsOfEveryShortTourInTheSameOrder() {
		int tours = 0;
		for (int trips = 1; trips <= 4; trips++) {
			for (int code = 0; code < Math.pow(3, trips + 1); code++) {
				int[] places = new int[trips + 1];
				for (int index = 0, rest = code; index <= trips; index++, rest /= 3) {
					places[index] = rest % 3;
				}
				for (int base = 0; base <= 3; base++) {
					for (List<String> modes : MODE_SETS) {
						assertSameChains(modes, tour(places), base);
						tours++;
					}
				}
			}
		}
		assertEquals((9 + 27 + 81 + 243) * 4 * MODE_SETS.size(), tours);
	}

	@Test
	public void givesTheLawfulChainsOfLongerToursWithReturnsToTheSamePlaces() {
		Random random = new Random(846);
		for (int repetition = 0; repetition < 60; repetition++) {
			int[] places = random.ints(6 + random.nextInt(2), 0, 4).toArray();
			assertSameChains(MODE_SETS.getFirst(), tour(places), random.nextInt(5));
		}
	}

	/** 5^11 = 48,828,125 combinations; without a second visit a vehicle is used on all trips or on none. */
	@Test
	public void buildsTheLawfulChainsOfAVeryLongTourOnly() {
		int[] places = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 0 };
		var generator = generator(MODE_SETS.getFirst(), tour(places), 0);
		assertEquals((long) Math.pow(3, 11) + 2, generator.getNumberOfAlternatives());
		long chains = 0;
		while (generator.hasNext()) {
			assertEquals(11, generator.next().size());
			chains++;
		}
		assertEquals((long) Math.pow(3, 11) + 2, chains);
		assertEquals("counting does not depend on the position", chains, generator.getNumberOfAlternatives());
	}

	@Test
	public void givesEveryChainAsAListOfItsOwnAndEndsWithAnError() {
		var generator = generator(List.of("walk", "pt"), tour(0, 1), 0);
		List<String> first = generator.next();
		first.set(0, "changed");
		assertEquals(List.of("pt"), generator.next());
		assertFalse(generator.hasNext());
		assertThrows(NoSuchElementException.class, generator::next);
	}

	/** Places are only asked for if a vehicle can be chosen, as in the vehicle rule. */
	@Test
	public void needsNoPlacesWithoutAVehicle() {
		Activity nowhere = PopulationUtils.createActivityFromCoord("home", null);
		var trips = List.of(new DiscreteModeChoiceTrip(nowhere, nowhere, "walk", List.of(), 0, 0, 0, new AttributesImpl()));
		var generator = generator(List.of("walk"), trips, 0);
		assertTrue(generator.hasNext());
		assertEquals(List.of("walk"), generator.next());
	}

	private static void assertSameChains(List<String> modes, List<DiscreteModeChoiceTrip> tour, int base) {
		var rule = new VehicleTourConstraint(VEHICLES, place(base));
		List<List<String>> expected = chains(new DefaultModeChainGenerator(modes, tour.size()));
		expected.removeIf(chain -> !rule.validateBeforeEstimation(tour, chain, List.of()));
		var generator = generator(modes, tour, base);
		long announced = generator.getNumberOfAlternatives();
		List<List<String>> actual = chains(generator);
		assertEquals("base " + base + " " + modes + " " + tour.stream()
				.map(trip -> trip.getOriginActivity().getFacilityId() + ">" + trip.getDestinationActivity().getFacilityId())
				.toList(), expected, actual);
		assertEquals(expected.size(), announced);
	}

	private static ModeChainGenerator generator(List<String> modes, List<DiscreteModeChoiceTrip> tour, int base) {
		return new VehicleModeChainGenerator(modes, tour, new VehicleTourConstraint(VEHICLES, place(base)));
	}

	private static List<List<String>> chains(ModeChainGenerator generator) {
		List<List<String>> chains = new ArrayList<>();
		generator.forEachRemaining(chains::add);
		return chains;
	}

	private static List<DiscreteModeChoiceTrip> tour(int... places) {
		List<DiscreteModeChoiceTrip> trips = new ArrayList<>();
		Activity origin = activity(places[0]);
		for (int index = 1; index < places.length; index++) {
			Activity destination = activity(places[index]);
			trips.add(new DiscreteModeChoiceTrip(origin, destination, "walk", List.of(), 0, 0, index - 1,
					new AttributesImpl()));
			origin = destination;
		}
		return trips;
	}

	private static Activity activity(int place) {
		Activity activity = PopulationUtils.createActivityFromCoord("other", null);
		activity.setFacilityId(place(place));
		return activity;
	}

	private static Id<ActivityFacility> place(int number) {
		return Id.create("place " + number, ActivityFacility.class);
	}
}
