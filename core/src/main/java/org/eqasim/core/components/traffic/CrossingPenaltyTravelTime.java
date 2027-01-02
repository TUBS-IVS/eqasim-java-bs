package org.eqasim.core.components.traffic;

import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
import org.matsim.core.router.util.TravelTime;
import org.matsim.vehicles.Vehicle;

/**
 * Planned link travel time in seconds that is never below the time the simulation needs on the empty link: length by
 * the allowed speed plus the crossing penalty, as in {@link DefaultEqasimLinkSpeedCalculator}.
 *
 * MATSim answers with the length by the free speed alone for a link and time bin in which no vehicle was observed, and
 * for every link before the first iteration. An observed time already contains the penalty, so it is not added again.
 */
public class CrossingPenaltyTravelTime implements TravelTime {
	private final TravelTime delegate;
	private final CrossingPenalty crossingPenalty;

	public CrossingPenaltyTravelTime(TravelTime delegate, CrossingPenalty crossingPenalty) {
		this.delegate = delegate;
		this.crossingPenalty = crossingPenalty;
	}

	@Override
	public double getLinkTravelTime(Link link, double time, Person person, Vehicle vehicle) {
		double speed = link.getFreespeed(time);
		if (vehicle != null) {
			speed = Math.min(speed, vehicle.getType().getMaximumVelocity());
		}
		double emptyLinkTravelTime = link.getLength() / speed + crossingPenalty.calculateCrossingPenalty(link);
		return Math.max(delegate.getLinkTravelTime(link, time, person, vehicle), emptyLinkTravelTime);
	}
}
