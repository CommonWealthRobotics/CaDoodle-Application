package com.commonwealthrobotics.robot;

import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.Priority;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Feature rows and badges shared by robot summaries and option previews. */
final class RobotFeaturesView {
	private RobotFeaturesView() {
	}

	enum Feature {
		SERVOS("servoChannels", ControllerFeatures::getServoChannels), VEX_MOTORS("vexV5Motors",
				ControllerFeatures::getVexV5Motors), HIWONDER("hiwonderBus",
						ControllerFeatures::getHiwonderBus), DYNAMIXEL("dynamixelBus",
								ControllerFeatures::getDynamixelBus), STEPPERS("steppers",
										ControllerFeatures::getSteppers), MOTORS("motorChannels",
												ControllerFeatures::getMotorChannels), ANALOG("analogSensorChannels",
														ControllerFeatures::getAnalogSensorChannels), CAMERAS("cameras",
																ControllerFeatures::getCameras), DIGITAL(
																		"digitalSensorChannels",
																		ControllerFeatures::getDigitalSensorChannels), INERTIAL(
																				"inertialSensors",
																				ControllerFeatures::getInertialSensors), DISTANCE(
																						"distanceSensors",
																						ControllerFeatures::getDistanceSensors), POINT_CLOUD(
																								"pointCloudSensors",
																								ControllerFeatures::getPointCloudSensors), VOLTAGE(
																										"voltages",
																										f -> f.getBatteryVoltage()
																												.size()), PEAK_POWER(
																														"batteryPeakWatt",
																														ControllerFeatures::getBatteryPeakWatts,
																														"robot.unit.power"), CAPACITY(
																																"batteryWattHour",
																																ControllerFeatures::getBatteryWattHours,
																																"robot.unit.energy");

		final String cssName;
		private final ToDoubleFunction<ControllerFeatures> value;
		private final String unit;

		Feature(String cssName, ToDoubleFunction<ControllerFeatures> value) {
			this(cssName, value, "");
		}

		Feature(String cssName, ToDoubleFunction<ControllerFeatures> value, String unit) {
			this.cssName = cssName;
			this.value = value;
			this.unit = unit;
		}

		String label() {
			return RobotText.text("robot.feature." + cssName);
		}

		boolean isPower() {
			return this == PEAK_POWER || this == CAPACITY;
		}

		boolean isPresent(ControllerFeatures features) {
			return value.applyAsDouble(features) != 0;
		}

		boolean isFullyConsumed(ControllerFeatures provided, ControllerFeatures consumed) {
			return this != VOLTAGE && value.applyAsDouble(provided) > 0
					&& value.applyAsDouble(consumed) >= value.applyAsDouble(provided);
		}

		boolean isSatisfied(ControllerFeatures available, ControllerFeatures required) {
			if (this == VOLTAGE) {
				return available.checkVoltage(required);
			}
			return value.applyAsDouble(available) >= value.applyAsDouble(required);
		}

		String amount(ControllerFeatures features) {
			if (this == VOLTAGE)
				return features.getBatteryVoltage().stream().map(v -> RobotText.number(v, 1))
						.collect(Collectors.joining(" / ")) + " " + RobotText.text("robot.unit.voltage");
			if (isPower())
				return RobotText.number(value.applyAsDouble(features), 2) + " " + RobotText.text(unit);
			return RobotText.number(value.applyAsDouble(features), 0);
		}
	}

	static ControllerFeatures orEmpty(ControllerFeatures features) {
		return features == null ? new ControllerFeatures() : features;
	}

	static boolean canAdd(ControllerFeatures available, ControllerFeatures required) {
		return available.checkHardware(orEmpty(required));
	}

	static void render(ControllerFeatures provided, ControllerFeatures consumed, ControllerFeatures available,
			VBox provideBox, VBox consumeBox) {
		render(provided, consumed, available, provideBox, consumeBox, available.checkVoltage(orEmpty(consumed)));
	}

