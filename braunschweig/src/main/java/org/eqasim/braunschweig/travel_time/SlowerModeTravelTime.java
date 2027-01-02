package org.eqasim.braunschweig.travel_time;

import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
import org.matsim.core.router.util.TravelTime;
import org.matsim.vehicles.Vehicle;

/**
 * Link travel time of a mode that is never faster than the car, such as the truck: the larger of its own time and the
 * time of the car. MATSim's own time already respects the maximum speed of the vehicle.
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
		return Math.max(own.getLinkTravelTime(link, time, person, vehicle),
				car.getLinkTravelTime(link, time, person, vehicle));
	}
}
