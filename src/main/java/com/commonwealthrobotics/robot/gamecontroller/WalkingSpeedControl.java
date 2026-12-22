package com.commonwealthrobotics.robot.gamecontroller;

import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.DoubleConsumer;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

/** Localized committed-value editor; construct and use on the JavaFX thread. */
public final class WalkingSpeedControl extends VBox {
	private final TextField input = new TextField();
	private final Label feedback = new Label();
	private final ResourceBundle resources;
	private final NumberFormat numbers;
	private final DoubleConsumer save;
	private DoubleConsumer speedListener = speed -> {
	};
	private double value;
	private boolean supported;

	public WalkingSpeedControl(ResourceBundle resources) {
		this(resources, WalkingSpeedSettings.load(), WalkingSpeedSettings::save);
	}

	WalkingSpeedControl(ResourceBundle resources, double initialValue, DoubleConsumer save) {
		WalkingSpeedSettings.validate(initialValue);
		this.resources = Objects.requireNonNull(resources, "resources");
		this.save = Objects.requireNonNull(save, "save");
		value = initialValue;
		numbers = NumberFormat.getNumberInstance(resources.getLocale());
		numbers.setGroupingUsed(false);
		numbers.setMaximumFractionDigits(340);
		Label label = new Label(resources.getString("robot.controller.speed.label"));
		label.setLabelFor(input);
		label.setWrapText(true);
		input.setId("walkingSpeedInput");
		input.setText(numbers.format(value));
		input.setOnAction(event -> commit());
		input.focusedProperty().addListener((observable, wasFocused, focused) -> {
			if (wasFocused && !focused) {
				commit();
			}
		});
		feedback.setId("walkingSpeedFeedback");
		feedback.setWrapText(true);
		setSpacing(4);
		getChildren().addAll(label, input, feedback);
		input.setDisable(true);
		showFeedback(resources.getString("robot.controller.speed.unsupported"));
	}

	public void setSpeedListener(DoubleConsumer speedListener) {
		this.speedListener = Objects.requireNonNull(speedListener, "speedListener");
	}

	public double getWalkingSpeedMetersPerSecond() {
		return value;
	}

	public void setSupported(boolean supported) {
		if (this.supported == supported)
			return;
		this.supported = supported;
		input.setDisable(!supported);
		input.setText(numbers.format(value));
		showFeedback(supported ? "" : resources.getString("robot.controller.speed.unsupported"));
	}

	private void commit() {
		if (!supported) {
			return;
		}
		String text = input.getText().trim();
		ParsePosition position = new ParsePosition(0);
		Number parsed = numbers.parse(text, position);
		if (parsed == null || position.getIndex() != text.length()) {
			showFeedback(resources.getString("robot.controller.speed.invalid"));
			return;
		}
		double next = parsed.doubleValue();
		try {
			WalkingSpeedSettings.validate(next);
		} catch (IllegalArgumentException invalid) {
			showFeedback(resources.getString("robot.controller.speed.invalid"));
			return;
		}
		if (Double.compare(value, next) != 0) {
			save.accept(next);
			value = next;
			speedListener.accept(next);
		}
		input.setText(numbers.format(value));
		showFeedback(supported ? "" : resources.getString("robot.controller.speed.unsupported"));
	}

	private void showFeedback(String message) {
		feedback.setText(message);
		feedback.setVisible(!message.isEmpty());
		feedback.setManaged(!message.isEmpty());
	}
}
