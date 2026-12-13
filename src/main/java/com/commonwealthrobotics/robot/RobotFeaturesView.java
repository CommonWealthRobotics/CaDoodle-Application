package com.commonwealthrobotics.robot;

import java.util.Locale;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Feature rows and badges shared by robot summaries and option previews. */
final class RobotFeaturesView {
	private RobotFeaturesView() {
	}

	enum Feature {
		SERVOS("servoChannels", "Servos", ControllerFeatures::getServoChannels),
		VEX_MOTORS("vexV5Motors", "VEX V5 motors", ControllerFeatures::getVexV5Motors),
		HIWONDER("hiwonderBus", "Hiwonder bus", ControllerFeatures::getHiwonderBus),
		DYNAMIXEL("dynamixelBus", "Dynamixel bus", ControllerFeatures::getDynamixelBus),
		STEPPERS("steppers", "Steppers", ControllerFeatures::getSteppers),
		MOTORS("motorChannels", "Motors", ControllerFeatures::getMotorChannels),
		ANALOG("analogSensorChannels", "Analog inputs", ControllerFeatures::getAnalogSensorChannels),
		CAMERAS("cameras", "Cameras", ControllerFeatures::getCameras),
		DIGITAL("digitalSensorChannels", "Digital inputs", ControllerFeatures::getDigitalSensorChannels),
		INERTIAL("inertialSensors", "Inertial sensors", ControllerFeatures::getInertialSensors),
		DISTANCE("distanceSensors", "Distance sensors", ControllerFeatures::getDistanceSensors),
		POINT_CLOUD("pointCloudSensors", "Point clouds", ControllerFeatures::getPointCloudSensors),
		VOLTAGE("voltages", "Voltage", f -> f.getBatteryVoltage().size()),
		PEAK_POWER("batteryPeakWatt", "Peak power", ControllerFeatures::getBatteryPeakWatts, "W"),
		CAPACITY("batteryWattHour", "Battery capacity", ControllerFeatures::getBatteryWattHours, "Wh");

		final String cssName;
		final String label;
		private final ToDoubleFunction<ControllerFeatures> value;
		private final String unit;

		Feature(String cssName, String label, ToDoubleFunction<ControllerFeatures> value) {
			this(cssName, label, value, "");
		}

		Feature(String cssName, String label, ToDoubleFunction<ControllerFeatures> value, String unit) {
			this.cssName = cssName;
			this.label = label;
			this.value = value;
			this.unit = unit;
		}

		boolean isPower() {
			return this == PEAK_POWER || this == CAPACITY;
		}

		boolean isPresent(ControllerFeatures features) {
			return value.applyAsDouble(features) != 0;
		}

		boolean isSatisfied(ControllerFeatures available, ControllerFeatures required) {
			if (this == VOLTAGE) {
				return available.checkVoltage(required);
			}
			return value.applyAsDouble(available) >= value.applyAsDouble(required);
		}

		String amount(ControllerFeatures features) {
			if (this == VOLTAGE)
				return features.getBatteryVoltage().stream().map(v -> String.format(Locale.US, "%.1f", v))
						.collect(Collectors.joining(" / ")) + " V";
			if (isPower())
				return String.format(Locale.US, "%.2f %s", value.applyAsDouble(features), unit);
			return Integer.toString((int) value.applyAsDouble(features));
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

	static void renderSummary(ControllerFeatures provided, List<ControllerFeatures> requirements,
			VBox provideBox, VBox consumeBox) {
		ControllerFeatures consumed = new ControllerFeatures();
		boolean voltagesSupported = true;
		for (ControllerFeatures required : requirements) {
			consumed.add(required);
			voltagesSupported &= provided.checkVoltage(orEmpty(required));
		}
		render(provided, consumed, provided, provideBox, consumeBox, voltagesSupported);
	}

	private static void render(ControllerFeatures provided, ControllerFeatures consumed, ControllerFeatures available,
			VBox provideBox, VBox consumeBox, boolean voltagesSupported) {
		provideBox.getChildren().clear();
		consumeBox.getChildren().clear();
		ControllerFeatures has = orEmpty(provided);
		ControllerFeatures needs = orEmpty(consumed);
		for (Feature feature : Feature.values()) {
			if (feature.isPresent(has))
				provideBox.getChildren().add(row(feature, has, false, false, "Provides "));
			if (feature.isPresent(needs)) {
				boolean shortfall = feature == Feature.VOLTAGE ? !voltagesSupported : !feature.isSatisfied(available, needs);
				consumeBox.getChildren().add(row(feature, needs, shortfall && !feature.isPower(),
						shortfall && feature.isPower(), "Consumes "));
			}
		}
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
						shortfall && feature.isPower(), "Consumes "));
			} else if (feature.isPresent(has)) {
				badges.getChildren().add(badge(feature, has, false, false, "Provides "));
			}
		}
		return badges;
	}

	static Label powerWarning(ControllerFeatures available, ControllerFeatures consumed) {
		ControllerFeatures needs = orEmpty(consumed);
		Label warning = new Label("Power budget exceeded.\nAdd a suitable power source.\nPlacement is still allowed.");
		warning.getStyleClass().add("robot-feature-warning");
		warning.setWrapText(true);
		warning.setMinHeight(Region.USE_PREF_SIZE);
		warning.setPrefWidth(220);
		warning.setMaxWidth(220);
		warning.setGraphic(icon(Feature.PEAK_POWER, false));
		boolean shortfall = !available.checkPower(needs);
		warning.setVisible(shortfall);
		warning.setManaged(shortfall);
		return warning;
	}

	private static Node row(Feature feature, ControllerFeatures values, boolean unavailable, boolean warning,
			String role) {
		Label name = new Label(feature.label);
		Label amount = new Label(feature.amount(values));
		HBox row = new HBox(6, icon(feature, unavailable), name, amount);
		row.setAlignment(Pos.CENTER_LEFT);
		row.getStyleClass().add("robot-feature-row");
		row.setUserData(feature);
		if (warning)
			row.getStyleClass().add("robot-feature-warning");
		String description = role + feature.label + ": " + feature.amount(values)
				+ (unavailable ? "; unavailable" : warning ? "; power budget exceeded" : "");
		row.setAccessibleText(description);
		Tooltip.install(row, new Tooltip(description));
		return row;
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
		badge.setAccessibleText(role + feature.label + ": " + feature.amount(values));
		return badge;
	}

	private static Node icon(Feature feature, boolean unavailable) {
		Region graphic = new Region();
		graphic.getStyleClass().addAll("robot-feature-icon", "feature-" + feature.cssName);
		graphic.setAccessibleText(feature.label);
		StackPane stack = new StackPane(graphic);
		stack.setMinSize(18, 18);
		stack.setPrefSize(18, 18);
		stack.setMaxSize(18, 18);
		if (unavailable) {
			Region cross = new Region();
			cross.getStyleClass().add("robot-feature-unavailable-mark");
			cross.setAccessibleText("Unavailable");
			stack.getChildren().add(cross);
		}
		return stack;
	}
}
