package org.eqasim.braunschweig.household;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.PlanElement;
import org.matsim.core.router.RoutingRequest;
import org.matsim.core.router.TripRouter;
import org.matsim.facilities.Facility;

/**
 * Remembers the routes of the mode choice while the cars of one household are allocated.
 *
 * <p>Each alternative day of a person is a complete mode choice with new copies of the person and the trips, so the trip
 * estimate cache starts empty each time and the same trips are routed again. A route depends on the places, the departure
 * time, the attributes of the trip, the person and the travel times. The first three are compared, the others do not change
 * while one household is worked on.
 *
 * <p>Only routes are remembered. The utility also depends on the tariff of the assigned car and is computed for every day.
 */
final class HouseholdRoutes {
	private record Request(Id<Person> person, String mode, Facility origin, Facility destination, double departureTime_s,
			Map<String, Object> attributes) {
	}

	private static final ScopedValue<Map<Request, List<? extends PlanElement>>> KNOWN = ScopedValue.newInstance();

	private HouseholdRoutes() {
	}

	/** Does the work on one household. Its routes are forgotten at the end: the next iteration has other travel times. */
	static <T> T rememberDuring(Supplier<T> work) {
		return ScopedValue.where(KNOWN, new HashMap<>()).call(work::get);
	}

	/** Gives the routes of the router, repeated ones from memory. Outside {@link #rememberDuring} it asks the router each time. */
	static TripRouter around(TripRouter router) {
		var builder = new TripRouter.Builder(router.getConfig());
		for (String mode : router.getRegisteredModes()) {
			builder.setRoutingModule(mode, request -> route(router, mode, request));
		}
		return builder.build();
	}

	private static List<? extends PlanElement> route(TripRouter router, String mode, RoutingRequest request) {
		if (!KNOWN.isBound()) {
			return calculate(router, mode, request);
		}
		var known = KNOWN.get();
		var key = new Request(request.getPerson().getId(), mode, request.getFromFacility(), request.getToFacility(),
				request.getDepartureTime(), new HashMap<>(request.getAttributes().getAsMap()));
		var route = known.get(key);
		if (route == null) {
			route = calculate(router, mode, request);
			known.put(key, route);
		}
		return route;
	}

	private static List<? extends PlanElement> calculate(TripRouter router, String mode, RoutingRequest request) {
		return router.calcRoute(mode, request.getFromFacility(), request.getToFacility(), request.getDepartureTime(),
				request.getPerson(), request.getAttributes());
	}
}
