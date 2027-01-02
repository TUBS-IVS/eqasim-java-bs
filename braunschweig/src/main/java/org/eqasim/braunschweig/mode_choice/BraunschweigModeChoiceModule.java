package org.eqasim.braunschweig.mode_choice;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eqasim.core.components.config.EqasimConfigGroup;
import org.eqasim.core.simulation.mode_choice.AbstractEqasimExtension;
import org.eqasim.core.simulation.mode_choice.ParameterDefinition;
import org.eqasim.core.simulation.mode_choice.parameters.ModeParameters;
import org.eqasim.core.simulation.mode_choice.tour_finder.ActivityTourFinderWithExcludedActivities;
import org.eqasim.core.simulation.mode_choice.utilities.estimators.BikeUtilityEstimator;
import org.eqasim.braunschweig.fares.zonal.DayTicketCapAdjustment;
import org.eqasim.braunschweig.fares.zonal.DayTicketCapTourEstimator;
import org.eqasim.braunschweig.fares.zonal.LongDistanceSurchargeContext;
import org.eqasim.braunschweig.fares.zonal.VrbFareConfigGroup;
import org.eqasim.braunschweig.fares.zonal.VrbFareModule;
import org.eqasim.braunschweig.fares.zonal.VrbZoneFareCostModel;
import org.eqasim.braunschweig.household.HouseholdCarTripConstraint;
import org.eqasim.braunschweig.household.HouseholdDayChoice;
import org.eqasim.braunschweig.mode_choice.constraints.BorderTourVehicleConstraint;
import org.eqasim.braunschweig.mode_choice.constraints.BorderTourVehicleSummaryListener;
import org.eqasim.braunschweig.mode_choice.constraints.SameFacilityLeisureTripConstraint;
import org.eqasim.braunschweig.mode_choice.constraints.LeisureTripRuleSummaryListener;
import org.eqasim.braunschweig.mode_choice.constraints.StrollTripConstraint;
import org.eqasim.braunschweig.mode_choice.costs.BraunschweigCarCostModel;
import org.eqasim.braunschweig.mode_choice.costs.BraunschweigPtCostModel;
import org.eqasim.braunschweig.mode_choice.costs.DrivingCost;
import org.eqasim.braunschweig.mode_choice.costs.DrivingCostConfigGroup;
import org.eqasim.braunschweig.mode_choice.costs.DrivingCostPopulationCheck;
import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigCostParameters;
import org.eqasim.braunschweig.mode_choice.parameters.BraunschweigModeParameters;
import org.eqasim.braunschweig.mode_choice.utilities.estimators.BraunschweigBicycleUtilityEstimator;
import org.eqasim.braunschweig.mode_choice.utilities.estimators.BraunschweigCarPassengerUtilityEstimator;
import org.eqasim.braunschweig.mode_choice.utilities.estimators.BraunschweigCarUtilityEstimator;
import org.eqasim.braunschweig.mode_choice.utilities.estimators.BraunschweigPtUtilityEstimator;
import org.eqasim.braunschweig.mode_choice.utilities.estimators.FreightTruckUtilityEstimator;
import org.eqasim.braunschweig.mode_choice.utilities.estimators.VrbZoneFarePtUtilityEstimator;
import org.eqasim.braunschweig.mode_choice.utilities.predictors.BraunschweigCarPassengerPredictor;
import org.eqasim.braunschweig.mode_choice.utilities.predictors.BraunschweigPersonPredictor;
import org.eqasim.braunschweig.mode_choice.utilities.predictors.BraunschweigPtPredictor;
import org.eqasim.braunschweig.parking.ParkingConfigGroup;
import org.eqasim.braunschweig.parking.ParkingModule;
import org.eqasim.braunschweig.parking.ParkingSearchTime;
import org.eqasim.braunschweig.parking.ZoneParkingCarCostModel;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contribs.discrete_mode_choice.components.tour_finder.ActivityTourFinder;
import org.matsim.contribs.discrete_mode_choice.components.utils.home_finder.HomeFinder;
import org.matsim.contribs.discrete_mode_choice.modules.config.ActivityTourFinderConfigGroup;
import org.matsim.contribs.discrete_mode_choice.modules.config.DiscreteModeChoiceConfigGroup;
import org.matsim.core.config.CommandLine;
import org.matsim.core.config.CommandLine.ConfigurationException;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;

import ch.sbb.matsim.routing.pt.raptor.DefaultRaptorStopFinder;
import ch.sbb.matsim.routing.pt.raptor.RaptorInVehicleCostCalculator;
import ch.sbb.matsim.routing.pt.raptor.RaptorStopFinder;
import com.google.inject.Provides;
import com.google.inject.Singleton;

