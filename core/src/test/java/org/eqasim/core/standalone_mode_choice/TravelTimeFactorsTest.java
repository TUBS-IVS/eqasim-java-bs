package org.eqasim.core.standalone_mode_choice;

import static org.junit.Assert.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eqasim.core.standalone_mode_choice.RunStandaloneModeChoice.TravelTimeFactors;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.core.network.NetworkUtils;

public class TravelTimeFactorsTest {
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void theFactorOfTheRunningSlotScalesTheFreeSpeedAndNotTheCrossingPenalty() throws Exception {
		Path file = folder.newFile("factors.csv").toPath();
		// the morning peak from 07:00 to 09:00
		Files.write(file, List.of("timeUpperBound;travelTimeFactor", "25200;1.0", "32400;1.5", "108000;1.1"));
		var network = NetworkUtils.createNetwork();
		Link link = NetworkUtils.createAndAddLink(network, Id.createLinkId("link"),
				NetworkUtils.createAndAddNode(network, Id.createNodeId("from"), new Coord(0.0, 0.0)),
				NetworkUtils.createAndAddNode(network, Id.createNodeId("to"), new Coord(100.0, 0.0)), 100.0, 10.0, 1800.0, 1.0);
		TravelTimeFactors factors = new TravelTimeFactors(file.toString(), anyLink -> 4.2);

		double[][] expected = { { 0.0, 14.2 }, { 25199.0, 14.2 }, { 25200.0, 19.2 }, { 28800.0, 19.2 }, { 32400.0, 15.2 },
				{ 200000.0, 15.2 } };
		for (double[] row : expected) {
			assertEquals("at " + row[0] + " s", row[1], factors.getLinkTravelTime(link, row[0], null, null), 1e-9);
		}
	}
}
