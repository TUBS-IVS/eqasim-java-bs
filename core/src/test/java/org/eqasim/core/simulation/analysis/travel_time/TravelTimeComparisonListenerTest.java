package org.eqasim.core.simulation.analysis.travel_time;

import static org.junit.Assert.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.events.PersonArrivalEvent;
import org.matsim.api.core.v01.events.PersonDepartureEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.Population;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.controler.events.IterationEndsEvent;
import org.matsim.core.controler.events.IterationStartsEvent;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.utils.timing.TimeInterpretation;

/** Planned and driven times of the same car leg belong together, also with walks to and from the car (eqasim-bs#772). */
public class TravelTimeComparisonListenerTest {
	private static final Id<Person> PERSON = Id.createPersonId("p");
	private static final Id<Link> LINK = Id.createLinkId("l");

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private static void addLeg(Plan plan, String mode, double travelTime) {
		Leg leg = PopulationUtils.createAndAddLeg(plan, mode);
		leg.setTravelTime(travelTime);
	}

	private static void addActivity(Plan plan, String type, double endTime) {
		Activity activity = PopulationUtils.createAndAddActivityFromLinkId(plan, type, LINK);
		if (endTime >= 0.0) {
			activity.setEndTime(endTime);
		} else {
			activity.setMaximumDuration(0.0);
		}
	}

	/** A trip by car as eqasim routes it: a walk to the car, the drive and a walk from the car. */
	private static void addCarTrip(Plan plan, double driveTime) {
		addLeg(plan, "walk", 60.0);
		addActivity(plan, "car interaction", -1.0);
		addLeg(plan, "car", driveTime);
		addActivity(plan, "car interaction", -1.0);
		addLeg(plan, "walk", 60.0);
	}

	private List<String> run(double[]... drives) throws Exception {
		Config config = ConfigUtils.createConfig();
		Population population = PopulationUtils.createPopulation(config);
		Person person = population.getFactory().createPerson(PERSON);
		population.addPerson(person);
		Plan plan = PopulationUtils.createPlan(person);
		person.addPlan(plan);
		addActivity(plan, "home", 28800.0);
		addCarTrip(plan, 600.0);
		addActivity(plan, "work", 57600.0);
		addCarTrip(plan, 900.0);
		addActivity(plan, "shop", 61200.0);
		addCarTrip(plan, 300.0);
		PopulationUtils.createAndAddActivityFromLinkId(plan, "home", LINK);

		Path output = folder.newFolder().toPath().resolve("output");
		var hierarchy = new OutputDirectoryHierarchy(output.toString(), OverwriteFileSetting.deleteDirectoryIfExists,
				CompressionType.none);
		hierarchy.createIterationDirectory(0);
		var listener = new TravelTimeComparisonListener(population, TimeInterpretation.create(config), hierarchy,
				EventsUtils.createEventsManager(), 1, 1, Set.of("car"));
		listener.notifyIterationStarts(new IterationStartsEvent(null, 0, true));
		for (double[] drive : drives) {
			listener.handleEvent(new PersonDepartureEvent(drive[0], PERSON, LINK, "car", "car"));
			if (drive.length > 1) {
				listener.handleEvent(new PersonArrivalEvent(drive[1], PERSON, LINK, "car"));
			}
		}
		listener.notifyIterationEnds(new IterationEndsEvent(null, 0, true));
		details = Files.readAllLines(Path.of(hierarchy.getIterationFilename(0, TravelTimeComparisonListener.DETAILED_OUTPUT_NAME)));
		return Files.readAllLines(output.resolve(TravelTimeComparisonListener.CAR_OUTPUT_NAME));
	}

	private List<String> details;

	@Test
	public void everyDriveIsComparedWithItsOwnLeg() throws Exception {
		List<String> summary = run(new double[] { 28860.0, 29560.0 }, new double[] { 57660.0, 58760.0 },
				new double[] { 61260.0, 61660.0 });

		// planned minus driven: 600 - 700, 900 - 1100 and 300 - 400 seconds
		String[] row = summary.get(1).split(";");
		assertEquals("3", row[1]);
		assertEquals(-400.0 / 3.0, Double.parseDouble(row[2]), 1e-9);
		assertEquals(4, details.size());
		for (int i = 0; i < 3; i++) {
			String[] detail = details.get(i + 1).split(";");
			assertEquals(new double[] { 700.0, 1100.0, 400.0 }[i], Double.parseDouble(detail[6]), 1e-9);
			assertEquals(new double[] { 600.0, 900.0, 300.0 }[i], Double.parseDouble(detail[4]), 1e-9);
		}
	}

	@Test
	public void aDriveWithoutAnArrivalStaysInTheDetailsAndOutOfTheSummary() throws Exception {
		List<String> summary = run(new double[] { 28860.0, 29560.0 }, new double[] { 57660.0 });

		String[] row = summary.get(1).split(";");
		assertEquals("1", row[1]);
		assertEquals(-100.0, Double.parseDouble(row[2]), 1e-9);
		assertEquals(4, details.size());
		assertEquals("NaN", details.get(2).split(";")[6]);
		assertEquals("NaN", details.get(3).split(";")[6]);
	}
}