public class BraunschweigModeChoiceModule extends AbstractEqasimExtension {
	private static final Logger LOG = LogManager.getLogger(BraunschweigModeChoiceModule.class);

	private final CommandLine commandLine;

	public static final String MODE_AVAILABILITY_NAME = "BraunschweigModeAvailability";

	public static final String CAR_COST_MODEL_NAME = "BraunschweigCarCostModel";
	public static final String PT_COST_MODEL_NAME = "MunichPtCostModel";

	public static final String CAR_ESTIMATOR_NAME = "BraunschweigCarUtilityEstimator";
	public static final String CAR_PASSENGER_ESTIMATOR_NAME = "BraunschweigCarPassengerUtilityEstimator";
	public static final String BICYCLE_ESTIMATOR_NAME = "BraunschweigBicycleUtilityEstimator";
	public static final String PT_ESTIMATOR_NAME = "BraunschweigPtUtilityEstimator";
	public static final String FREIGHT_TRUCK_ESTIMATOR_NAME = "FreightTruckEstimator";

	static public final String CAR_PASSENGER = "car_passenger";
	static public final String BICYCLE = "bicycle";

	public static final String ISOLATED_OUTSIDE_TOUR_FINDER_NAME = "IsolatedOutsideTrips";

	/**
	 * Vehicle rule for border tours (eqasim-bs#678): pairs with {@link #ISOLATED_OUTSIDE_TOUR_FINDER_NAME}. Always
	 * bound; nothing changes until a config selects the name as a tour constraint.
	 */
	public static final String BORDER_TOUR_VEHICLE_CONSTRAINT_NAME = "BorderTourVehicleContinuity";

	/**
	 * Rule for same-facility leisure trips (eqasim-bs#679): only walk or bicycle. Always bound; nothing changes until a
	 * config selects the name as a trip constraint.
	 */
	public static final String SAME_FACILITY_LEISURE_TRIP_CONSTRAINT_NAME = "SameFacilityLeisureNonMotorised";

	/**
	 * Rule for trips into a stroll activity (eqasim-bs#679): only walk or bicycle. Always bound; nothing changes until a
	 * config selects the name as a trip constraint.
	 */
	public static final String STROLL_TRIP_CONSTRAINT_NAME = "StrollNonMotorised";

	/** Selected via FromTripBased for household comparisons. Ordinary choices have no denied trips. */
	public static final String HOUSEHOLD_CAR_TRIP_CONSTRAINT_NAME = "HouseholdCar";

	/** The activity tour finder types the border tour constraint assumes (its fixed home and outside types). */
	static final Set<String> BORDER_TOUR_ACTIVITY_TYPES = Set.of("home", "outside");

	/** VRB zone fare model (ADR-0133): bound only when the vrbFare config module is enabled. */
	public static final String VRB_FARE_PT_COST_MODEL_NAME = "VrbZoneFareCostModel";
	public static final String VRB_FARE_PT_ESTIMATOR_NAME = "VrbZoneFarePtUtilityEstimator";
	public static final String DAY_TICKET_CAP_TOUR_ESTIMATOR_NAME = "DayTicketCapTourEstimator";

	/**
	 * Zone-based parking costs (design "parking cost zones", eqasim-bs issue #436): bound only when the
	 * braunschweigParking config module is enabled.
	 */
	public static final String ZONE_PARKING_CAR_COST_MODEL_NAME = "ZoneParkingCarCostModel";

	public BraunschweigModeChoiceModule(CommandLine commandLine) {
		this.commandLine = commandLine;
	}

