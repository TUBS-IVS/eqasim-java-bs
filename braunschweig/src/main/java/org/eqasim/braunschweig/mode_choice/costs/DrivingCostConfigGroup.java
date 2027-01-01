package org.eqasim.braunschweig.mode_choice.costs;

import java.util.Map;

import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ReflectiveConfigGroup;

/**
 * Optional module {@value #GROUP_NAME} (eqasim-bs issue #930): with it both car cost models price a car trip with the
 * cost per kilometre of the person's own car ({@link DrivingCost}) instead of one rate for every car. Absent or
 * {@code enabled=false} keeps configuration, bindings and costs as they are without it.
 *
 * <p>{@code carConstantShift_u} (utils, 0 by default) is added to the car constant {@code car.alpha_u} after the mode
 * parameter file and the command line, so that a calibration can move the constant without restating it.
 */
public final class DrivingCostConfigGroup extends ReflectiveConfigGroup {
	public static final String GROUP_NAME = "braunschweigDrivingCosts";

	private boolean enabled = false;
	private double carConstantShift_u = 0.0;

	public DrivingCostConfigGroup() {
		super(GROUP_NAME);
	}

	@StringGetter("enabled")
	public String getEnabled() {
		return Boolean.toString(enabled);
	}

	/** Only the literals true and false: any other text would silently switch the module off. */
	@StringSetter("enabled")
	public void setEnabled(String value) {
		if (!"true".equals(value) && !"false".equals(value)) {
			throw new IllegalArgumentException(GROUP_NAME + ".enabled must be literal true or false, got " + value);
		}
		enabled = Boolean.parseBoolean(value);
	}

	public boolean isEnabled() {
		return enabled;
	}

	@StringGetter("carConstantShift_u")
	public double getCarConstantShift_u() {
		return carConstantShift_u;
	}

	@StringSetter("carConstantShift_u")
	public void setCarConstantShift_u(double value) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(GROUP_NAME + ".carConstantShift_u must be a finite number, got " + value);
		}
		carConstantShift_u = value;
	}

	@Override
	public Map<String, String> getComments() {
		Map<String, String> comments = super.getComments();
		comments.put("enabled", "true prices a car trip with the person attribute " + DrivingCost.ATTRIBUTE
				+ " (EUR per km) instead of one rate for every car (eqasim-bs issue #930)");
		comments.put("carConstantShift_u",
				"utils added to the car constant car.alpha_u after the mode parameter file and the command line");
		return comments;
	}

	/** The typed, enabled module, or null for an absent module or enabled=false. */
	public static DrivingCostConfigGroup active(Config config) {
		ConfigGroup group = config.getModules().get(GROUP_NAME);
		return group instanceof DrivingCostConfigGroup typed && typed.isEnabled() ? typed : null;
	}
}
