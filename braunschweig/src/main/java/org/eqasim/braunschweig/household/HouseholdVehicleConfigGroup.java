package org.eqasim.braunschweig.household;

import java.util.Map;

import org.matsim.core.config.Config;
import org.matsim.core.config.ReflectiveConfigGroup;

/** Optional module. Only scenarios with the matching native stock schema may declare it. */
public final class HouseholdVehicleConfigGroup extends ReflectiveConfigGroup {
    public static final String NAME = "braunschweigHouseholdVehicles";
    boolean evPricing;
    private double preference;
    private double maxUnresolvedShare;

    @StringGetter("maxUnresolvedShare")
    public double getMaxUnresolvedShare() {
        return maxUnresolvedShare;
    }

    @StringSetter("maxUnresolvedShare")
    public void setMaxUnresolvedShare(double value) {
        if (!(value >= 0 && value <= 1)) { // also refuses NaN
            throw new IllegalArgumentException("The maximum share of unresolved households must be in [0, 1]: " + value);
        }
        maxUnresolvedShare = value;
    }

    @StringGetter("preference")
    public double getPreference() {
        return preference;
    }

    @StringSetter("preference")
    public void setPreference(double value) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException("Invalid household driver preference: " + value);
        }
        preference = value;
    }

    public HouseholdVehicleConfigGroup() {
        super(NAME);
    }

    @Override
    public Map<String, String> getComments() {
        var comments = super.getComments();
        comments.put("maxUnresolvedShare", "Largest share, 0 to 1, of the resident households with a driver that may stay "
                + "without a lawful use of their cars. Their members keep their days and drive routing cars of their own. "
                + "The run stops above this share, with the default 0 at the first such household.");
        return comments;
    }

    static HouseholdVehicleConfigGroup get(Config config) {
        return (HouseholdVehicleConfigGroup) config.getModules().get(NAME);
    }

    @StringGetter("evPricing")
    public boolean isEvPricing() {
        return evPricing;
    }

    @StringSetter("evPricing")
    public void setEvPricing(boolean value) {
        evPricing = value;
    }
}
