package org.eqasim.braunschweig.household;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.inject.ProvisionException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.eqasim.core.simulation.vdf.engine.VDFEngineConfigGroup;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonArrivalEvent;
import org.matsim.api.core.v01.events.PersonDepartureEvent;
import org.matsim.api.core.v01.events.PersonStuckEvent;
import org.matsim.api.core.v01.events.VehicleEndsParkingSearch;
import org.matsim.api.core.v01.events.VehicleEntersTrafficEvent;
import org.matsim.api.core.v01.events.VehicleLeavesTrafficEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.network.Node;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.PopulationFactory;
import org.matsim.api.core.v01.population.PopulationWriter;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.PlansConfigGroup.TripDurationHandling;
import org.matsim.core.config.groups.QSimConfigGroup.VehicleBehavior;
import org.matsim.core.config.groups.QSimConfigGroup.VehiclesSource;
import org.matsim.core.controler.events.BeforeMobsimEvent;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.events.MatsimEventsReader;
import org.matsim.core.events.algorithms.EventWriterXML;
import org.matsim.core.events.handler.BasicEventHandler;
import org.matsim.core.mobsim.framework.listeners.MobsimInitializedListener;
import org.matsim.core.mobsim.qsim.AbstractQSimModule;
import org.matsim.core.mobsim.qsim.PopulationModule;
import org.matsim.core.mobsim.qsim.QSim;
import org.matsim.core.mobsim.qsim.QSimBuilder;
import org.matsim.core.mobsim.qsim.qnetsimengine.QLinkI;
import org.matsim.core.mobsim.qsim.qnetsimengine.parking.ConstantParkingSearchTime;
import org.matsim.core.mobsim.qsim.qnetsimengine.parking.ParkingVehicleHandler;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.population.io.PopulationReader;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.households.Household;
import org.matsim.households.HouseholdsReaderV10;
import org.matsim.households.HouseholdsWriterV10;
import org.matsim.lanes.Lane;
import org.matsim.lanes.LanesUtils;
import org.matsim.vehicles.MatsimVehicleReader;
import org.matsim.vehicles.MatsimVehicleWriter;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

public class HouseholdVehicleQSimModuleTest {
  private static final Id<Link> HOME = Id.createLinkId("H");
  private static final Id<Link> WORK = Id.createLinkId("W");
  private static final Id<Link> GO = Id.createLinkId("go");
  private static final Id<Link> BACK = Id.createLinkId("back");
  private static final Id<Vehicle> FIRST = Id.createVehicleId("one");
  private static final Id<Vehicle> SECOND = Id.createVehicleId("two");
  private static final Id<Vehicle> IDLE = Id.createVehicleId("idle");

  @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  private final Config config = ConfigUtils.createConfig();
  private final List<Event> events = new ArrayList<>();
  private final Map<Id<Vehicle>, Id<Link>> initiallyParked = new HashMap<>();
  private Scenario scenario;
  private Household household;
  private PopulationFactory factory;

  @Before
  public void setUp() {
    config.global().setRandomSeed(1234);
    config.qsim().setNumberOfThreads(1);
    config.qsim().setEndTime(3200);
    config.qsim().setVehiclesSource(VehiclesSource.fromVehiclesData);
    config.qsim().setVehicleBehavior(VehicleBehavior.wait);
    scenario = ScenarioUtils.createScenario(config);
    Network network = scenario.getNetwork();
    Node a = NetworkUtils.createAndAddNode(network, Id.createNodeId("a"), new Coord(0, 0));
    Node b = NetworkUtils.createAndAddNode(network, Id.createNodeId("b"), new Coord(1000, 0));
    Node c = NetworkUtils.createAndAddNode(network, Id.createNodeId("c"), new Coord(1000, 1000));
    Node d = NetworkUtils.createAndAddNode(network, Id.createNodeId("d"), new Coord(0, 1000));
    NetworkUtils.createAndAddLink(network, HOME, a, b, 1000, 10, 3600, 1);
    NetworkUtils.createAndAddLink(network, GO, b, c, 1000, 10, 3600, 1);
    NetworkUtils.createAndAddLink(network, WORK, c, d, 1000, 10, 3600, 1);
    NetworkUtils.createAndAddLink(network, BACK, d, a, 1000, 10, 3600, 1);

    household =
        scenario.getHouseholds().getFactory().createHousehold(Id.create("hh", Household.class));
    scenario.getHouseholds().getHouseholds().put(household.getId(), household);
    for (Id<Vehicle> id : List.of(FIRST, SECOND, IDLE)) {
      VehicleType type = VehicleUtils.createVehicleType(Id.create("type-" + id, VehicleType.class));
      type.setNetworkMode(TransportMode.car);
      scenario.getVehicles().addVehicleType(type);
      scenario.getVehicles().addVehicle(VehicleUtils.createVehicle(id, type));
      household.addVehicleId(id);
    }
    factory = scenario.getPopulation().getFactory();
  }

