package org.eqasim.braunschweig.scenario;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.core.network.NetworkChangeEvent;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.network.io.NetworkChangeEventsWriter;
import org.matsim.core.network.io.MatsimNetworkReader;
import org.matsim.lanes.Lane;
import org.matsim.lanes.Lanes;
import org.matsim.lanes.LanesUtils;
import org.matsim.lanes.LanesWriter;

/** Serializes already resolved OSM road inputs with the runtime's MATSim writers. */
public final class RunWriteOsmRoadInputs {
	private RunWriteOsmRoadInputs() {}

	public static void main(String[] args) throws CommandLine.ConfigurationException, IOException {
		CommandLine command = new CommandLine.Builder(args).requireOptions("config-path")
				.allowOptions("lane-rows", "lane-file", "change-rows", "change-file").build();
		Path configPath = Path.of(command.getOptionStrict("config-path")).toAbsolutePath();
		Config config = ConfigUtils.loadConfig(configPath.toString());
		Path directory = configPath.getParent();
		Network network = NetworkUtils.createNetwork();
		new MatsimNetworkReader(network).parse(config.network().getInputFileURL(config.getContext()));

		if (command.hasOption("lane-rows")) {
			String file = localFilename(command.getOptionStrict("lane-file"));
			Path rows = directory.resolve(localFilename(command.getOptionStrict("lane-rows")));
			new LanesWriter(readLanes(network, rows, config.qsim().getMainModes())).write(directory.resolve(file).toString());
			config.network().setLaneDefinitionsFile(file);
			config.qsim().setUseLanes(true);
		}
		if (command.hasOption("change-rows")) {
			String file = localFilename(command.getOptionStrict("change-file"));
			Path rows = directory.resolve(localFilename(command.getOptionStrict("change-rows")));
			new NetworkChangeEventsWriter().write(directory.resolve(file).toString(), readChanges(network, rows));
			config.network().setChangeEventsInputFile(file);
			config.network().setTimeVariantNetwork(true);
		}
		new ConfigWriter(config).write(configPath.toString());
	}

	private static String localFilename(String name) {
		if (name.isBlank() || name.equals(".") || name.equals("..") || name.matches(".*[/\\\\:].*")) {
			throw new IllegalArgumentException("Expected a filename relative to the scenario directory: " + name);
		}
		return name;
	}

	private record Branch(double representedLanes, double startDistance, double capacityFraction, List<Id<Link>> successors) {}

