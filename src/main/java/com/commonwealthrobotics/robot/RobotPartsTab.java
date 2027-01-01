package com.commonwealthrobotics.robot;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Optional;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.common.Log;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;

final class RobotPartsTab {
	private final Tab tab;
	private final VBox content;
	private final Consumer<Runnable> worker;
	private final Consumer<Runnable> ui;
	private final Consumer<Exception> errors;
	private long revision;

	RobotPartsTab(Tab tab, VBox content, Consumer<Runnable> worker) {
		this(tab, content, worker, BowlerStudio::runLater, Log::error);
	}

	RobotPartsTab(Tab tab, VBox content, Consumer<Runnable> worker, Consumer<Runnable> ui, Consumer<Exception> errors) {
		this.tab = tab;
		this.content = content;
		ScrollPane scroll = new ScrollPane(content);
		scroll.setFitToWidth(true);
		scroll.setFitToHeight(true);
		tab.setContent(scroll);
		tab.setClosable(false);
		this.worker = worker;
		this.ui = ui;
		this.errors = errors;
		tab.setText(RobotText.text("robot.parts.title"));
		ImageView icon = new ImageView();
		icon.setFitWidth(20);
		icon.setFitHeight(20);
		icon.setPreserveRatio(true);
		icon.getStyleClass().add("robot-parts-icon");
		tab.setGraphic(icon);
		content.getStyleClass().add("robot-parts-content");
		clear();
	}

	Tab getTab() {
		return tab;
	}

	void refresh(CaDoodleFile project) {
		long requested = ++revision;
		if (!tab.isSelected()) {
			message("robot.parts.empty");
			return;
		}
		message("robot.parts.loading");
		worker.accept(() -> {
			try {
				RobotBomViewModel model = RobotBomViewModel.load(project.getBom(), errors);
				ui.accept(() -> {
					if (requested == revision && tab.isSelected())
						render(model);
				});
			} catch (Exception failure) {
				errors.accept(failure);
				ui.accept(() -> {
					if (requested == revision && tab.isSelected())
						message("robot.parts.error");
				});
			}
		});
	}

	void clear() {
		++revision;
		message("robot.parts.empty");
	}

	void render(RobotBomViewModel model) {
		TableView<RobotBomViewModel.Row> table = new TableView<>();
		table.getStyleClass().add("robot-parts-table");
		table.setEditable(false);
		table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
		table.setPlaceholder(new Label(RobotText.text("robot.parts.empty")));
		table.getColumns().add(column("type", row -> row.type, false));
		table.getColumns().add(column("size", row -> row.size, false));
		table.getColumns().add(column("quantity",
				row -> NumberFormat.getIntegerInstance(RobotText.bundle().getLocale()).format(row.quantity), true));
		table.getColumns().add(column("unitPrice", row -> amount(row.unitPrice), true));
		table.getColumns().add(column("lineTotal", row -> amount(row.lineTotal), true));
		table.getItems().setAll(model.rows);
		VBox.setVgrow(table, javafx.scene.layout.Priority.ALWAYS);
		Label total = new Label(RobotText.text("robot.parts.total") + ": " + amount(model.grandTotal));
		total.getStyleClass().add("robot-parts-total");
		content.getChildren().setAll(table);
		if (!model.grandTotal.isPresent()) {
			Label subtotal = new Label(
					RobotText.text("robot.parts.subtotal") + ": " + amount(Optional.of(model.knownSubtotal)));
			Label explanation = new Label(RobotText.text("robot.parts.incomplete"));
			explanation.setWrapText(true);
			content.getChildren().addAll(subtotal, explanation);
		}
		content.getChildren().add(total);
	}

	private TableColumn<RobotBomViewModel.Row, String> column(String key,
			java.util.function.Function<RobotBomViewModel.Row, String> value, boolean numeric) {
		TableColumn<RobotBomViewModel.Row, String> column = new TableColumn<>(RobotText.text("robot.parts." + key));
		column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
		column.setSortable(false);
		column.setMinWidth(numeric ? 85 : 100);
		if (numeric)
			column.getStyleClass().add("robot-parts-number");
		return column;
	}

	private static String amount(Optional<BigDecimal> value) {
		if (!value.isPresent())
			return RobotText.text("robot.parts.missing");
		NumberFormat format = NumberFormat.getNumberInstance(RobotText.bundle().getLocale());
		format.setMinimumFractionDigits(2);
		format.setMaximumFractionDigits(Math.max(2, value.get().scale()));
		return format.format(value.get());
	}

	private void message(String key) {
		Label message = new Label(RobotText.text(key));
		message.setWrapText(true);
		content.getChildren().setAll(message);
	}
}
