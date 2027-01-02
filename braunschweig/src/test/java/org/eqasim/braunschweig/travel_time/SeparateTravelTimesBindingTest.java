package org.eqasim.braunschweig.travel_time;

import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;

import org.eqasim.braunschweig.BraunschweigConfigurator;
import org.eqasim.braunschweig.scenario.RunAdaptConfig;
import org.eqasim.core.scenario.config.GenerateConfig;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Scenario;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.router.util.TravelTime;
import org.matsim.core.scenario.ScenarioUtils;

import com.google.inject.Key;
import com.google.inject.name.Names;

/** The Braunschweig configurator installs the travel times of {@link SeparateTravelTimesModule} in every run (eqasim-bs#829). */
public class SeparateTravelTimesBindingTest {
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void passengersReadTheCarAndTrucksTheSlowerTime() throws Exception {
		check(List.of("car", "car_passenger", "motorcycle", "truck"));
	}

	/** MATSim has no observer for a mode outside analyzedModes; the run must start and the truck still read the car. */
	@Test
	public void aTruckOutsideTheAnalyzedModesStillReadsTheCar() throws Exception {
		check(List.of("car"));
	}

	private void check(List<String> analyzedModes) throws Exception {
		CommandLine cmd = new CommandLine.Builder(new String[0]).allowAnyOption(true).build();
		BraunschweigConfigurator configurator = new BraunschweigConfigurator(cmd);
		Config config = ConfigUtils.createConfig();
		configurator.updateConfig(config);
		new GenerateConfig(cmd, "", 0.01, 0, 1).run(config);
		RunAdaptConfig.adaptConfiguration(config, "");
		config.controller().setOutputDirectory(folder.newFolder("output").toString());
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.controller().setLastIteration(0);
		config.qsim().setMainModes(List.of("car", "truck"));
		config.travelTimeCalculator().setSeparateModes(true);
		config.travelTimeCalculator().setFilterModes(true);
		config.travelTimeCalculator().setAnalyzedModes(new HashSet<>(analyzedModes));
		configurator.updateConfig(config);

		Scenario scenario = ScenarioUtils.createScenario(config);
		configurator.configureScenario(scenario);
		Controler controller = new Controler(scenario);
		configurator.configureController(controller);

		TravelTime car = travelTime(controller, "car");
		assertSame(car, travelTime(controller, "car_passenger"));
		assertNotSame(car, travelTime(controller, "truck"));
		assertTrue(travelTime(controller, "truck") instanceof SlowerModeTravelTime);
	}

	private static TravelTime travelTime(Controler controller, String mode) {
		return controller.getInjector().getInstance(Key.get(TravelTime.class, Names.named(mode)));
	}
}
