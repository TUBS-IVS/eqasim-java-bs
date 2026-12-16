package org.eqasim.core.scenario.cutter;

import java.util.List;
import java.util.Set;
import org.eqasim.core.scenario.cutter.extent.CircularScenarioExtent;
import org.eqasim.core.scenario.cutter.network.MinimumNetworkFinder;
import org.eqasim.core.scenario.cutter.network.NetworkCutter;
import org.eqasim.core.scenario.cutter.network.RoadNetwork;
import org.eqasim.core.scenario.validation.ScenarioValidator;
import org.junit.Assert;
import org.junit.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Node;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.facilities.ActivityFacility;

public class CutRoadAccessTest {
  private final Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());

  private Node node(String name, double x, double y) {
    return NetworkUtils.createAndAddNode(scenario.getNetwork(), Id.createNodeId(name), new Coord(x, y));
  }

  private Link link(String name, Node start, Node end) {
    Link link = NetworkUtils.createAndAddLink(
        scenario.getNetwork(), Id.createLinkId(name), start, end, 100, 10, 800, 1);
    link.setAllowedModes(Set.of("car", "car_passenger", "bus"));
    return link;
  }

  private Link branch(String... restrictedModes) {
    Node a = node("a", 0, 0);
    Node b = node("b", 100, 0);
    Node c = node("c", 100, 100);
    Node d = node("d", 0, 100);
    Node e = node("e", 50, 0);
    Node outside = node("outside", 2000, 0);
    Link ae = link("ae", a, e);
    Link eb = link("eb", e, b);
    link("bc", b, c);
    link("ca", c, a);
    Link bd = link("bd", b, d);
    link("da", d, a);
    link("detour1", c, outside);
    link("detour2", outside, b);
    for (String mode : restrictedModes) {
      NetworkUtils.addDisallowedNextLinks(ae, mode, List.of(eb.getId(), bd.getId()));
    }
    return bd;
  }

  private void attach(Link link) {
    var facilities = scenario.getActivityFacilities();
    var facility = facilities.getFactory().createActivityFacility(
        Id.create("fixed", ActivityFacility.class), link.getCoord(), link.getId());
    facilities.addActivityFacility(facility);
    var population = scenario.getPopulation();
    var factory = population.getFactory();
    var person = factory.createPerson(Id.createPersonId("test"));
    var plan = factory.createPlan();
    var home = factory.createActivityFromCoord("home", facility.getCoord());
    home.setLinkId(link.getId());
    home.setFacilityId(facility.getId());
    plan.addActivity(home);
    person.addPlan(plan);
    population.addPerson(person);
  }

  private void cut(boolean clean) throws InterruptedException {
    var extent = new CircularScenarioExtent(new Coord(50, 0), 400);
    var roads = new RoadNetwork(scenario.getNetwork());
    // Isolate post-cut behaviour by fixing which detour the minimum-network step omits.
    var finder = new MinimumNetworkFinder(extent, roads, 1, 20) {
      @Override
      public Set<Id<Link>> run(Set<Id<Link>> links) {
        return Set.of();
      }
    };
    RunScenarioCutter.cutNetwork(scenario, new NetworkCutter(extent, scenario, finder), roads, clean);
  }

  @Test
  public void rejectsLostFacilityAndActivityAccessBeforeRoutingOrWriting() {
    Link link = branch("car");
    attach(link);
    var error = Assert.assertThrows(IllegalStateException.class, () -> cut(true));
    Assert.assertTrue(error.getMessage(), error.getMessage().contains("facilities=1, activities=1"));
    Assert.assertFalse(link.getAllowedModes().contains("car"));
  }

  @Test
  public void rejectsDeletedFacilityLinkBeforeWriting() {
    Link link = branch("car");
    link.setAllowedModes(Set.of("car"));
    attach(link);
    var error = Assert.assertThrows(IllegalStateException.class, () -> cut(true));
    Assert.assertTrue(error.getMessage(), error.getMessage().contains("facilities=1, activities=1"));
    Assert.assertFalse(scenario.getNetwork().getLinks().containsKey(link.getId()));
  }

  @Test
  public void unaffectedAssignmentsRemainValidAndBothRestrictedModesAreCleaned() throws Exception {
    Link link = branch("car", "car_passenger");
    attach(scenario.getNetwork().getLinks().get(Id.createLinkId("bc")));
    cut(true);
    Assert.assertFalse(scenario.getNetwork().getLinks().containsKey(Id.createLinkId("detour1")));
    Assert.assertEquals(Set.of("bus"), link.getAllowedModes());
    Assert.assertFalse(new ScenarioValidator().checkSpatialConsistency(scenario));
  }

  @Test
  public void passengerRuleDoesNotChangeUnrestrictedCarAssignments() throws Exception {
    Link link = branch("car_passenger");
    attach(link);
    cut(true);
    Assert.assertEquals(Set.of("car", "bus"), link.getAllowedModes());
    Assert.assertFalse(new ScenarioValidator().checkSpatialConsistency(scenario));
  }

  @Test
  public void disabledCleaningKeepsOriginalAccess() throws Exception {
    Link link = branch("car");
    attach(link);
    cut(false);
    Assert.assertEquals(Set.of("car", "car_passenger", "bus"), link.getAllowedModes());
  }
}