  @Test
  public void stockQSimMissesSecondVehicleWhenOnlyBorrowed() {
    switchCars();
    run(false);
    assertEquals(Map.of(FIRST, HOME), initiallyParked);
    assertTrue(eventsOfType(PersonStuckEvent.class).size() > 0);
  }

  @Test
  public void switchUsesOnlyTheTwoPlannedCarsWithTheirOriginalTypes() {
    switchCars();
    run(true);
    assertEquals(Map.of(FIRST, HOME, SECOND, HOME), initiallyParked);
    assertEquals(
        List.of(FIRST, SECOND),
        homeEntries().stream().map(VehicleEntersTrafficEvent::getVehicleId).toList());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void plannedSwitchSurvivesPopulationXmlRoundTrip() throws IOException {
    switchCars();
    String file = temporaryFolder.newFile("plans.xml.gz").getAbsolutePath();
    new PopulationWriter(scenario.getPopulation()).write(file);
    scenario.getPopulation().removePerson(Id.createPersonId("A"));
    new PopulationReader(scenario).readFile(file);
    run(true);
    assertEquals(
        List.of(FIRST, SECOND),
        homeEntries().stream().map(VehicleEntersTrafficEvent::getVehicleId).toList());
    assertEquals(
        "700.0",
        eventsNamed("householdVehicleReady").get(2).getAttributes().get("plannedDeparture"));
  }

  @Test
  public void existingSecondCarIsNotPlacedTwiceAndTheMappingIsUntouched() {
    switchCars();
    roundTrip(driver("B", SECOND), SECOND, 1400, 1400, 1800);
    run(true);
    assertEquals(Map.of(FIRST, HOME, SECOND, HOME), initiallyParked);
    assertEquals(List.of("A", "A", "B"), homeDrivers());
    Person person = scenario.getPopulation().getPersons().get(Id.createPersonId("A"));
    assertEquals(FIRST, VehicleUtils.getVehicleId(person, TransportMode.car));
  }

  @Test
  public void readinessExcludesTheRoadQueueAndDoesNotRequireGlobalWait() throws IOException {
    config.qsim().setVehicleBehavior(VehicleBehavior.teleport);
    config.qsim().setEndTime(40000);
    roundTrip(driver("A", FIRST), FIRST, 35000, 35000, 36518);
    roundTrip(driver("B", SECOND), FIRST, 36750, 36300, 37000);
    run(true);
    assertEquals(VehicleBehavior.teleport, config.qsim().getVehicleBehavior());
    Id<Person> borrower = Id.createPersonId("B");
    var departures =
        eventsOfType(PersonDepartureEvent.class).stream()
            .filter(event -> borrower.equals(event.getPersonId()))
            .toList();
    assertEquals(2, departures.size());
    assertEquals(36300, departures.getFirst().getTime(), 0);
    assertTrue(
        eventsOfType(PersonArrivalEvent.class).stream()
                .filter(event -> borrower.equals(event.getPersonId()))
                .findFirst()
                .orElseThrow()
                .getTime()
            > 36721);
    assertEquals(36721, homeEntries().get(1).getTime(), 0);
    String file = temporaryFolder.newFile("events.xml.gz").getAbsolutePath();
    EventWriterXML writer = new EventWriterXML(file);
    events.forEach(writer::handleEvent);
    writer.closeFile();
    events.clear();
    EventsManager replay = EventsUtils.createEventsManager();
    replay.addHandler((BasicEventHandler) events::add);
    new MatsimEventsReader(replay).readFile(file);
    List<Event> ready = eventsNamed("householdVehicleReady");
    assertEquals(4, ready.size());
    Event pickup = ready.get(2);
    assertEquals(36720, pickup.getTime(), 0);
    var attrs = pickup.getAttributes();
    assertEquals("B", attrs.get("person"));
    assertEquals(FIRST.toString(), attrs.get("vehicle"));
    assertEquals(HOME.toString(), attrs.get("link"));
    assertEquals(36750, Double.parseDouble(attrs.get("plannedDeparture")), 0);
    assertEquals(36300, Double.parseDouble(attrs.get("requestTime")), 0);
    assertEquals(420, Double.parseDouble(attrs.get("resourceWait")), 0);
  }

  @Test
  public void handoverFollowsParkingCompletionNotTrafficExit() {
    config.qsim().setNumberOfThreads(2);
    earlyThirdDriver();
    run(
        true,
        builder ->
            builder.addOverridingQSimModule(
                new AbstractQSimModule() {
                  @Override
                  protected void configureQSim() {
                    addVehicleHandlerBinding().to(ParkingVehicleHandler.class);
                    addParkingSearchTimeCalculatorBinding()
                        .toInstance(new ConstantParkingSearchTime(25));
                  }
                }));
    assertEquals(List.of("A", "B", "C"), homeDrivers());
    double exit = eventsOfType(VehicleLeavesTrafficEvent.class).get(1).getTime();
    double parked = eventsOfType(VehicleEndsParkingSearch.class).get(1).getTime();
    assertTrue(parked > exit);
    assertEquals(parked, eventsNamed("householdVehicleReady").get(2).getTime(), 0);
    assertEquals(6, eventsNamed("householdVehicleReady").size());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void reportsBothWaitingDriversOnceAtTheHorizon() {
    config.qsim().setEndTime(560);
    earlyThirdDriver();
    run(true);
    var unresolved = eventsNamed("householdVehicleUnresolved");
    assertTrue(
        unresolved.stream()
            .anyMatch(
                event ->
                    "B".equals(event.getAttributes().get("person"))
                        && "waitingForVehicle".equals(event.getAttributes().get("reason"))));
    assertTrue(
        unresolved.stream()
            .anyMatch(
                event ->
                    "C".equals(event.getAttributes().get("person"))
                        && "waitingForOrder".equals(event.getAttributes().get("reason"))));
    assertEquals(1, stuckCount("B"));
    assertEquals(1, stuckCount("C"));
    assertEquals(2, eventsNamed("householdVehicleReady").size());
  }

  @Test
  public void finalMovementInProgressIsNotAWaitingDriver() {
    config.qsim().setEndTime(500);
    roundTrip(driver("A", FIRST), FIRST, 100, 100, 400);
    run(true);
    assertEquals(1, eventsNamed("householdVehicleOpen").size());
    assertTrue(eventsNamed("householdVehicleUnresolved").isEmpty());
  }

  @Test
  public void parkedAwayAtDayEndIsAnOpenReservation() {
    Plan plan = driver("A", FIRST);
    ((Activity) plan.getPlanElements().getFirst()).setEndTime(100);
    plan.addLeg(leg(FIRST, 100, HOME, GO, WORK));
    plan.addActivity(factory.createActivityFromLinkId("work", WORK));
    run(true);
    assertEquals(
        "parkedAway", eventsNamed("householdVehicleOpen").getFirst().getAttributes().get("reason"));
    assertTrue(eventsNamed("householdVehicleUnresolved").isEmpty());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void evenAParkedCarCannotBeTakenAheadOfTheFirstDriver() {
    Plan plan = driver("A", FIRST);
    ((Activity) plan.getPlanElements().getFirst()).setEndTime(100);
    Leg loop = leg(FIRST, 100, HOME, GO, HOME);
    NetworkRoute sameLink = RouteUtils.createLinkNetworkRouteImpl(HOME, HOME);
    sameLink.setVehicleId(FIRST);
    sameLink.setDistance(0);
    sameLink.setTravelTime(0);
    loop.setRoute(sameLink);
    loop.setTravelTime(0);
    plan.addLeg(loop);
    plan.addActivity(factory.createActivityFromLinkId("home", HOME));
    roundTrip(driver("B", SECOND), FIRST, 150, 50, 500);
    run(true);
    assertEquals(List.of("A", "B"), homeDrivers());
    assertEquals(
        eventsOfType(VehicleLeavesTrafficEvent.class).getFirst().getTime(),
        eventsNamed("householdVehicleReady").get(1).getTime(),
        0);
    assertTrue(eventsNamed("householdVehicleUnresolved").isEmpty());
  }

  @Test
  public void startingAwayOverridesStalePlacementForAllMappedUsers() {
    VehicleUtils.setInitialLinkId(scenario.getVehicles().getVehicles().get(FIRST), HOME);
    Plan away = driver("A", FIRST);
    Activity work = factory.createActivityFromLinkId("work", WORK);
    work.setEndTime(100);
    away.getPlanElements().set(0, work);
    away.addLeg(leg(FIRST, 100, WORK, BACK, HOME));
    away.addActivity(factory.createActivityFromLinkId("home", HOME));
    roundTrip(driver("B", FIRST), FIRST, 500, 500, 900);
    run(true);
    assertEquals(Map.of(FIRST, WORK), initiallyParked);
    assertEquals(List.of("B"), homeDrivers());
  }

  @Test
  public void rejectsPlacementBeforePopulation() {
    switchCars();
    ProvisionException failure =
        assertThrows(
            ProvisionException.class,
            () ->
                run(
                    true,
                    builder ->
                        builder.configureQSimComponents(
                            components -> {
                              components.removeNamedComponent(PopulationModule.COMPONENT_NAME);
                              components.addNamedComponent(PopulationModule.COMPONENT_NAME);
                            })));
    assertTrue(failure.getMessage().contains("population"));
  }

  @Test
  public void rejectsOneCarUsedByTwoHouseholds() {
    roundTrip(driver("A", FIRST), FIRST, 100, 100, 400);
    Plan second = driver("B", FIRST);
    roundTrip(second, FIRST, 700, 700, 1100);
    household.removeMemberId(second.getPerson().getId());
    var households = scenario.getHouseholds();
    Household other = households.getFactory().createHousehold(Id.create("hh2", Household.class));
    households.getHouseholds().put(other.getId(), other);
    other.addMemberId(second.getPerson().getId());
    other.addVehicleId(FIRST);
    assertThrows(IllegalStateException.class, () -> HouseholdVehicleChain.prepare(scenario));
  }

  /** The cars are parked in this order, so it has to be the same in every run. */
  @Test
  public void theCarsKeepTheirOrderWithAnyNumberOfThreads() {
    var households = scenario.getHouseholds();
    var type = scenario.getVehicles().getVehicles().get(FIRST).getType();
    for (int number = 0; number < 300; number++) {
      Id<Vehicle> car = Id.createVehicleId("car " + number);
      scenario.getVehicles().addVehicle(VehicleUtils.createVehicle(car, type));
      Household home = households.getFactory().createHousehold(Id.create(number, Household.class));
      households.getHouseholds().put(home.getId(), home);
      home.addVehicleId(car);
      for (int member = 0; member < 2; member++) {
        Plan plan = driver(number + " " + member, car);
        roundTrip(plan, car, 100 + 500 * member, 100 + 500 * member, 400 + 500 * member);
        household.removeMemberId(plan.getPerson().getId());
        home.addMemberId(plan.getPerson().getId());
      }
    }
    var results = new ArrayList<List<String>>();
    for (int threads : List.of(1, 8)) {
      config.global().setNumberOfThreads(threads);
      results.add(
          HouseholdVehicleChain.prepare(scenario).household().entrySet().stream()
              .map(car -> car.getKey() + " " + car.getValue().first())
              .toList());
    }
    assertEquals(300, results.getFirst().size());
    assertEquals(results.getFirst(), results.getLast());
  }

  @Test
  public void rejectsUnboundOrDiscontinuousRoutesBeforeInsertion() {
    Plan plan = driver("A", FIRST);
    roundTrip(plan, FIRST, 100, 100, 400);
    NetworkRoute route = (NetworkRoute) ((Leg) plan.getPlanElements().get(1)).getRoute();
    route.setVehicleId(null);
    assertThrows(IllegalStateException.class, () -> HouseholdVehicleChain.prepare(scenario));
    route.setVehicleId(FIRST);
    route.setEndLinkId(HOME);
    assertThrows(IllegalStateException.class, () -> HouseholdVehicleChain.prepare(scenario));
  }

  @Test
  public void rejectsMissingCarNetwork() {
    config.qsim().setMainModes(List.of());
    assertThrows(IllegalStateException.class, () -> run(true));
  }

  @Test
  public void rejectsCarVdfEvenWithSyntheticNetworkEvents() {
    config.addModule(new VDFEngineConfigGroup());
    assertThrows(IllegalStateException.class, () -> run(true));
  }

  @Test
  public void ordinaryNetworkModesKeepTheirTeleportBehavior() {
    config.qsim().setVehicleBehavior(VehicleBehavior.teleport);
    config.qsim().setMainModes(List.of(TransportMode.car, TransportMode.bike));
    roundTrip(driver("A", FIRST), FIRST, 100, 100, 400);
    Id<Vehicle> bike = Id.createVehicleId("bike");
    VehicleType type = VehicleUtils.createVehicleType(Id.create("bike", VehicleType.class));
    type.setNetworkMode(TransportMode.bike);
    scenario.getVehicles().addVehicleType(type);
    Vehicle bicycle = VehicleUtils.createVehicle(bike, type);
    scenario.getVehicles().addVehicle(bicycle);
    VehicleUtils.setInitialLinkId(bicycle, WORK);
    Plan plan = driver("B", SECOND);
    VehicleUtils.insertVehicleIdsIntoAttributes(
        plan.getPerson(), Map.of(TransportMode.car, SECOND, TransportMode.bike, bike));
    ((Activity) plan.getPlanElements().getFirst()).setEndTime(500);
    Leg leg = leg(bike, 500, HOME, GO, WORK);
    leg.setMode(TransportMode.bike);
    plan.addLeg(leg);
    plan.addActivity(factory.createActivityFromLinkId("work", WORK));
    run(true);
    assertEquals(WORK, initiallyParked.get(bike));
    assertEquals(bike, homeEntries().getLast().getVehicleId());
    assertEquals(2, eventsNamed("householdVehicleReady").size());
  }

  @Test
  public void stockWaitLetsEarlyThirdDriverOvertake() {
    earlyThirdDriver();
    run(false);
    assertEquals(List.of("A", "C", "B"), homeDrivers());
  }

  @Test
  public void earlyThirdDriverWaitsForBothPredecessors() {
    earlyThirdDriver();
    run(true);
    assertEquals(List.of("A", "B", "C"), homeDrivers());
    assertTrue(homeEntries().stream().allMatch(event -> event.getVehicleId().equals(FIRST)));
    assertEquals(602, eventsOfType(VehicleLeavesTrafficEvent.class).get(1).getTime(), 0);
    assertEquals(603, homeEntries().get(1).getTime(), 0);
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void returnUsesUpdatedLinkTimesBeforeASecondDriverCanDepart() {
    var plan = driver("A", FIRST);
    roundTrip(plan, FIRST, 100, 100, 400);
    var coordinator = new HouseholdCoordinator(scenario, false, (person, denied, prices) -> {
      throw new AssertionError();
    });
    coordinator.refresh(plan, (link, time, person, vehicle) -> time >= 400 ? 150 : 100);
    assertEquals(300, ((Leg) plan.getPlanElements().get(3)).getTravelTime().seconds(), 0);
    assertEquals(200, ((Leg) plan.getPlanElements().get(1)).getRoute().getTravelTime().seconds(), 0);
  }

  @Test
  public void updatedFractionalReturnDoesNotConflictWithTheSameDriversNextTour() {
    config.plans().setTripDurationHandling(TripDurationHandling.shiftActivityEndTimes);
    household.getVehicleIds().clear();
    household.addVehicleId(FIRST);
    household.getAttributes().putAttribute("householdVehicleCountV1", 1);
    Plan plan = driver("A", FIRST);
    plan.getPerson().getAttributes().putAttribute("hasLicense", "yes");
    plan.getPerson().getAttributes().putAttribute("age", 40);
    plan.getPerson().getAttributes().putAttribute("carAvailability", "some");
    roundTrip(plan, FIRST, 100, 100, 400);
    roundTrip(plan, FIRST, 600, 600, 1000);
    var coordinator = new HouseholdCoordinator(scenario, false, (person, denied, prices) -> {
      throw new AssertionError("One driver can keep the car on consecutive tours");
    });
    coordinator.coordinate();
    plan.setScore(5.0);
    coordinator.refresh(plan, (link, time, person, vehicle) -> 100.125);
    coordinator.notifyBeforeMobsim(new BeforeMobsimEvent(null, 0, false));
    assertEquals(600.25, ((Leg) plan.getPlanElements().get(5)).getDepartureTime().seconds(), 0);
    assertEquals(5.0, plan.getScore(), 0);
  }

  @Test
  public void zeroDurationReturnStaysBeforeTheNextDriversSimultaneousPickup() {
    Plan plan = driver("B", FIRST);
    roundTrip(plan, FIRST, 100, 100, 400);
    var stop = (Activity) plan.getPlanElements().getLast();
    stop.setType("leisure");
    stop.setEndTime(700);
    Leg last = leg(FIRST, 700, HOME, GO, HOME);
    NetworkRoute sameLink = RouteUtils.createLinkNetworkRouteImpl(HOME, HOME);
    sameLink.setVehicleId(FIRST);
    sameLink.setDistance(0);
    sameLink.setTravelTime(0);
    last.setRoute(sameLink);
    last.setTravelTime(0);
    plan.addLeg(last);
    plan.addActivity(factory.createActivityFromLinkId("home", HOME));
    roundTrip(driver("A", SECOND), FIRST, 700, 700, 1200);
    run(true);
    assertEquals(List.of("B", "B", "A"), homeDrivers());
    assertTrue(eventsNamed("householdVehicleUnresolved").isEmpty());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void coordinatorRepairsRouteIdsBeforeAnActualLateHandover() {
    household.getVehicleIds().clear();
    household.addVehicleId(FIRST);
    household.getAttributes().putAttribute("householdVehicleCountV1", 1);
    roundTrip(driver("A", FIRST), FIRST, 100, 100, 400);
    roundTrip(driver("B", SECOND), SECOND, 600, 600, 900);
    for (var person : scenario.getPopulation().getPersons().values()) {
      person.getAttributes().putAttribute("hasLicense", "yes");
      person.getAttributes().putAttribute("age", 40);
      person.getAttributes().putAttribute("carAvailability", "some");
    }
    new HouseholdCoordinator(scenario, false, (person, denied, prices) -> {
      throw new AssertionError("The scheduled handover fits without re-evaluating modes");
    }).coordinate();
    run(true);
    assertEquals(List.of("A", "B"), homeDrivers());
    assertEquals(603, homeEntries().get(1).getTime(), 0);
    assertTrue(homeEntries().stream().allMatch(event -> event.getVehicleId().equals(FIRST)));
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  /**
   * A and B drive at the same time, C drives home from work twice. One car, whose owner is A. The
   * modes are fixed.
   */
  private HouseholdCoordinator unsolvableHousehold() {
    config.addModule(new HouseholdVehicleConfigGroup());
    HouseholdVehicleConfigGroup.get(config).setMaxUnresolvedShare(1);
    VehicleType type = VehicleUtils.createVehicleType(Id.create("default_car", VehicleType.class));
    type.setNetworkMode(TransportMode.car);
    scenario.getVehicles().addVehicleType(type);
    household.getVehicleIds().clear();
    household.addVehicleId(FIRST);
    household.getAttributes().putAttribute("householdVehicleCountV1", 1);
    roundTrip(driver("A", FIRST), FIRST, 100, 100, 700);
    roundTrip(driver("B", FIRST), FIRST, 150, 150, 700);
    Plan apart = driver("C", FIRST);
    ((Activity) apart.getPlanElements().getFirst()).setEndTime(50);
    for (double back : List.of(300.0, 1300.0)) {
      Leg walk = factory.createLeg(TransportMode.walk);
      walk.setRoute(RouteUtils.createGenericRouteImpl(HOME, WORK));
      walk.getRoute().setTravelTime(100);
      walk.setTravelTime(100);
      apart.addLeg(walk);
      Activity work = factory.createActivityFromLinkId("work", WORK);
      work.setEndTime(back);
      apart.addActivity(work);
      apart.addLeg(leg(FIRST, back, WORK, BACK, HOME));
      Activity home = factory.createActivityFromLinkId("home", HOME);
      if (back < 1000) {
        home.setEndTime(1000);
      }
      apart.addActivity(home);
    }
    for (var person : scenario.getPopulation().getPersons().values()) {
      person.getAttributes().putAttribute("hasLicense", "yes");
      person.getAttributes().putAttribute("age", 40);
      person.getAttributes().putAttribute("carAvailability", "some");
    }
    return new HouseholdCoordinator(
        scenario,
        false,
        (person, denied, prices) ->
            new HouseholdDayChoice.Result(
                HouseholdPlanCopy.copyPlan(person.getSelectedPlan(), person), 5));
  }

  private void assertRoutingCarsDrove() {
    var trips = new HashMap<String, List<String>>();
    for (var entry : eventsOfType(VehicleEntersTrafficEvent.class)) {
      assertEquals(entry.getPersonId() + ":routing", entry.getVehicleId().toString());
      trips
          .computeIfAbsent(entry.getPersonId().toString(), person -> new ArrayList<>())
          .add(entry.getLinkId().toString());
    }
    assertEquals(
        Map.of("A", List.of("H", "W"), "B", List.of("H", "W"), "C", List.of("W", "W")), trips);
    assertEquals(6, eventsOfType(VehicleLeavesTrafficEvent.class).size());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
    assertTrue(eventsNamed("householdVehicleReady").isEmpty());
    // Every car starts where its first drive does, and the household car stays out of the traffic.
    assertEquals(
        Map.of(
            Id.createVehicleId("A:routing"),
            HOME,
            Id.createVehicleId("B:routing"),
            HOME,
            Id.createVehicleId("C:routing"),
            WORK),
        initiallyParked);
  }

  @Test
  public void routingCarsOfAnUnresolvedHouseholdDrive() {
    config.qsim().setVehicleBehavior(VehicleBehavior.teleport);
    unsolvableHousehold().coordinate();
    run(true);
    assertRoutingCarsDrove();

    household.getAttributes().removeAttribute("householdCarsUnresolved");
    assertThrows(IllegalStateException.class, () -> HouseholdVehicleChain.prepare(scenario));
  }

  @Test
  public void aRoutingCarThatThePopulationHasPlacedIsUsedAsItIs() {
    config.qsim().setVehicleBehavior(VehicleBehavior.teleport);
    var coordinator = unsolvableHousehold();
    Id<Vehicle> own = Id.createVehicleId("B:car");
    var vehicles = scenario.getVehicles();
    var type = vehicles.getVehicleTypes().get(Id.create("default_car", VehicleType.class));
    vehicles.addVehicle(vehicles.getFactory().createVehicle(own, type));
    Person person = scenario.getPopulation().getPersons().get(Id.createPersonId("B"));
    VehicleUtils.insertVehicleIdsIntoAttributes(person, Map.of(TransportMode.car, own));
    coordinator.coordinate();
    run(true);
    assertEquals(HOME, initiallyParked.get(own));
    assertEquals(
        List.of("A:routing", "B:car", "C:routing"),
        eventsOfType(VehicleEntersTrafficEvent.class).stream()
            .map(event -> event.getVehicleId().toString())
            .distinct()
            .sorted()
            .toList());
    assertEquals(6, eventsOfType(VehicleLeavesTrafficEvent.class).size());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void theRunCreatesTheRoutingCarsOfTheStandalonePassAgain() throws IOException {
    config.qsim().setVehicleBehavior(VehicleBehavior.teleport);
    var coordinator = unsolvableHousehold();
    coordinator.coordinate();
    // The standalone pass hands over its plans only. Vehicles and households are read as before it.
    String file = temporaryFolder.newFile("plans.xml.gz").getAbsolutePath();
    new PopulationWriter(scenario.getPopulation()).write(file);
    for (String name : List.of("A", "B", "C")) {
      scenario.getPopulation().removePerson(Id.createPersonId(name));
      scenario.getVehicles().removeVehicle(Id.createVehicleId(name + ":routing"));
    }
    household.getAttributes().removeAttribute("householdCarsUnresolved");
    new PopulationReader(scenario).readFile(file);
    coordinator.notifyBeforeMobsim(new BeforeMobsimEvent(null, 0, false));
    run(true);
    assertRoutingCarsDrove();

    // The files at the end of the run have the cars and the mark.
    String vehicles = temporaryFolder.newFile("vehicles.xml.gz").getAbsolutePath();
    String households = temporaryFolder.newFile("households.xml.gz").getAbsolutePath();
    new MatsimVehicleWriter(scenario.getVehicles()).writeFile(vehicles);
    new HouseholdsWriterV10(scenario.getHouseholds()).writeFile(households);
    Scenario written = ScenarioUtils.createScenario(ConfigUtils.createConfig());
    new MatsimVehicleReader(written.getVehicles()).readFile(vehicles);
    new HouseholdsReaderV10(written.getHouseholds()).readFile(households);
    assertEquals(
        "default_car",
        written
            .getVehicles()
            .getVehicles()
            .get(Id.createVehicleId("A:routing"))
            .getType()
            .getId()
            .toString());
    assertEquals(
        true,
        written
            .getHouseholds()
            .getHouseholds()
            .get(household.getId())
            .getAttributes()
            .getAttribute("householdCarsUnresolved"));
  }

  /** A leaves the area on W at 100 + driving time and comes back into it on GO, B takes over at home. */
  private void overTheBorder() {
    Plan plan = driver("A", FIRST);
    ((Activity) plan.getPlanElements().getFirst()).setEndTime(100);
    plan.addLeg(leg(FIRST, 100, HOME, GO, WORK));
    Activity exit = factory.createActivityFromLinkId("outside", WORK);
    exit.setEndTime(400);
    plan.addActivity(exit);
    Leg beyond = factory.createLeg("outside");
    beyond.setRoute(RouteUtils.createGenericRouteImpl(WORK, GO));
    beyond.getRoute().setTravelTime(300);
    beyond.setTravelTime(300);
    plan.addLeg(beyond);
    Activity entry = factory.createActivityFromLinkId("outside", GO);
    entry.setEndTime(800);
    plan.addActivity(entry);
    Leg back = leg(FIRST, 800, GO, WORK, HOME);
    ((NetworkRoute) back.getRoute()).setLinkIds(GO, List.of(WORK, BACK), HOME);
    plan.addLeg(back);
    plan.addActivity(factory.createActivityFromLinkId("home", HOME));
    roundTrip(driver("B", SECOND), FIRST, 1200, 1000, 1600);
  }

  @Test
  public void aCarComesBackIntoTheAreaWhereItsDriverDoes() {
    assertComesBack();
  }

  @Test
  public void aCarComesBackIntoTheAreaWhateverTheGlobalVehicleBehavior() {
    config.qsim().setVehicleBehavior(VehicleBehavior.exception);
    assertComesBack();
  }

  private void assertComesBack() {
    overTheBorder();
    run(true);
    assertEquals(Map.of(FIRST, HOME), initiallyParked);
    var entries = eventsOfType(VehicleEntersTrafficEvent.class);
    assertTrue(entries.stream().allMatch(event -> FIRST.equals(event.getVehicleId())));
    assertEquals(
        List.of("A H", "A go", "B H", "B W"),
        entries.stream().map(event -> event.getPersonId() + " " + event.getLinkId()).toList());
    var ready = eventsNamed("householdVehicleReady");
    assertEquals(4, ready.size());
    assertEquals("go", ready.get(1).getAttributes().get("link"));
    assertEquals("0.0", ready.get(1).getAttributes().get("resourceWait"));
    // B asked for the car at 1000 and got it when A was back.
    assertTrue(ready.get(2).getTime() > 1000);
    assertTrue(eventsNamed("householdVehicleUnresolved").isEmpty());
    assertTrue(eventsNamed("householdVehicleOpen").isEmpty());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void aCarThatIsStillOutsideAtTheEndIsReported() {
    config.qsim().setEndTime(700);
    overTheBorder();
    run(true);
    var unresolved = eventsNamed("householdVehicleUnresolved");
    assertEquals("afterHorizon", unresolved.getFirst().getAttributes().get("reason"));
    assertEquals("go", unresolved.getFirst().getAttributes().get("link"));
  }

  /** QSim builds links with lanes by another class, which reports neither departures nor arrivals. */
  private void useLanes() {
    config.qsim().setUseLanes(true);
    var lanes = scenario.getLanes();
    for (var next : Map.of(HOME, GO, WORK, BACK).entrySet()) {
      var link = next.getKey();
      var assignment = lanes.getFactory().createLanesToLinkAssignment(link);
      var stop = Id.create(link + ".stop", Lane.class);
      LanesUtils.createAndAddLane(
          assignment, lanes.getFactory(), Id.create(link + ".ol", Lane.class), 3600, 1000, 0, 1, null, List.of(stop));
      LanesUtils.createAndAddLane(
          assignment, lanes.getFactory(), stop, 3600, 500, 0, 1, List.of(next.getValue()), null);
      lanes.addLanesToLinkAssignment(assignment);
    }
  }

  @Test
  public void carsAreHandedOverOnLinksWithLanesToo() {
    useLanes();
    earlyThirdDriver();
    run(true);
    assertEquals(List.of("A", "B", "C"), homeDrivers());
    assertEquals(6, eventsNamed("householdVehicleReady").size());
    assertTrue(homeEntries().stream().allMatch(event -> event.getVehicleId().equals(FIRST)));
    assertTrue(eventsNamed("householdVehicleUnresolved").isEmpty());
    assertTrue(eventsOfType(PersonStuckEvent.class).isEmpty());
  }

  @Test
  public void severalNetworkThreadsHandTheCarsOverInTheSameOrder() {
    config.qsim().setNumberOfThreads(4);
    earlyThirdDriverWaitsForBothPredecessors();
  }

  @Test
  public void severalNetworkThreadsKeepAStopWithoutDurationBeforeTheNextDriver() {
    // The return ends at the activity home and the next drive of the same person starts in the same second.
    config.qsim().setNumberOfThreads(4);
    zeroDurationReturnStaysBeforeTheNextDriversSimultaneousPickup();
  }

  @Test
  public void severalNetworkThreadsBringACarBackOverTheBorder() {
    config.qsim().setNumberOfThreads(4);
    assertComesBack();
  }

  @Test
  public void aCarComesBackOverTheBorderOnLinksWithLanesToo() {
    useLanes();
    assertComesBack();
  }

  private void switchCars() {
    Plan plan = driver("A", FIRST);
    roundTrip(plan, FIRST, 100, 100, 400);
    roundTrip(plan, SECOND, 700, 700, 1000);
  }

  private void earlyThirdDriver() {
    roundTrip(driver("A", FIRST), FIRST, 100, 100, 400);
    // Activity end times determine actual requests, leg departures determine the reservation order.
    roundTrip(driver("B", SECOND), FIRST, 550, 550, 900);
    roundTrip(driver("C", SECOND), FIRST, 1200, 520, 1600);
  }

  private Plan driver(String name, Id<Vehicle> mappedCar) {
    Person person = factory.createPerson(Id.createPersonId(name));
    household.addMemberId(person.getId());
    scenario.getPopulation().addPerson(person);
    VehicleUtils.insertVehicleIdsIntoAttributes(person, Map.of(TransportMode.car, mappedCar));
    Plan plan = factory.createPlan();
    person.addPlan(plan);
    plan.addActivity(factory.createActivityFromLinkId("home", HOME));
    return plan;
  }

  private void roundTrip(Plan plan, Id<Vehicle> car, double planned, double actual, double back) {
    ((Activity) plan.getPlanElements().getLast()).setEndTime(actual);
    plan.addLeg(leg(car, planned, HOME, GO, WORK));
    Activity work = factory.createActivityFromLinkId("work", WORK);
    work.setEndTime(back);
    plan.addActivity(work);
    plan.addLeg(leg(car, back, WORK, BACK, HOME));
    plan.addActivity(factory.createActivityFromLinkId("home", HOME));
  }

  private Leg leg(Id<Vehicle> car, double planned, Id<Link> from, Id<Link> via, Id<Link> to) {
    NetworkRoute route = RouteUtils.createLinkNetworkRouteImpl(from, List.of(via), to);
    route.setVehicleId(car);
    route.setDistance(2000);
    route.setTravelTime(200);
    Leg leg = factory.createLeg(TransportMode.car);
    leg.setRoute(route);
    leg.setDepartureTime(planned);
    leg.setTravelTime(200);
    return leg;
  }

  private void run(boolean sharing) {
    run(sharing, builder -> {});
  }

  private void run(boolean sharing, Consumer<QSimBuilder> customize) {
    EventsManager manager = EventsUtils.createEventsManager();
    manager.addHandler((BasicEventHandler) events::add);
    QSimBuilder builder = new QSimBuilder(config).useDefaults();
    if (sharing) {
      builder.addOverridingQSimModule(new HouseholdVehicleQSimModule());
      builder.configureQSimComponents(c -> HouseholdVehicleQSimModule.configure(c, config));
    }
    customize.accept(builder);
    QSim qsim = builder.build(scenario, manager);
    qsim.addQueueSimulationListeners(
        (MobsimInitializedListener)
            event -> {
              qsim.getVehicles()
                  .forEach(
                      (id, vehicle) -> {
                        Id<Link> link = vehicle.getCurrentLinkId();
                        QLinkI qLink = (QLinkI) qsim.getNetsimNetwork().getNetsimLink(link);
                        assertSame(vehicle, qLink.getParkedVehicle(id));
                        assertSame(
                            scenario.getVehicles().getVehicles().get(id), vehicle.getVehicle());
                        initiallyParked.put(id, link);
                      });
              assertFalse(initiallyParked.containsKey(IDLE));
            });
    qsim.run();
  }

  private <T extends Event> List<T> eventsOfType(Class<T> type) {
    return events.stream().filter(type::isInstance).map(type::cast).toList();
  }

  private List<Event> eventsNamed(String name) {
    return events.stream().filter(event -> name.equals(event.getEventType())).toList();
  }

  private long stuckCount(String name) {
    return eventsOfType(PersonStuckEvent.class).stream()
        .filter(event -> name.equals(event.getPersonId().toString()))
        .count();
  }

  private List<VehicleEntersTrafficEvent> homeEntries() {
    return eventsOfType(VehicleEntersTrafficEvent.class).stream()
        .filter(event -> HOME.equals(event.getLinkId()))
        .toList();
  }

  private List<String> homeDrivers() {
    return homeEntries().stream().map(event -> event.getPersonId().toString()).toList();
  }
}