	@Override
	protected void installEqasimExtension() {
		bindModeAvailability(MODE_AVAILABILITY_NAME).to(BraunschweigModeAvailability.class);

		bind(BraunschweigPersonPredictor.class);
		bind(BraunschweigCarPassengerPredictor.class);
		bind(BraunschweigPtPredictor.class);

		bindCostModel(CAR_COST_MODEL_NAME).to(BraunschweigCarCostModel.class);
		bindCostModel(PT_COST_MODEL_NAME).to(BraunschweigPtCostModel.class);

		bindUtilityEstimator(CAR_ESTIMATOR_NAME).to(BraunschweigCarUtilityEstimator.class);
		bindUtilityEstimator(BICYCLE_ESTIMATOR_NAME).to(BraunschweigBicycleUtilityEstimator.class);
		bindUtilityEstimator(CAR_PASSENGER_ESTIMATOR_NAME).to(BraunschweigCarPassengerUtilityEstimator.class);
		bindUtilityEstimator(PT_ESTIMATOR_NAME).to(BraunschweigPtUtilityEstimator.class);
		bindUtilityEstimator(FREIGHT_TRUCK_ESTIMATOR_NAME).to(FreightTruckUtilityEstimator.class);

		// The legacy names above stay bound; BraunschweigConfigurator switches the pt cost model and
		// estimator names to the VRB zone fare ones only when the vrbFare module is enabled.
		VrbFareConfigGroup vrbFare = VrbFareConfigGroup.active(getConfig());
		if (vrbFare != null) {
			bindCostModel(VRB_FARE_PT_COST_MODEL_NAME).to(VrbZoneFareCostModel.class);
			bindUtilityEstimator(VRB_FARE_PT_ESTIMATOR_NAME).to(VrbZoneFarePtUtilityEstimator.class);
			bindTourEstimator(DAY_TICKET_CAP_TOUR_ESTIMATOR_NAME).to(DayTicketCapTourEstimator.class);
			bind(DayTicketCapAdjustment.class).to(VrbZoneFarePtUtilityEstimator.class);
			install(new VrbFareModule());
			// Overrides SwissRailRaptorModule's default in-vehicle cost: this module is added after it.
			if (vrbFare.isLongDistanceRoutingSurchargeEnabled()) {
				bind(LongDistanceSurchargeContext.class).in(Singleton.class);
				bind(DefaultRaptorStopFinder.class);
				bind(RaptorStopFinder.class).toProvider(VrbLongDistanceStopFinderProvider.class).in(Singleton.class);
				bind(RaptorInVehicleCostCalculator.class).toProvider(VrbLongDistanceRoutingCostProvider.class)
						.in(Singleton.class);
			}
		}

		// Likewise the legacy car cost model stays bound; BraunschweigConfigurator switches the car cost model
		// name to the zone parking one only when the braunschweigParking module is enabled. Estimators stay.
		if (ParkingConfigGroup.active(getConfig()) != null) {
			bindCostModel(ZONE_PARKING_CAR_COST_MODEL_NAME).to(ZoneParkingCarCostModel.class);
			install(new ParkingModule());
		} else {
			// The car utility estimator takes the parking search time (lever 4); without the module it is the neutral one
			// (factor 0, no minutes), so the utility is the one of version 1 and no tariff model is needed.
			bind(ParkingSearchTime.class).toInstance(ParkingSearchTime.none());
		}

		// Both car cost models take DrivingCost in either case; only the check of the persons' costs is optional.
		bind(DrivingCost.class).in(Singleton.class);
		if (DrivingCostConfigGroup.active(getConfig()) != null) {
			addControlerListenerBinding().to(DrivingCostPopulationCheck.class);
		}

		bind(ModeParameters.class).to(BraunschweigModeParameters.class);

		bindTourFinder(ISOLATED_OUTSIDE_TOUR_FINDER_NAME).to(ActivityTourFinderWithExcludedActivities.class);
		bindTourConstraintFactory(BORDER_TOUR_VEHICLE_CONSTRAINT_NAME).to(BorderTourVehicleConstraint.Factory.class);
		// Logs the final relaxed-leg rate at the end of a MATSim run; silent when the constraint saw no vehicle leg.
		addControlerListenerBinding().to(BorderTourVehicleSummaryListener.class);

		// One shared factory: its counters are filled by all mode choice threads and read by the summary listener.
		bind(SameFacilityLeisureTripConstraint.Factory.class).in(Singleton.class);
		bindTripConstraintFactory(SAME_FACILITY_LEISURE_TRIP_CONSTRAINT_NAME)
				.to(SameFacilityLeisureTripConstraint.Factory.class);
		// Logs the final applied-trip count at the end of a MATSim run; silent when the constraint created nothing.
		addControlerListenerBinding().to(LeisureTripRuleSummaryListener.class);

		// Same pattern for trips into a stroll activity; its summary is logged by the listener above.
		bind(StrollTripConstraint.Factory.class).in(Singleton.class);
		bindTripConstraintFactory(STROLL_TRIP_CONSTRAINT_NAME).to(StrollTripConstraint.Factory.class);

		bindTripConstraintFactory(HOUSEHOLD_CAR_TRIP_CONSTRAINT_NAME).to(HouseholdCarTripConstraint.Factory.class);
		bind(HouseholdDayChoice.class); // Unscoped, like the underlying DMC model.
	}

