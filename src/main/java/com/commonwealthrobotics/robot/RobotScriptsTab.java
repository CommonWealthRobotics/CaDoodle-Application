package com.commonwealthrobotics.robot;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.external.GroovyEclipseExternalEditor;
import com.neuronrobotics.sdk.common.Log;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;

final class RobotScriptsTab {
	interface Editor {
		void open(File file, Button button);
	}

	private final Tab tab = new Tab(RobotText.text("robot.scripts.tab"));
	private final VBox content = new VBox(12);
	private final Consumer<Runnable> worker;
	private final Consumer<Runnable> ui;
	private final Editor editor;
	private final Consumer<Exception> errors;
	private long revision;

	RobotScriptsTab(Consumer<Runnable> worker) {
		this(worker, BowlerStudio::runLater,
				(file, button) -> new GroovyEclipseExternalEditor().launch(file, button, () -> {}), Log::error);
	}

	RobotScriptsTab(Consumer<Runnable> worker, Consumer<Runnable> ui, Editor editor, Consumer<Exception> errors) {
		this.worker = worker;
		this.ui = ui;
		this.editor = editor;
		this.errors = errors;
		tab.setClosable(false);
		tab.setGraphic(icon("robot-scripts-icon"));
		content.setPadding(new Insets(10));
		ScrollPane scroll = new ScrollPane(content);
		scroll.setFitToWidth(true);
		tab.setContent(scroll);
		render(Collections.emptyList());
	}

	Tab getTab() {
		return tab;
	}

	void refresh(CaDoodleFile project, Optional<MobileBaseBuilder> builder) {
		long requested = ++revision;
		render(Collections.emptyList());
		if (!builder.isPresent() || !tab.isSelected())
			return;
		worker.accept(() -> {
			try {
				List<RobotScriptCatalog.Script> scripts = RobotScriptCatalog.collect(project, builder.get(), errors);
				ui.accept(() -> {
					if (revision == requested && tab.isSelected())
						render(scripts);
				});
			} catch (Exception failure) {
				errors.accept(failure);
			}
		});
	}

	void clear() {
		++revision;
		render(Collections.emptyList());
	}

	void render(List<RobotScriptCatalog.Script> scripts) {
		content.getChildren().clear();
		if (scripts.isEmpty()) {
			content.getChildren().add(new Label(RobotText.text("robot.scripts.unavailable")));
			return;
		}
		for (RobotScriptCatalog.Script script : scripts) {
			String description = RobotText.text("robot.scripts." + script.type + ".description");
			Label title = new Label(RobotText.text("robot.scripts." + script.type)
					+ (script.owner.isEmpty() ? "" : ": " + script.owner));
			title.setTooltip(new Tooltip(description));
			Label detail = new Label(description);
			detail.setWrapText(true);
			Label filename = new Label(RobotText.text("robot.scripts.filename") + ": " + script.filename.orElseGet(
					() -> RobotText.text("robot.scripts.unavailable")));
			filename.setWrapText(true);
			Button eclipse = new Button(RobotText.text("robot.scripts.eclipse"));
			eclipse.setGraphic(icon("robot-script-eclipse-icon"));
			eclipse.setTooltip(new Tooltip(RobotText.text("robot.scripts.eclipse.tooltip")));
			eclipse.setDisable(!script.source.isPresent());
			eclipse.setOnAction(event -> open(script, eclipse, filename));
			content.getChildren().add(new VBox(5, title, detail, filename, eclipse));
		}
	}

	private void open(RobotScriptCatalog.Script script, Button button, Label filename) {
		button.setDisable(true);
		worker.accept(() -> {
			try {
				File file = script.resolve();
				ui.accept(() -> {
					try {
						editor.open(file, button);
					} catch (Exception failure) {
						errors.accept(failure);
					} finally {
						button.setDisable(false);
					}
				});
			} catch (Exception failure) {
				errors.accept(failure);
				ui.accept(() -> {
					filename.setText(RobotText.text("robot.scripts.unavailable"));
					button.setDisable(false);
				});
			}
		});
	}

	private static ImageView icon(String styleClass) {
		ImageView icon = new ImageView();
		icon.setFitWidth(20);
		icon.setFitHeight(20);
		icon.setPreserveRatio(true);
		icon.getStyleClass().add(styleClass);
		return icon;
	}
}