	private static Lanes readLanes(Network network, Path path, Collection<String> routedModes) throws IOException {
		Map<Link, List<Branch>> groups = new LinkedHashMap<>();
		for (String line : Files.readAllLines(path)) {
			String[] fields = line.split("\t", -1);
			if (fields.length < 5) {
				throw new IllegalArgumentException("Invalid OSM lane row: " + line);
			}
			Link link = requireLink(network, fields[0]);
			double represented = positiveNumber(fields[1]);
			double start = positiveNumber(fields[2]);
			double fraction = positiveNumber(fields[3]);
			if (start > link.getLength()) {
				throw new IllegalArgumentException("OSM lane starts beyond link " + link.getId());
			}
			// A mapped pocket can span the whole link. Keep a numerically distinct root for the native lane graph.
			if (start == link.getLength()) {
				start = Math.nextDown(start);
			}
			List<Id<Link>> successors = new ArrayList<>();
			for (int i = 4; i < fields.length; i++) {
				Id<Link> id = Id.createLinkId(fields[i]);
				if (!link.getToNode().getOutLinks().containsKey(id)) {
					throw new IllegalArgumentException("OSM lane on " + link.getId() + " has invalid successor " + id);
				}
				successors.add(id);
			}
			groups.computeIfAbsent(link, ignored -> new ArrayList<>()).add(new Branch(represented, start, fraction, successors));
		}
		if (groups.isEmpty()) {
			throw new IllegalArgumentException("No OSM lane rows in " + path);
		}

		Lanes lanes = LanesUtils.createLanesContainer();
		var factory = lanes.getFactory();
		for (var entry : groups.entrySet()) {
			Link link = entry.getKey();
			List<Branch> branches = entry.getValue();
			double fraction = branches.stream().mapToDouble(Branch::capacityFraction).sum();
			if (Math.abs(fraction - 1.0) > 1e-9
					|| branches.stream().anyMatch(branch -> branch.startDistance() != branches.getFirst().startDistance())) {
				throw new IllegalArgumentException("OSM lanes must preserve total capacity and share a split point on " + link.getId());
			}
			Set<Id<Link>> covered = new HashSet<>();
			branches.forEach(branch -> covered.addAll(branch.successors()));
			for (Link out : link.getToNode().getOutLinks().values()) {
				if (!covered.contains(out.getId()) && routedModes.stream().anyMatch(mode ->
						link.getAllowedModes().contains(mode) && out.getAllowedModes().contains(mode))) {
					throw new IllegalArgumentException("OSM lanes on " + link.getId() + " omit routable successor " + out.getId());
				}
			}
			double capacityPerHour = link.getCapacity() * 3600.0 / network.getCapacityPeriod();
			var assignment = factory.createLanesToLinkAssignment(link.getId());
			Lane upstream = factory.createLane(Id.create(link.getId() + ".0", Lane.class));
			upstream.setStartsAtMeterFromLinkEnd(link.getLength());
			upstream.setCapacityVehiclesPerHour(capacityPerHour);
			upstream.setNumberOfRepresentedLanes(link.getNumberOfLanes());
			assignment.addLane(upstream);
			for (int index = 0; index < branches.size(); index++) {
				Branch branch = branches.get(index);
				Lane lane = factory.createLane(Id.create(link.getId() + "." + (index + 1), Lane.class));
				lane.setStartsAtMeterFromLinkEnd(branch.startDistance());
				lane.setCapacityVehiclesPerHour(capacityPerHour * branch.capacityFraction());
				lane.setNumberOfRepresentedLanes(branch.representedLanes());
				lane.setAlignment(index);
				branch.successors().forEach(lane::addToLinkId);
				assignment.addLane(lane);
				upstream.addToLaneId(lane.getId());
			}
			lanes.addLanesToLinkAssignment(assignment);
		}
		return lanes;
	}

	private static List<NetworkChangeEvent> readChanges(Network network, Path path) throws IOException {
		List<NetworkChangeEvent> events = new ArrayList<>();
		for (String line : Files.readAllLines(path)) {
			String[] fields = line.split("\t", -1);
			if (fields.length != 4) {
				throw new IllegalArgumentException("Invalid OSM network change row: " + line);
			}
			double time = Double.parseDouble(fields[1]);
			if (!Double.isFinite(time) || time < 0) {
				throw new IllegalArgumentException("Invalid network change time: " + line);
			}
			NetworkChangeEvent event = new NetworkChangeEvent(time);
			event.addLink(requireLink(network, fields[0]));
			double value = positiveNumber(fields[3]);
			if (!fields[2].equals("freespeed_m_s")) {
				throw new IllegalArgumentException("Unexpected OSM change quantity: " + fields[2]);
			}
			event.setFreespeedChange(new NetworkChangeEvent.ChangeValue(
					NetworkChangeEvent.ChangeType.ABSOLUTE_IN_SI_UNITS, value));
			events.add(event);
		}
		if (events.isEmpty()) {
			throw new IllegalArgumentException("No OSM change rows in " + path);
		}
		events.sort(Comparator.comparingDouble(NetworkChangeEvent::getStartTime));
		return events;
	}

	private static Link requireLink(Network network, String id) {
		Link link = network.getLinks().get(Id.createLinkId(id));
		if (link == null) {
			throw new IllegalArgumentException("OSM road input references missing link " + id);
		}
		return link;
	}

	private static double positiveNumber(String text) {
		double value = Double.parseDouble(text);
		if (!Double.isFinite(value) || value <= 0) {
			throw new IllegalArgumentException("Expected a finite positive number, got " + text);
		}
		return value;
	}
}
