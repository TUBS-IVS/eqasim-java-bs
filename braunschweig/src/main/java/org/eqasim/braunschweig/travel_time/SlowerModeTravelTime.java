package org.eqasim.braunschweig.travel_time;

import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
import org.matsim.core.router.util.TravelTime;
import org.matsim.vehicles.Vehicle;

/**
 * Link travel time of a mode that is never faster than the car, such as the truck: the largest of its own measured time,
 * the time of the car and the time at the maximum speed of the vehicle.
 *
 * The last one keeps a truck of 80 km/h from expecting 130 km/h on a motorway link that no truck used yet. It is left
 * out when the router passes no vehicle.
 */
class SlowerModeTravelTime implements TravelTime {
	private final TravelTime own;
	private final TravelTime car;

	SlowerModeTravelTime(TravelTime own, TravelTime car) {
		this.own = own;
		this.car = car;
	}

	@Override
	public double getLinkTravelTime(Link link, double time, Person person, Vehicle vehicle) {
		double travelTime = Math.max(own.getLinkTravelTime(link, time, person, vehicle),
				car.getLinkTravelTime(link, time, person, vehicle));
		if (vehicle != null) {
			travelTime = Math.max(travelTime, link.getLength() / vehicle.getType().getMaximumVelocity());
		}
		return travelTime;
	}
}