	/**
	 * The mode parameters of the run: the defaults, the parameter file, the command line and then, with an enabled
	 * braunschweigDrivingCosts module, its {@code carConstantShift_u} added to {@code car.alpha_u}. A relative path of
	 * the parameter file refers to the directory of the config, so the file can travel with the scenario.
	 */
	@Provides
	@Singleton
	public BraunschweigModeParameters provideModeChoiceParameters(EqasimConfigGroup config, Config matsimConfig)
			throws IOException, ConfigurationException {
		BraunschweigModeParameters parameters = BraunschweigModeParameters.buildDefault();

		if (config.getModeParametersPath() != null) {
			ParameterDefinition.applyFile(resolve(config.getModeParametersPath(), matsimConfig), parameters);
		}

		ParameterDefinition.applyCommandLine("mode-choice-parameter", commandLine, parameters);

		DrivingCostConfigGroup drivingCosts = DrivingCostConfigGroup.active(matsimConfig);
		if (drivingCosts != null) {
			double before_u = parameters.car.alpha_u;
			parameters.car.alpha_u += drivingCosts.getCarConstantShift_u();
			LOG.info("[driving cost] car.alpha_u {} -> {} ({}.carConstantShift_u {})", before_u, parameters.car.alpha_u,
					DrivingCostConfigGroup.GROUP_NAME, drivingCosts.getCarConstantShift_u());
		}
		return parameters;
	}

	/** A path relative to the config file, like every other MATSim input path; absolute paths stay. */
	private static File resolve(String path, Config config) {
		try {
			return new File(ConfigGroup.getInputFileURL(config.getContext(), path).toURI());
		} catch (URISyntaxException error) {
			throw new IllegalArgumentException("cannot resolve the parameter file " + path, error);
		}
	}

	@Provides
	@Singleton
	public BraunschweigCostParameters provideCostParameters(EqasimConfigGroup config) {
		BraunschweigCostParameters parameters = BraunschweigCostParameters.buildDefault();

		if (config.getCostParametersPath() != null) {
			ParameterDefinition.applyFile(new File(config.getCostParametersPath()), parameters);
		}

		ParameterDefinition.applyCommandLine("cost-parameter", commandLine, parameters);
		return parameters;
	}

	@Provides
	@Singleton
	public ActivityTourFinderWithExcludedActivities provideActivityTourFinderWithExcludedActivities(
			DiscreteModeChoiceConfigGroup dmcConfig) {
		ActivityTourFinderConfigGroup config = dmcConfig.getActivityTourFinderConfigGroup();
		return new ActivityTourFinderWithExcludedActivities(List.of("outside"),
				new ActivityTourFinder(config.getActivityTypes()));
	}

	/**
	 * Same restricted modes and home finder as the contrib's stock {@code VehicleTourConstraint.Factory}. When the
	 * constraint is selected among the tour constraints, the activity tour finder must work on exactly the activity
	 * types {@code home} and {@code outside}: the constraint cuts border tours at those fixed types and would
	 * otherwise judge different tours than the tour finder builds. Configs that do not select the constraint are not
	 * checked. When {@link #SAME_FACILITY_LEISURE_TRIP_CONSTRAINT_NAME} is a selected trip constraint, the border rule
	 * leaves the trips it catches to that rule (eqasim-bs#679, see {@link BorderTourVehicleConstraint}).
	 */
	@Provides
	@Singleton
	public BorderTourVehicleConstraint.Factory provideBorderTourVehicleConstraintFactory(
			DiscreteModeChoiceConfigGroup dmcConfig, HomeFinder homeFinder) {
		if (dmcConfig.getTourConstraints().contains(BORDER_TOUR_VEHICLE_CONSTRAINT_NAME)) {
			Collection<String> activityTypes = dmcConfig.getActivityTourFinderConfigGroup().getActivityTypes();

			if (!new HashSet<>(activityTypes).equals(BORDER_TOUR_ACTIVITY_TYPES)) {
				throw new IllegalStateException(String.format(
						"Tour constraint %s requires the activity tour finder types %s, but the config has %s",
						BORDER_TOUR_VEHICLE_CONSTRAINT_NAME, BORDER_TOUR_ACTIVITY_TYPES, activityTypes));
			}
		}

		boolean sameFacilityLeisureExemption = dmcConfig.getTripConstraints()
				.contains(SAME_FACILITY_LEISURE_TRIP_CONSTRAINT_NAME);

		return new BorderTourVehicleConstraint.Factory(dmcConfig.getVehicleTourConstraintConfig().getRestrictedModes(),
				homeFinder, sameFacilityLeisureExemption);
	}
}