	static void renderSummary(ControllerFeatures provided, List<ControllerFeatures> requirements, GridPane comparison) {
		ControllerFeatures consumed = new ControllerFeatures();
		ControllerFeatures has = orEmpty(provided);
		boolean voltagesSupported = true;
		for (ControllerFeatures required : requirements) {
			consumed.add(required);
			voltagesSupported &= has.checkVoltage(orEmpty(required));
		}
		comparison.getChildren().clear();
		comparison.getColumnConstraints().clear();
		comparison.setMinWidth(0);
		comparison.setHgap(12);
		comparison.setVgap(6);
		for (int i = 0; i < 2; i++) {
			ColumnConstraints column = new ColumnConstraints();
			column.setMinWidth(0);
			column.setHgrow(Priority.ALWAYS);
			comparison.getColumnConstraints().add(column);
		}
		comparison.add(new Label(RobotText.text("mainwindow.provides")), 0, 0);
		comparison.add(new Label(RobotText.text("mainwindow.consumes")), 1, 0);
		int index = 1;
		for (Feature feature : Feature.values()) {
			boolean supplied = feature.isPresent(has);
			boolean required = feature.isPresent(consumed);
			if (!supplied && !required)
				continue;
			boolean shortfall = feature == Feature.VOLTAGE ? !voltagesSupported : !feature.isSatisfied(has, consumed);
			Node providedCell = supplied
					? row(feature, has, false, false, "robot.feature.provided")
					: blankCell(feature);
			if (feature.isFullyConsumed(has, consumed))
				providedCell.getStyleClass().add("robot-feature-fully-consumed");
			Node consumedCell = required
					? row(feature, consumed, shortfall && !feature.isPower(), shortfall && feature.isPower(),
							"robot.feature.consumed")
					: blankCell(feature);
			if (feature == Feature.CAPACITY && has.getBatteryWattHours() > 0)
				consumedCell = runtimeRow(has, consumed);
			comparison.add(providedCell, 0, index);
			comparison.add(consumedCell, 1, index);
			index++;
		}
		comparison.setVisible(index > 1);
		comparison.setManaged(comparison.isVisible());
	}

	private static Node runtimeRow(ControllerFeatures provided, ControllerFeatures consumed) {
		double peakWatts = consumed.getBatteryPeakWatts();
		String value = peakWatts > 0
				? RobotText.number(provided.getBatteryWattHours() / peakWatts, 2) + " "
						+ RobotText.text("robot.unit.hours")
				: RobotText.text("robot.runtime.noLoad");
		Label amount = wrappingLabel(value);
		Label name = wrappingLabel(RobotText.text("robot.feature.estimatedRuntime"));
		HBox row = new HBox(6, icon(Feature.CAPACITY, false), amount, name);
		row.setMinWidth(0);
		HBox.setHgrow(name, Priority.ALWAYS);
		row.setAlignment(Pos.CENTER_LEFT);
		row.getStyleClass().addAll("robot-feature-row", "robot-estimated-runtime");
		row.setUserData(Feature.CAPACITY);
		String description = RobotText.text("robot.runtime.description", value);
		row.setAccessibleText(description);
		Tooltip.install(row, new Tooltip(description));
		return row;
	}

	private static Region blankCell(Feature feature) {
		Region blank = new Region();
		blank.setUserData(feature);
		blank.getStyleClass().add("robot-feature-placeholder");
		blank.setMouseTransparent(true);
		return blank;
	}

	private static void render(ControllerFeatures provided, ControllerFeatures consumed, ControllerFeatures available,
			VBox provideBox, VBox consumeBox, boolean voltagesSupported) {
		provideBox.getChildren().clear();
		consumeBox.getChildren().clear();
		ControllerFeatures has = orEmpty(provided);
		ControllerFeatures needs = orEmpty(consumed);
		for (Feature feature : Feature.values()) {
			if (feature.isPresent(has))
				provideBox.getChildren().add(row(feature, has, false, false, "robot.feature.provided"));
			if (feature.isPresent(needs)) {
				boolean shortfall = feature == Feature.VOLTAGE
						? !voltagesSupported
						: !feature.isSatisfied(available, needs);
				consumeBox.getChildren().add(row(feature, needs, shortfall && !feature.isPower(),
						shortfall && feature.isPower(), "robot.feature.consumed"));
			}
		}
		provideBox.setVisible(!provideBox.getChildren().isEmpty());
		provideBox.setManaged(provideBox.isVisible());
		consumeBox.setVisible(!consumeBox.getChildren().isEmpty());
		consumeBox.setManaged(consumeBox.isVisible());
	}

	static FlowPane badges(ControllerFeatures provided, ControllerFeatures consumed, ControllerFeatures available) {
		FlowPane badges = new FlowPane(4, 3);
		badges.setPrefWrapLength(100);
		badges.getStyleClass().add("robot-feature-badges");
		ControllerFeatures needs = orEmpty(consumed);
		ControllerFeatures has = orEmpty(provided);
		for (Feature feature : Feature.values()) {
			if (feature.isPresent(needs)) {
				boolean shortfall = !feature.isSatisfied(available, needs);
				badges.getChildren().add(badge(feature, needs, shortfall && !feature.isPower(),
						shortfall && feature.isPower(), "robot.feature.consumed"));
			} else if (feature.isPresent(has)) {
				badges.getChildren().add(badge(feature, has, false, false, "robot.feature.provided"));
			}
		}
		return badges;
	}

