package com.commonwealthrobotics.robot;

import java.util.Optional;

import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

final class RobotOptionPreview {
	private final VBox provided;
	private final VBox consumed;
	private final VBox footer = new VBox(6);
	private final ImageView image = new ImageView();
	private Optional<RobotOptionTile> active = Optional.empty();

	RobotOptionPreview(GridPane grid, VBox provided, VBox consumed) {
		this.provided = provided;
		this.consumed = consumed;
		provided.getStyleClass().add("robot-feature-panel");
		consumed.getStyleClass().add("robot-feature-panel");
		image.getStyleClass().add("robot-feature-preview");
		image.setFitWidth(220);
		image.setFitHeight(180);
		image.setPreserveRatio(true);
		footer.setVisible(false);
		footer.setManaged(false);
		grid.add(footer, 0, 2, 2, 1);
	}

	void show(RobotOptionTile tile, ControllerFeatures supplies, ControllerFeatures needs,
			ControllerFeatures available, Image thumbnail) {
		active = Optional.of(tile);
		RobotFeaturesView.render(supplies, needs, available, provided, consumed);
		image.setImage(thumbnail);
		image.setAccessibleText(tile.getAccessibleText());
		footer.getChildren().setAll(image, RobotFeaturesView.powerWarning(available, needs));
		footer.setVisible(true);
		footer.setManaged(true);
	}

	void clear(RobotOptionTile tile) {
		if (active.filter(current -> current == tile).isEmpty())
			return;
		active = Optional.empty();
		provided.getChildren().clear();
		consumed.getChildren().clear();
		image.setImage(null);
		footer.getChildren().clear();
		footer.setVisible(false);
		footer.setManaged(false);
	}

	void refresh() {
		active.ifPresent(RobotOptionTile::showPreview);
	}
}
