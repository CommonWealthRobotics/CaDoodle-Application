package com.commonwealthrobotics.robot;

import java.util.function.BooleanSupplier;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

final class RobotDevicePanel extends FlowPane {
	RobotDevicePanel() {
		super(8, 8);
		setPadding(new Insets(10));
		setRowValignment(VPos.TOP);
		setMinHeight(Region.USE_PREF_SIZE);
		clear();
	}

	void clear() {
		getChildren().clear();
		setVisible(false);
		setManaged(false);
	}

	void addDevice(String name, Image image, BooleanSupplier moving, Runnable activate) {
		ImageView thumbnail = new ImageView(image);
		thumbnail.setFitWidth(80);
		thumbnail.setFitHeight(80);
		thumbnail.setPreserveRatio(true);
		Button button = new Button();
		button.setGraphic(thumbnail);
		button.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		button.setMaxWidth(Double.MAX_VALUE);
		button.setAccessibleText(name);
		button.setTooltip(new Tooltip(name));
		Label mode = new Label(RobotText.text("robot.device.moveMode"));
		mode.setAlignment(Pos.CENTER);
		mode.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		Runnable refresh = () -> {
			boolean active = moving.getAsBoolean();
			mode.setVisible(active);
			mode.setManaged(active);
			button.setAccessibleHelp(active ? mode.getText() : name);
		};
		Label label = new Label(name);
		label.setAlignment(Pos.CENTER);
		label.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		VBox tile = new VBox(4, button, mode, label);
		tile.setAlignment(Pos.TOP_CENTER);
		tile.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		button.setOnAction(event -> {
			activate.run();
			refresh.run();
		});
		refresh.run();
		getChildren().add(tile);
		setVisible(true);
		setManaged(true);
	}
}
