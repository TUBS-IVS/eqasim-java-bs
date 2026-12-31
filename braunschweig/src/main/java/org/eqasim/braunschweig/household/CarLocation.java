package org.eqasim.braunschweig.household;

import org.eqasim.core.misc.Constants;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.core.router.TripStructureUtils.Trip;

/**
 * Where a car stands between two drives of the same person.
 *
 * <p>Inside the simulated area the next drive starts on the link where the last one ended. The scenario cut replaces
 * everything beyond the border by trips of mode {@value Constants#OUTSIDE_MODE}. A driver who leaves the area from the
 * place where the car stands takes it along. What happens to it outside is not simulated: it comes back where the driver
 * last entered the area, and that is often another link than the one it left on.
 *
 * <p>Not followed: a way outside that starts or ends directly at home. The scenario cut writes one when the home lies in
 * the area but the whole route of the car runs outside. If it leaves home that way, the next drive has no car and the day
 * is infeasible. If it comes home that way, the car counts as away until the end of the day. None of the 758,737 car tours
 * of residents in the last full population of eqasim-bs has such a way.
 */
final class CarLocation {
    /** The end of the last drive or, while the car is outside, the place where its driver last entered the area. */
    private Activity place;
    private Id<Link> link;
    private boolean outside;

    /** A drive of this trip ended on this link. */
    void park(Trip trip, Id<Link> end) {
        place = trip.getDestinationActivity();
        link = end;
        outside = false;
    }

    /** The person has made this trip without the car or, beyond the border, perhaps with it. */
    void pass(Trip trip) {
        if (trip.getLegsOnly().stream().anyMatch(leg -> Constants.OUTSIDE_MODE.equals(leg.getMode()))
                && (outside || (place != null && samePlace(place, trip.getOriginActivity())))) {
            place = trip.getDestinationActivity();
            outside = true;
        }
    }

    /** Whether the car can start on this link of this trip after its last drive. */
    boolean canStart(Trip trip, Id<Link> start) {
        return outside ? entersAgain(trip) : start.equals(link);
    }

    /** Whether a drive of this trip brings the car back into the area. */
    boolean entersAgain(Trip trip) {
        return outside && samePlace(place, trip.getOriginActivity());
    }

    static boolean samePlace(Activity one, Activity other) {
        if (one == other) {
            return true;
        }
        if (one.getFacilityId() != null && other.getFacilityId() != null) {
            return one.getFacilityId().equals(other.getFacilityId());
        }
        return one.getLinkId() != null && one.getLinkId().equals(other.getLinkId());
    }
}
