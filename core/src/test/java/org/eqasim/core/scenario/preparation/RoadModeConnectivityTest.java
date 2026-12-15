package org.eqasim.core.scenario.preparation;

import java.util.List;
import java.util.Set;
import org.junit.Assert;
import org.junit.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.network.Node;
import org.matsim.core.config.groups.NetworkConfigGroup;
import org.matsim.core.network.NetworkChangeEvent;
import org.matsim.core.network.NetworkUtils;

public class RoadModeConnectivityTest {
  private static Link link(Network network, String id, Node from, Node to) {
    Link link = NetworkUtils.createAndAddLink(network, Id.createLinkId(id), from, to, 100, 10, 800, 1);
    link.setAllowedModes(Set.of("car", "truck", "bus"));
    return link;
  }

  @Test
  public void turnBanCanDisconnectAnOtherwiseConnectedBranchAfterCut() {
    Network network = NetworkUtils.createNetwork();
    Node a = NetworkUtils.createAndAddNode(network, Id.createNodeId("a"), new Coord(0, 0));
    Node b = NetworkUtils.createAndAddNode(network, Id.createNodeId("b"), new Coord(100, 0));
    Node c = NetworkUtils.createAndAddNode(network, Id.createNodeId("c"), new Coord(100, 100));
    Node d = NetworkUtils.createAndAddNode(network, Id.createNodeId("d"), new Coord(0, 100));
    Link ab = link(network, "ab", a, b);
    link(network, "bc", b, c);
    link(network, "ca", c, a);
    Link bd = link(network, "bd", b, d);
    link(network, "da", d, a);
    NetworkUtils.addDisallowedNextLinks(ab, "car", List.of(bd.getId()));
    RoadModeConnectivity.retainRoutableComponent(network, "car");
    Assert.assertEquals(Set.of("truck", "bus"), network.getLinks().get(bd.getId()).getAllowedModes());
    Assert.assertEquals(Set.of("truck", "bus"),
        network.getLinks().get(Id.createLinkId("da")).getAllowedModes());
    Assert.assertTrue(network.getLinks().get(ab.getId()).getAllowedModes().contains("car"));
    Assert.assertEquals(5, network.getLinks().size());
  }

  @Test
  public void validProhibitionSurvivesModeCleaningWithoutChangingRoadIds() {
    Network network = NetworkUtils.createNetwork();
    Node a = NetworkUtils.createAndAddNode(network, Id.createNodeId("a"), new Coord(0, 0));
    Node b = NetworkUtils.createAndAddNode(network, Id.createNodeId("b"), new Coord(100, 0));
    Node c = NetworkUtils.createAndAddNode(network, Id.createNodeId("c"), new Coord(0, 100));
    Link ab = link(network, "ab", a, b);
    Link ba = link(network, "ba", b, a);
    link(network, "bc", b, c);
    link(network, "ca", c, a);
    link(network, "cb", c, b);
    NetworkUtils.addDisallowedNextLinks(ab, "truck", List.of(ba.getId()));
    RoadModeConnectivity.retainRoutableComponent(network, "car");
    RoadModeConnectivity.retainRoutableComponent(network, "truck");
    Assert.assertEquals(5, network.getLinks().size());
    Assert.assertTrue(NetworkUtils.getDisallowedNextLinks(network.getLinks().get(ab.getId()))
        .getDisallowedLinkSequences("truck").contains(List.of(ba.getId())));
  }

  @Test
  public void disconnectedTurnStatesCannotRestoreMotorAccessOnIsolatedTransitLinks() {
    Network network = NetworkUtils.createNetwork();
    Node a = NetworkUtils.createAndAddNode(network, Id.createNodeId("a"), new Coord(0, 0));
    Node b = NetworkUtils.createAndAddNode(network, Id.createNodeId("b"), new Coord(100, 0));
    Node c = NetworkUtils.createAndAddNode(network, Id.createNodeId("c"), new Coord(0, 100));
    link(network, "ab", a, b);
    link(network, "bc", b, c);
    link(network, "ca", c, a);
    link(network, "ba", b, a);
    link(network, "cb", c, b);
    Node x = NetworkUtils.createAndAddNode(network, Id.createNodeId("x"), new Coord(200, 0));
    Node y = NetworkUtils.createAndAddNode(network, Id.createNodeId("y"), new Coord(300, 0));
    Node z = NetworkUtils.createAndAddNode(network, Id.createNodeId("z"), new Coord(300, 100));
    Link xy = link(network, "xy", x, y);
    Link yx = link(network, "yx", y, x);
    link(network, "yz", y, z);
    link(network, "zx", z, x);
    NetworkUtils.addDisallowedNextLinks(xy, "car", List.of(yx.getId()));
    NetworkUtils.addDisallowedNextLinks(xy, "truck", List.of(yx.getId()));

    RoadModeConnectivity.retainRoutableComponent(network, "car");

    for (String id : List.of("xy", "yx", "yz", "zx")) {
      Assert.assertEquals(Set.of("truck", "bus"),
          network.getLinks().get(Id.createLinkId(id)).getAllowedModes());
    }
    Assert.assertTrue(NetworkUtils.getDisallowedNextLinks(xy)
        .getDisallowedLinkSequences("truck").contains(List.of(yx.getId())));
    Assert.assertEquals(9, network.getLinks().size());
  }

  @Test
  public void modeFilterPreservesScheduledSpeedChangesAlongsideTurnRestrictions() {
    var settings = new NetworkConfigGroup();
    settings.setTimeVariantNetwork(true);
    Network network = NetworkUtils.createNetwork(settings);
    Node a = NetworkUtils.createAndAddNode(network, Id.createNodeId("a"), new Coord(0, 0));
    Node b = NetworkUtils.createAndAddNode(network, Id.createNodeId("b"), new Coord(100, 0));
    Node c = NetworkUtils.createAndAddNode(network, Id.createNodeId("c"), new Coord(0, 100));
    Link ab = link(network, "ab", a, b);
    Link ba = link(network, "ba", b, a);
    link(network, "bc", b, c);
    link(network, "ca", c, a);
    link(network, "cb", c, b);
    NetworkUtils.addDisallowedNextLinks(ab, "car", List.of(ba.getId()));
    var change = new NetworkChangeEvent(3600);
    change.addLink(ab);
    change.setFreespeedChange(new NetworkChangeEvent.ChangeValue(
        NetworkChangeEvent.ChangeType.ABSOLUTE_IN_SI_UNITS, 5));
    NetworkUtils.addNetworkChangeEvent(network, change);

    RoadModeConnectivity.retainRoutableComponent(network, "car");

    Assert.assertEquals(1, NetworkUtils.getNetworkChangeEvents(network).size());
    Assert.assertEquals(10, ab.getFreespeed(3599), 1e-6);
    Assert.assertEquals(5, ab.getFreespeed(3601), 1e-6);
    Assert.assertTrue(NetworkUtils.getDisallowedNextLinks(ab)
        .getDisallowedLinkSequences("car").contains(List.of(ba.getId())));
  }
}
