package org.eqasim.braunschweig.scenario;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eqasim.braunschweig.BraunschweigConfigurator;
import org.eqasim.braunschweig.mode_choice.BraunschweigModeChoiceModule;
import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigModeParameters;
import org.eqasim.core.components.config.EqasimConfigGroup;
import org.eqasim.core.scenario.config.RunGenerateConfig;
import org.eqasim.core.simulation.termination.EqasimTerminationConfigGroup;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;

/** The pipeline sets the values of the mode choice and of the run from one file (eqasim-bs, ADR-0318). */
public class CentralParametersTest {
	/** The options the pipeline passes for the values this module sets itself. */
	private static final String[] SAME_VALUES = { //
			"--config:eqasim.crossingPenalty", "4.2", //
			"--config:routing.teleportedModeParameters[mode=walk].teleportedModeSpeed", "1.25", //
			"--config:routing.teleportedModeParameters[mode=walk].beelineDistanceFactor", "1.3", //
			"--config:routing.teleportedModeParameters[mode=bicycle].teleportedModeSpeed", "4.166666666666667", //
			"--config:routing.teleportedModeParameters[mode=bicycle].beelineDistanceFactor", "1.3", //
			"--config:replanning.strategysettings[strategyName=DiscreteModeChoice].weight", "0.05", //
			"--config:replanning.strategysettings[strategyName=KeepLastSelected].weight", "0.95", //
			"--config:eqasim:termination.horizon", "10", //
			"--config:eqasim:termination.smoothing", "20", //
			"--config:eqasim:termination.threshold", "0.001", //
			"--config:eqasim:termination.minimumIterations", "0" };

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();
	private Path generic;

	@Before
	public void generateConfig() throws Exception {
		generic = folder.getRoot().toPath().resolve("generic.xml");
		RunGenerateConfig.main(new String[] { "--sample-size", "0.01", "--threads", "4", "--prefix", "scenario_",
				"--random-seed", "1234", "--output-path", generic.toString() });
	}

	private Path adapt(String name, String... options) throws Exception {
		Path output = folder.getRoot().toPath().resolve(name);
		List<String> arguments = new ArrayList<>(List.of("--input-path", generic.toString(), "--output-path",
				output.toString(), "--prefix", "scenario_"));
		arguments.addAll(List.of(options));
		RunAdaptPassengerAvailabilityConfig.main(arguments.toArray(String[]::new));
		return output;
	}

	private static Config load(Path path) throws Exception {
		Config config = ConfigUtils.loadConfig(path.toString());
		new BraunschweigConfigurator(new CommandLine.Builder(new String[0]).build()).updateConfig(config);
		return config;
	}

	@Test
	public void theValuesOfTheModuleAsOptionsGiveTheSameConfig() throws Exception {
		assertArrayEquals(Files.readAllBytes(adapt("plain.xml")), Files.readAllBytes(adapt("options.xml", SAME_VALUES)));
	}

	@Test
	public void otherValuesReplaceThoseOfTheModule() throws Exception {
		String[] options = SAME_VALUES.clone();
		String[] changed = { "3.5", "1.1", "1.2", "4.0", "1.25", "0.1", "0.9", "12", "25", "0.002", "40" };
		for (int i = 0; i < changed.length; i++) {
			options[2 * i + 1] = changed[i];
		}
		Config config = load(adapt("changed.xml", options));

		assertEquals(3.5, EqasimConfigGroup.get(config).getCrossingPenalty(), 0.0);
		var teleported = config.routing().getTeleportedModeParams();
		assertEquals(1.1, teleported.get("walk").getTeleportedModeSpeed(), 0.0);
		assertEquals(1.2, teleported.get("walk").getBeelineDistanceFactor(), 0.0);
		assertEquals(4.0, teleported.get("bicycle").getTeleportedModeSpeed(), 0.0);
		assertEquals(1.25, teleported.get("bicycle").getBeelineDistanceFactor(), 0.0);
		assertEquals(0.1, weight(config, "DiscreteModeChoice", null), 0.0);
		assertEquals(0.9, weight(config, "KeepLastSelected", null), 0.0);
		EqasimTerminationConfigGroup termination = EqasimTerminationConfigGroup.getOrCreate(config);
		assertEquals(12, termination.getHorizon());
		assertEquals(25, termination.getSmoothing());
		assertEquals(0.002, termination.getThreshold(), 0.0);
		assertEquals(40, termination.getMinimumIterations());
	}

	@Test
	public void freightIsReroutedAtTheShareOfTheResidents() throws Exception {
		Config config = load(adapt("plain.xml"));
		RunInjectFreight.adaptConfig(config);
		assertEquals(0.05, weight(config, "ReRoute", "freight"), 0.0);
		assertEquals(0.95, weight(config, "KeepLastSelected", "freight"), 0.0);

		Config changed = load(adapt("changed.xml", SAME_VALUES[10], "0.1", SAME_VALUES[12], "0.9"));
		RunInjectFreight.adaptConfig(changed);
		assertEquals(0.1, weight(changed, "ReRoute", "freight"), 0.0);
		assertEquals(0.9, weight(changed, "KeepLastSelected", "freight"), 0.0);

		// Weights are relative: 2 of 40 is a share of 5 percent, too.
		Config relative = load(adapt("relative.xml", SAME_VALUES[10], "2.0", SAME_VALUES[12], "38.0"));
		RunInjectFreight.adaptConfig(relative);
		assertEquals(0.05, weight(relative, "ReRoute", "freight"), 1e-12);
		assertEquals(0.95, weight(relative, "KeepLastSelected", "freight"), 1e-12);

		Config without = load(adapt("without.xml", SAME_VALUES[10], "0.0"));
		assertThrows(IllegalStateException.class, () -> RunInjectFreight.adaptConfig(without));
	}

	private static double weight(Config config, String strategy, String subpopulation) {
		List<StrategySettings> found = config.replanning().getStrategySettings().stream()
				.filter(settings -> strategy.equals(settings.getStrategyName())
						&& java.util.Objects.equals(subpopulation, settings.getSubpopulation()))
				.toList();
		assertEquals(1, found.size());
		return found.get(0).getWeight();
	}

	@Test
	public void aRelativeParameterFileIsReadBesideTheConfig() throws Exception {
		Path path = adapt("plain.xml");
		Files.writeString(folder.getRoot().toPath().resolve("parameters.yml"), "car.alpha_u: 0.25\nbraunschweigPt.onlyBus_u: -1.5\n");
		Config config = load(path);
		EqasimConfigGroup eqasim = EqasimConfigGroup.get(config);
		BraunschweigModeChoiceModule module = new BraunschweigModeChoiceModule(new CommandLine.Builder(new String[0]).build());

		eqasim.setModeParametersPath("parameters.yml");
		BraunschweigModeParameters parameters = module.provideModeChoiceParameters(eqasim, config);
		assertEquals(0.25, parameters.car.alpha_u, 0.0);
		assertEquals(-1.5, parameters.braunschweigPt.onlyBus_u, 0.0);
		assertEquals(BraunschweigModeParameters.buildDefault().walk.alpha_u, parameters.walk.alpha_u, 0.0);

		Files.writeString(folder.getRoot().toPath().resolve("parameters.yml"), "car.alpha: 0.25\n");
		assertThrows(IllegalStateException.class, () -> module.provideModeChoiceParameters(eqasim, config));
	}
}
