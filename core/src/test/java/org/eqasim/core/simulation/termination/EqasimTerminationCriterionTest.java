package org.eqasim.core.simulation.termination;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.List;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Every row of the termination table names the iteration its values were measured in (eqasim-bs#772). */
public class EqasimTerminationCriterionTest {
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void theLastRowNamesTheIterationTheRunEndedOn() throws Exception {
		File table = folder.newFile("termination.csv");
		var writer = new TerminationWriter(table.toString(), folder.newFile("termination.html").toString(), List.of("share"),
				List.of("stable"));
		int[] finished = { 0 };
		var criterion = new EqasimTerminationCriterion(0, 3, 0, Map.of("share", () -> (double) finished[0]),
				Map.of("stable", (history, iteration) -> 1.0), writer);

		// as MATSim calls it: the first method before an iteration, the second one after it
		assertFalse(criterion.mayTerminateAfterIteration(0));
		for (int iteration = 1; iteration <= 3; iteration++) {
			finished[0] = iteration - 1;
			assertEquals(iteration == 3, criterion.mayTerminateAfterIteration(iteration));
		}
		finished[0] = 3;
		assertTrue(criterion.doTerminate(3));

		List<TerminationData> rows = new TerminationReader(List.of("share"), List.of("stable"))
				.read(table.toURI().toURL());
		assertEquals(List.of(0, 1, 2, 3), rows.stream().map(row -> row.iteration).toList());
		assertEquals(List.of(0.0, 1.0, 2.0, 3.0), rows.stream().map(row -> row.indicators.get("share")).toList());
	}
}
