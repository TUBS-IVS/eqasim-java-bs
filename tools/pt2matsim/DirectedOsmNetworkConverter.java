import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Node;
import org.matsim.pt2matsim.config.OsmConverterConfigGroup;
import org.matsim.pt2matsim.osm.OsmMultimodalNetworkConverter;
import org.matsim.pt2matsim.osm.lib.AllowedTagsFilter;
import org.matsim.pt2matsim.osm.lib.Osm;
import org.matsim.pt2matsim.osm.lib.OsmData;
import org.matsim.pt2matsim.osm.lib.OsmDataImpl;
import org.matsim.pt2matsim.osm.lib.OsmFileReader;
import org.matsim.pt2matsim.tools.NetworkTools;

/** Adds directed positions in each OSM way while running the pinned pt2matsim 22.3 converter. */
public final class DirectedOsmNetworkConverter extends OsmMultimodalNetworkConverter {
  private static final String START_INDEX = "osm:way:startIndex";
  private static final String END_INDEX = "osm:way:endIndex";

  private record Positions(int start, int end) {}

  private final Map<Id<Link>, Positions> positions = new HashMap<>();
  private Osm.Way currentWay;
  private int nextStartIndex;

  private DirectedOsmNetworkConverter(OsmData data) {
    super(data);
  }

  @Override
  protected void createLink(Osm.Way way, Osm.Node fromNode, Osm.Node toNode, double length) {
    if (way != currentWay) {
      currentWay = way;
      nextStartIndex = 0;
    }
    int start = nextStartIndex;
    int end = nextRetainedPosition(way, start, fromNode, toNode);
    nextStartIndex = end;

    long firstId = id;
    super.createLink(way, fromNode, toNode, length);
    // At creation, pt2matsim emits the forward link first when it exists. This also
    // identifies the direction of a loop whose link endpoints are the same OSM node.
    boolean firstForward = !"-1".equals(way.getTags().get(Osm.Key.ONEWAY));
    for (long createdId = firstId; createdId < id; createdId++) {
      boolean forward = createdId == firstId && firstForward;
      positions.put(
          Id.createLinkId(createdId),
          forward ? new Positions(start, end) : new Positions(end, start));
    }
  }

  private int nextRetainedPosition(Osm.Way way, int start, Osm.Node fromNode, Osm.Node toNode) {
    List<Osm.Node> nodes = way.getNodes();
    if (nodes.get(start) != fromNode) {
      throw new IllegalStateException(
          "Source start does not match converter segment for way " + way.getId());
    }
    // The converter creates all retained nodes before creating links and skips consecutive
    // duplicate references. Advance from the previous position, including through loops.
    for (int end = start + 1; end < nodes.size(); end++) {
      Osm.Node node = nodes.get(end);
      if (node != nodes.get(end - 1)
          && network.getNodes().containsKey(Id.create(node.getId(), Node.class))) {
        if (node == toNode) {
          return end;
        }
        break;
      }
    }
    throw new IllegalStateException(
        "Source end does not match converter segment for way " + way.getId());
  }

  private void writeNetwork(OsmConverterConfigGroup config) {
    convert(config);
    // Cleaning may copy or discard links. Attach the captured positions to the survivors.
    for (Link link : getNetwork().getLinks().values()) {
      Positions position = positions.get(link.getId());
      if (position == null) {
        throw new IllegalStateException(
            "Missing source positions on converter link " + link.getId());
      }
      link.getAttributes().putAttribute(START_INDEX, position.start());
      link.getAttributes().putAttribute(END_INDEX, position.end());
    }
    NetworkTools.writeNetwork(getNetwork(), config.getOutputNetworkFile());
  }

  public static void main(String[] args) {
    if (args.length != 1) {
      throw new IllegalArgumentException("Expected one pt2matsim config file");
    }
    OsmConverterConfigGroup config = OsmConverterConfigGroup.loadConfig(args[0]);
    AllowedTagsFilter filter = new AllowedTagsFilter();
    filter.add(Osm.ElementType.WAY, Osm.Key.HIGHWAY, null);
    filter.add(Osm.ElementType.WAY, Osm.Key.RAILWAY, null);
    OsmData data = new OsmDataImpl(filter);
    new OsmFileReader(data).readFile(config.getOsmFile());
    new DirectedOsmNetworkConverter(data).writeNetwork(config);
  }
}
