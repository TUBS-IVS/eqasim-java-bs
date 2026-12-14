package org.eqasim.core.scenario.preparation;

import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.network.Network;
import org.matsim.core.network.algorithms.MultimodalNetworkCleaner;

/** Makes effective road access compatible with MATSim's connected mode networks. */
public final class RoadModeConnectivity {
	private static final Logger logger = LogManager.getLogger(RoadModeConnectivity.class);

	private RoadModeConnectivity() {}

	public static void retainRoutableComponent(Network network, String mode) {
		long before = network.getLinks().values().stream().filter(link -> link.getAllowedModes().contains(mode)).count();
		if (before == 0) {
			return;
		}
		new MultimodalNetworkCleaner(network).run(Set.of(mode));
		long after = network.getLinks().values().stream().filter(link -> link.getAllowedModes().contains(mode)).count();
		if (before != after) {
			logger.warn("OSM road connectivity for {}: retained {}/{} links (removed access on {}, {}%)",
					mode, after, before, before - after, 100.0 * (before - after) / before);
		} else {
			logger.info("OSM road connectivity for {}: retained all {} links", mode, before);
		}
	}
}
