package org.eqasim.core.scenario.preparation;

import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.network.Network;
import org.matsim.core.config.groups.NetworkConfigGroup;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.network.algorithms.MultimodalNetworkCleaner;
import org.matsim.core.network.algorithms.TransportModeNetworkFilter;
import org.matsim.core.network.turnRestrictions.DisallowedNextLinksUtils;

/** Makes effective road access compatible with MATSim's connected mode networks. */
public final class RoadModeConnectivity {
	private static final Logger logger = LogManager.getLogger(RoadModeConnectivity.class);

	private RoadModeConnectivity() {}

	public static boolean hasTurnRestrictions(Network network, String mode) {
		return network.getLinks().values().stream()
				.map(NetworkUtils::getDisallowedNextLinks)
				.anyMatch(rules -> rules != null && !rules.getDisallowedLinkSequences(mode).isEmpty());
	}

	public static void retainRoutableComponent(Network network, String mode) {
		long before = network.getLinks().values().stream().filter(link -> link.getAllowedModes().contains(mode)).count();
		if (before == 0) {
			return;
		}
		if (hasTurnRestrictions(network, mode)) {
			// Clean the same restricted subgraph as MATSim routing. Collapsing turn states on the
			// full graph can bring back links that are reachable only for another mode.
			var settings = new NetworkConfigGroup();
			// The mode filter copies any speed changes along with the links.
			settings.setTimeVariantNetwork(!NetworkUtils.getNetworkChangeEvents(network).isEmpty());
			Network filtered = NetworkUtils.createNetwork(settings);
			new TransportModeNetworkFilter(network).filter(filtered, Set.of(mode));
			NetworkUtils.cleanNetwork(filtered, Set.of(mode));
			for (var link : network.getLinks().values()) {
				if (link.getAllowedModes().contains(mode) && !filtered.getLinks().containsKey(link.getId())) {
					NetworkUtils.removeAllowedMode(link, mode);
				}
			}
			NetworkUtils.removeLinksWithoutModes(network);
			NetworkUtils.removeNodesWithoutLinks(network);
			DisallowedNextLinksUtils.clean(network);
		} else {
			new MultimodalNetworkCleaner(network).run(Set.of(mode));
		}
		long after = network.getLinks().values().stream().filter(link -> link.getAllowedModes().contains(mode)).count();
		if (before != after) {
			logger.warn("OSM road connectivity for {}: retained {}/{} links (removed access on {}, {}%)",
					mode, after, before, before - after, 100.0 * (before - after) / before);
		} else {
			logger.info("OSM road connectivity for {}: retained all {} links", mode, before);
		}
	}
}
