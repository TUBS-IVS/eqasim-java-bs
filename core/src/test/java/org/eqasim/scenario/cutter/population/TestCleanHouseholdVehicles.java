package org.eqasim.scenario.cutter.population;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eqasim.core.scenario.cutter.population.CleanHouseholds;
import org.eqasim.core.scenario.cutter.population.CleanVehicles;
import org.junit.Assert;
import org.junit.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.households.Household;
import org.matsim.households.HouseholdsReaderV10;
import org.matsim.households.HouseholdsWriterV10;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

public class TestCleanHouseholdVehicles {
    @Test
    public void preservesBothHouseholdCarsWhenTheTechnicalOwnerWasCut() throws IOException {
        var scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
        var population = scenario.getPopulation();
        var remaining = population.getFactory().createPerson(Id.createPersonId(2));
        population.addPerson(remaining);
        var passenger = Id.createVehicleId("passenger");
        VehicleUtils.insertVehicleIdsIntoPersonAttributes(remaining, Map.of("car_passenger", passenger));

        var pool = List.of(Id.createVehicleId("car-1"), Id.createVehicleId("car-2"));
        var households = scenario.getHouseholds();
        var home = households.getFactory().createHousehold(Id.create(10, Household.class));
        home.getMemberIds().addAll(List.of(Id.createPersonId(1), remaining.getId()));
        home.getVehicleIds().addAll(pool);
        home.getAttributes().putAttribute("householdVehicleCountV1", 2);
        households.getHouseholds().put(home.getId(), home);
        var removed = households.getFactory().createHousehold(Id.create(11, Household.class));
        removed.getMemberIds().add(Id.createPersonId(3));
        removed.getVehicleIds().add(Id.createVehicleId("outside"));
        households.getHouseholds().put(removed.getId(), removed);

        var vehicles = scenario.getVehicles();
        for (String id : List.of("car-1", "car-2", "passenger", "outside")) {
            var type = vehicles.getFactory().createVehicleType(Id.create("type-" + id, VehicleType.class));
            vehicles.addVehicleType(type);
            vehicles.addVehicle(vehicles.getFactory().createVehicle(Id.createVehicleId(id), type));
        }
        new CleanHouseholds(population).run(households);
        new CleanVehicles(population, households).run(vehicles);
        Assert.assertEquals(Set.of(passenger, pool.get(0), pool.get(1)), vehicles.getVehicles().keySet());

        var file = Files.createTempFile("households", ".xml.gz");
        try {
            new HouseholdsWriterV10(households).writeFile(file.toString());
            var reloaded = ScenarioUtils.createScenario(ConfigUtils.createConfig()).getHouseholds();
            new HouseholdsReaderV10(reloaded).readFile(file.toString());
            Assert.assertEquals(Set.of(home.getId()), reloaded.getHouseholds().keySet());
            Assert.assertEquals(pool, reloaded.getHouseholds().get(home.getId()).getVehicleIds());
            Assert.assertEquals(2, reloaded.getHouseholds().get(home.getId()).getAttributes()
                    .getAttribute("householdVehicleCountV1"));
            for (var id : pool) {
                Assert.assertEquals("type-" + id, vehicles.getVehicles().get(id).getType().getId().toString());
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
