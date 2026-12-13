package com.commonwealthrobotics.robot;

import java.util.Optional;

import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.VBox;

final class RobotOptionPreview {
	private final GridPane grid;
	private final VBox provided;
	private final VBox consumed;
	private final Label providedHeading = new Label();
	private final Label consumedHeading = new Label();
	private final VBox footer = new VBox(6);
	private final ImageView image = new ImageView();
	private final ImageView enlargedImage = new ImageView();
	private final Tooltip imageTooltip = new Tooltip();
	private Optional<RobotOptionTile> active = Optional.empty();

	RobotOptionPreview(GridPane grid, VBox provided, VBox consumed) {
		this.grid = grid;
		this.provided = provided;
		this.consumed = consumed;
		grid.setAlignment(Pos.TOP_LEFT);
		grid.getRowConstraints().clear();
		for (int i = 0; i < 3; i++) {
			RowConstraints row = new RowConstraints();
			row.setVgrow(Priority.NEVER);
			row.setValignment(VPos.TOP);
			grid.getRowConstraints().add(row);
		}
		provided.setPrefWidth(Region.USE_COMPUTED_SIZE);
		consumed.setPrefWidth(Region.USE_COMPUTED_SIZE);
		provided.setMaxHeight(Region.USE_PREF_SIZE);
		consumed.setMaxHeight(Region.USE_PREF_SIZE);
		footer.setMaxHeight(Region.USE_PREF_SIZE);
		providedHeading.getStyleClass().add("robot-provided-heading");
		consumedHeading.getStyleClass().add("robot-consumed-heading");
		provided.getStyleClass().add("robot-feature-panel");
		consumed.getStyleClass().add("robot-feature-panel");
		image.getStyleClass().add("robot-feature-preview");
		image.setFitWidth(110);
		image.setFitHeight(90);
		image.setPreserveRatio(true);
		enlargedImage.setFitWidth(300);
		enlargedImage.setFitHeight(300);
		enlargedImage.setPreserveRatio(true);
		imageTooltip.setGraphic(enlargedImage);
		imageTooltip.setContentDisplay(ContentDisplay.TOP);
		Tooltip.install(image, imageTooltip);
		image.setVisible(false);
		image.setManaged(false);
		footer.setVisible(false);
		footer.setManaged(false);
		grid.add(providedHeading, 0, 0);
		grid.add(consumedHeading, 1, 0);
		grid.add(image, 2, 0, 1, 2);
		GridPane.setValignment(image, VPos.TOP);
		grid.add(footer, 0, 2, 3, 1);
		layoutColumns();
	}

	void show(RobotOptionTile tile, ControllerFeatures supplies, ControllerFeatures needs, ControllerFeatures available,
			Image thumbnail) {
		active = Optional.of(tile);
		providedHeading.setText(RobotText.text("mainwindow.provides"));
		consumedHeading.setText(RobotText.text("mainwindow.consumes"));
		RobotFeaturesView.render(supplies, needs, available, provided, consumed);
		image.setImage(thumbnail);
		image.setAccessibleText(tile.getAccessibleText());
		enlargedImage.setImage(thumbnail);
		imageTooltip.setText(tile.getAccessibleText());
		image.setVisible(true);
		image.setManaged(true);
		Label warning = RobotFeaturesView.placementWarning(available, needs);
		footer.getChildren().setAll(warning);
		footer.setVisible(warning.isVisible());
		footer.setManaged(warning.isManaged());
		layoutColumns();
	}

	private void layoutColumns() {
		grid.getColumnConstraints().clear();
		int column = 0;
		if (placeColumn(provided, providedHeading, column))
			column++;
		if (placeColumn(consumed, consumedHeading, column))
			column++;
		GridPane.setColumnIndex(image, column);
		grid.getColumnConstraints().add(new ColumnConstraints(110));
		GridPane.setColumnSpan(footer, column + 1);
	}

	private boolean placeColumn(VBox content, Label heading, int column) {
		boolean present = !content.getChildren().isEmpty();
		content.setVisible(present);
		content.setManaged(present);
		heading.setVisible(present);
		heading.setManaged(present);
		if (present) {
			GridPane.setColumnIndex(content, column);
			GridPane.setRowIndex(content, 1);
			GridPane.setColumnIndex(heading, column);
			ColumnConstraints constraints = new ColumnConstraints();
			constraints.setHgrow(Priority.SOMETIMES);
			grid.getColumnConstraints().add(constraints);
		}
		return present;
	}

	void clear(RobotOptionTile tile) {
		if (!active.filter(current -> current == tile).isPresent())
			return;
		active = Optional.empty();
		provided.getChildren().clear();
		consumed.getChildren().clear();
		image.setImage(null);
		enlargedImage.setImage(null);
		imageTooltip.hide();
		imageTooltip.setText("");
		image.setVisible(false);
		image.setManaged(false);
		footer.getChildren().clear();
		footer.setVisible(false);
		footer.setManaged(false);
		layoutColumns();
	}

	void refresh() {
		active.ifPresent(RobotOptionTile::showPreview);
	}
}
