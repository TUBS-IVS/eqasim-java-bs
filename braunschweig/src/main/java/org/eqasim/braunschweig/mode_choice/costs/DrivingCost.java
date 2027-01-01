package org.eqasim.braunschweig.mode_choice.costs;

import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigCostParameters;
import org.matsim.api.core.v01.population.Person;
import org.matsim.core.config.Config;

import com.google.inject.Inject;

/**
 * The cost per kilometre of a car trip, in EUR, read by both car cost models. Without the module
 * {@value DrivingCostConfigGroup#GROUP_NAME} it is the general rate {@code carCost_EUR_km} for every person. With it, it
 * is the person attribute {@value #ATTRIBUTE}, written by the eqasim-bs plans writer from the own or the household's car;
 * 0 is legal (a company car whose energy the employer pays).
 *
 * <p>There is no default: a missing or impossible value fails. In a run, {@link DrivingCostPopulationCheck} refuses it at
 * the controller start already. The standalone mode choice has no controller start, so there {@link #perKm} alone
 * refuses it, at the first car trip it prices for the person. With the module a {@code carCost_EUR_km} other than the
 * default fails, too: it would be logged as set and never used.
 *
 * <p>Thread-safe: immutable, and the person is only read.
 */
public final class DrivingCost {
	/** Person attribute (java.lang.Double): cost per kilometre of the person's car, EUR per km. */
	public static final String ATTRIBUTE = "drivingCostPerKm";

	/** ASSUMPTION: upper bound of a plausible cost per kilometre, EUR per km; a larger value shows a unit or writer defect. */
	static final double MAXIMUM_EUR_KM = 1.0;

	private final boolean perCar;
	private final BraunschweigCostParameters costParameters;

	@Inject
	public DrivingCost(Config config, BraunschweigCostParameters costParameters) {
		this.perCar = DrivingCostConfigGroup.active(config) != null;
		this.costParameters = costParameters;
		double default_EUR_km = BraunschweigCostParameters.buildDefault().carCost_EUR_km;
		if (perCar && costParameters.carCost_EUR_km != default_EUR_km) {
			throw new IllegalStateException("carCost_EUR_km is set to " + costParameters.carCost_EUR_km + ", but with "
					+ DrivingCostConfigGroup.GROUP_NAME + " every car trip costs the value of its person and the general rate"
					+ " is not used; leave it at " + default_EUR_km + " and change the prices in the pipeline"
					+ " (driving_cost_energy_factor), or disable the module");
		}
	}

	/** Cost per kilometre of a car trip of the person, EUR per km. */
	public double perKm(Person person) {
		return perCar ? ofPerson(person) : costParameters.carCost_EUR_km;
	}

	/** The attribute {@value #ATTRIBUTE} of the person; fails for a missing or impossible value. */
	public static double ofPerson(Person person) {
		return require(person.getAttributes().getAttribute(ATTRIBUTE), "person " + person.getId() + ": " + ATTRIBUTE);
	}

	/**
	 * A cost per kilometre as an attribute holds it; fails unless it is a Double in [0, {@value #MAXIMUM_EUR_KM}].
	 *
	 * @param what owner and name of the attribute, for the message
	 */
	public static double require(Object value, String what) {
		if (value instanceof Double cost && cost >= 0.0 && cost <= MAXIMUM_EUR_KM) { // NaN fails both comparisons
			return cost;
		}
		String found = value == null ? "is missing" : value + " (" + value.getClass().getSimpleName() + ") is impossible";
		throw new IllegalStateException(what + " " + found + "; " + DrivingCostConfigGroup.GROUP_NAME
				+ " needs a java.lang.Double in [0, " + MAXIMUM_EUR_KM + "] EUR per km: write the scenario with"
				+ " driving_cost_per_car_enabled, or disable the module");
	}
}