	enum PlacementStatus {
		READY, POWER_WARNING, HARDWARE_UNAVAILABLE
	}

	static Label placementWarning(ControllerFeatures available, ControllerFeatures consumed) {
		ControllerFeatures needs = orEmpty(consumed);
		return placementWarning(available, needs, available.checkHardware(needs));
	}

	static Label summaryWarning(ControllerFeatures available, List<ControllerFeatures> requirements) {
		ControllerFeatures consumed = new ControllerFeatures();
		boolean hardwareSupported = true;
		for (ControllerFeatures required : requirements) {
			consumed.add(required);
			hardwareSupported &= available.checkHardware(orEmpty(required));
		}
		return placementWarning(available, consumed, hardwareSupported && available.checkHardware(consumed));
	}

	private static Label placementWarning(ControllerFeatures available, ControllerFeatures needs,
			boolean hardwareSupported) {
		PlacementStatus status = !hardwareSupported
				? PlacementStatus.HARDWARE_UNAVAILABLE
				: !available.checkPower(needs) ? PlacementStatus.POWER_WARNING : PlacementStatus.READY;
		String message;
		switch (status) {
			case HARDWARE_UNAVAILABLE :
				message = RobotText.text("robot.placement.blocked");
				break;
			case POWER_WARNING :
				message = RobotText.text("robot.placement.powerWarning");
				break;
			case READY :
				message = "";
				break;
			default :
				throw new AssertionError(status);
		}
		Label warning = new Label(message);
		warning.setUserData(status);
		warning.getStyleClass().addAll("robot-feature-warning", "robot-placement-status");
		warning.setWrapText(true);
		warning.setMinHeight(Region.USE_PREF_SIZE);
		warning.setPrefWidth(220);
		warning.setMaxWidth(220);
		if (status == PlacementStatus.HARDWARE_UNAVAILABLE) {
			Region cross = new Region();
			cross.getStyleClass().add("robot-feature-unavailable-mark");
			cross.setAccessibleText(RobotText.text("robot.feature.unavailable"));
			warning.setGraphic(cross);
		} else {
			warning.setGraphic(icon(Feature.PEAK_POWER, false));
		}
		warning.setVisible(status != PlacementStatus.READY);
		warning.setManaged(status != PlacementStatus.READY);
		return warning;
	}

	private static Node row(Feature feature, ControllerFeatures values, boolean unavailable, boolean warning,
			String role) {
		Label name = wrappingLabel(feature.label());
		Label amount = wrappingLabel(feature.amount(values));
		HBox row = new HBox(6, icon(feature, unavailable), amount, name);
		row.setMinWidth(0);
		HBox.setHgrow(name, Priority.ALWAYS);
		row.setAlignment(Pos.CENTER_LEFT);
		row.getStyleClass().add("robot-feature-row");
		row.setUserData(feature);
		if (warning)
			row.getStyleClass().add("robot-feature-warning");
		String description = RobotText.text(role, feature.label(), feature.amount(values));
		if (unavailable)
			description = RobotText.text("robot.feature.unavailableDescription", description);
		else if (warning)
			description = RobotText.text("robot.feature.powerExceededDescription", description);
		row.setAccessibleText(description);
		Tooltip.install(row, new Tooltip(description));
		return row;
	}

	private static Label wrappingLabel(String text) {
		Label label = new Label(text);
		label.setWrapText(true);
		label.setMinWidth(0);
		label.setMinHeight(Region.USE_PREF_SIZE);
		return label;
	}

	private static Node badge(Feature feature, ControllerFeatures values, boolean unavailable, boolean warning,
			String role) {
		HBox badge = new HBox(3, icon(feature, unavailable));
		if (!feature.isPower() && feature != Feature.VOLTAGE)
			badge.getChildren().add(new Label(feature.amount(values)));
		badge.setAlignment(Pos.CENTER_LEFT);
		badge.setMouseTransparent(true);
		if (warning)
			badge.getStyleClass().add("robot-feature-warning");
		badge.setAccessibleText(RobotText.text(role, feature.label(), feature.amount(values)));
		return badge;
	}

	private static Node icon(Feature feature, boolean unavailable) {
		Region graphic = new Region();
		graphic.getStyleClass().addAll("robot-feature-icon", "feature-" + feature.cssName);
		graphic.setAccessibleText(feature.label());
		StackPane stack = new StackPane(graphic);
		stack.setMinSize(18, 18);
		stack.setPrefSize(18, 18);
		stack.setMaxSize(18, 18);
		if (unavailable) {
			Region cross = new Region();
			cross.getStyleClass().add("robot-feature-unavailable-mark");
			cross.setAccessibleText(RobotText.text("robot.feature.unavailable"));
			stack.getChildren().add(cross);
		}
		return stack;
	}
}
