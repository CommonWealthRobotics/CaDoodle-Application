package com.commonwealthrobotics.robot;

import java.util.function.Supplier;
import java.util.Optional;

import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;

final class RobotOptionTile extends VBox {
	private static final PseudoClass UNAVAILABLE = PseudoClass.getPseudoClass("unavailable");
	private final Button button = new Button();
	private final Optional<String> type;
	private final Image image;
	private final ControllerFeatures provided;
	private final ControllerFeatures consumed;
	private final Supplier<ControllerFeatures> availability;
	private final RobotOptionPreview preview;
	private final VBox features = new VBox();
	private final ImageView thumbnail;

	RobotOptionTile(String name, Image image, ControllerFeatures provided, ControllerFeatures consumed,
			Supplier<ControllerFeatures> availability, RobotOptionPreview preview, Runnable activate) {
		this(name, Optional.empty(), image, provided, consumed, availability, preview, activate);
	}

	RobotOptionTile(String name, String type, Image image, ControllerFeatures provided, ControllerFeatures consumed,
			Supplier<ControllerFeatures> availability, RobotOptionPreview preview, Runnable activate) {
		this(name, Optional.of(type), image, provided, consumed, availability, preview, activate);
	}

	private RobotOptionTile(String name, Optional<String> type, Image image, ControllerFeatures provided,
			ControllerFeatures consumed, Supplier<ControllerFeatures> availability, RobotOptionPreview preview,
			Runnable activate) {
		super(4);
		this.type = type;
		this.image = image;
		this.provided = provided;
		this.consumed = consumed;
		this.availability = availability;
		this.preview = preview;
		setAlignment(Pos.TOP_CENTER);
		setMaxWidth(110);
		setMinHeight(Region.USE_PREF_SIZE);
		setAccessibleText(name);
		getStyleClass().add("robot-option-tile");
		thumbnail = new ImageView(image);
		thumbnail.setFitWidth(60);
		thumbnail.setFitHeight(60);
		thumbnail.setPreserveRatio(true);
		features.setAlignment(Pos.CENTER);
		button.setGraphic(thumbnail);
		button.setAccessibleText(name);
		button.setPrefWidth(100);
		button.getStyleClass().addAll("image-button", "robot-option-button");
		button.setTooltip(new Tooltip(name));
		Label label = new Label(name);
		label.getStyleClass().add("robot-option-name");
		label.setWrapText(true);
		label.setMinHeight(Region.USE_PREF_SIZE);
		label.setMaxWidth(110);
		label.setAlignment(Pos.CENTER);
		getChildren().addAll(button, label);
		getChildren().add(features);
		setOnMouseEntered(event -> showPreview());
		button.focusedProperty().addListener((observable, before, focused) -> {
			if (focused)
				showPreview();
		});
		button.setOnAction(event -> {
			refresh();
			if (!RobotFeaturesView.canAdd(availability.get(), consumed)) {
				event.consume();
				showPreview();
				return;
			}
			activate.run();
		});
		refresh();
	}

	void refresh() {
		ControllerFeatures available = availability.get();
		boolean supported = RobotFeaturesView.canAdd(available, consumed);
		button.pseudoClassStateChanged(UNAVAILABLE, !supported);
		String help = RobotText.text(supported ? "robot.option.add" : "robot.option.blocked");
		button.setAccessibleHelp(
				type.map(value -> RobotText.text("robot.option.description", help, value)).orElse(help));
		FlowPane badges = RobotFeaturesView.badges(provided, consumed, available);
		features.getChildren().setAll(badges);
	}

	void showPreview() {
		refresh();
		preview.show(this, provided, consumed, availability.get(), image);
	}
}
