package org.eqasim.braunschweig.mode_choice.costs;

import java.util.Locale;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Population;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.controler.listener.StartupListener;
import org.matsim.core.population.PopulationUtils;

import com.google.inject.Inject;
import com.google.inject.Singleton;

/**
 * Startup check of the driving cost of every person (eqasim-bs issue #930), bound by BraunschweigModeChoiceModule only
 * when the module {@value DrivingCostConfigGroup#GROUP_NAME} is enabled, with or without zone parking. The run stops
 * before iteration 0 at the first person whose attribute {@value DrivingCost#ATTRIBUTE} is missing or impossible
 * ({@link DrivingCost#ofPerson}), naming the person and the value.
 *
 * <p>Persons of the subpopulation {@value #FREIGHT_SUBPOPULATION} are skipped: RunInjectFreight adds these truck agents
 * after the plans are written, so they carry no attribute, and BraunschweigModeAvailability gives them no car. One log
 * line counts the persons checked and skipped and gives the mean cost of the checked ones.
 */
@Singleton
public final class DrivingCostPopulationCheck implements StartupListener {
	private static final Logger LOG = LogManager.getLogger(DrivingCostPopulationCheck.class);
	private static final String FREIGHT_SUBPOPULATION = "freight";

	private final Population population;

	@Inject
	public DrivingCostPopulationCheck(Population population) {
		this.population = population;
	}

	@Override
	public void notifyStartup(StartupEvent event) {
		long checked = 0;
		long freight = 0;
		double sum_EUR_km = 0.0;
		for (Person person : population.getPersons().values()) {
			if (FREIGHT_SUBPOPULATION.equals(PopulationUtils.getSubpopulation(person))) {
				freight++;
				continue;
			}
			sum_EUR_km += DrivingCost.ofPerson(person);
			checked++;
		}
		String mean = checked == 0 ? "n/a" : String.format(Locale.ROOT, "%.4f EUR/km", sum_EUR_km / checked);
		LOG.info(String.format(Locale.ROOT,
				"[driving cost] population: %d persons checked, mean %s %s; %d freight persons skipped (%.1f %%)", checked,
				DrivingCost.ATTRIBUTE, mean, freight,
				checked + freight == 0 ? 0.0 : 100.0 * freight / (checked + freight)));
	}
}
