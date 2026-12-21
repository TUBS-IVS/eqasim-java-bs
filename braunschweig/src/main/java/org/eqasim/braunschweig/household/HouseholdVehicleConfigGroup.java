package org.eqasim.braunschweig.household;

import org.matsim.core.config.Config;
import org.matsim.core.config.ReflectiveConfigGroup;

/** Optional module. Only scenarios with the matching native stock schema may declare it. */
public final class HouseholdVehicleConfigGroup extends ReflectiveConfigGroup {
    public static final String NAME = "braunschweigHouseholdVehicles";
    boolean evPricing;
    private double preference;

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
