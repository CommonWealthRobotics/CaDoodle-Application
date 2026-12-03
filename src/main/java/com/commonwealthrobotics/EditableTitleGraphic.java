package com.commonwealthrobotics;

import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

final class EditableTitleGraphic extends GridPane {
	EditableTitleGraphic(Label label, TextField editor, Button rename) {
		editor.managedProperty().bind(editor.visibleProperty());
		label.managedProperty().bind(label.visibleProperty());
		rename.managedProperty().bind(rename.visibleProperty());

		label.setMinWidth(0);
		label.setMaxWidth(Double.MAX_VALUE);
		label.setWrapText(false);
		label.setTextOverrun(OverrunStyle.ELLIPSIS);
		Tooltip fullName = new Tooltip();
		fullName.textProperty().bind(label.textProperty());
		label.setTooltip(fullName);
		editor.setMinWidth(0);
		rename.setMinWidth(Region.USE_PREF_SIZE);

		StackPane nameSlot = new StackPane(label, editor);
		// The name consumes available space without increasing the title's preferred width
		nameSlot.setMinWidth(0);
		nameSlot.setPrefWidth(0);
		StackPane.setAlignment(label, Pos.CENTER_LEFT);
		StackPane.setAlignment(editor, Pos.CENTER_LEFT);

		ColumnConstraints nameColumn = new ColumnConstraints();
		nameColumn.setMinWidth(0);
		nameColumn.setHgrow(Priority.ALWAYS);
		nameColumn.setFillWidth(true);
		ColumnConstraints buttonColumn = new ColumnConstraints();
		buttonColumn.setHgrow(Priority.NEVER);
		getColumnConstraints().addAll(nameColumn, buttonColumn);
		setHgap(5);

		GridPane.setHgrow(nameSlot, Priority.ALWAYS);
		GridPane.setFillWidth(nameSlot, true);
		GridPane.setValignment(nameSlot, VPos.CENTER);
		GridPane.setHalignment(rename, HPos.RIGHT);
		GridPane.setValignment(rename, VPos.CENTER);
		add(nameSlot, 0, 0);
		add(rename, 1, 0);
	}
}
