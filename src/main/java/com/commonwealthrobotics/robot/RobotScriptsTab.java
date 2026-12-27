package com.commonwealthrobotics.robot;

import java.io.File;
import java.util.Collections;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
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
	private List<RobotScriptCatalog.ScriptFile> displayed = Collections.emptyList();
	private final Map<RobotScriptCatalog.ScriptFile, Button> actions = new IdentityHashMap<>();

	RobotScriptsTab(Consumer<Runnable> worker) {
		this(worker, BowlerStudio::runLater,
				(file, button) -> new GroovyEclipseExternalEditor().launch(file, button, () -> {
				}), Log::error);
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
				List<RobotScriptCatalog.ScriptFile> scripts = RobotScriptCatalog
						.resolveAndGroup(RobotScriptCatalog.collect(project, builder.get(), errors), errors);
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

	void render(List<RobotScriptCatalog.ScriptFile> scripts) {
		displayed = scripts;
		actions.clear();
		content.getChildren().clear();
		if (scripts.isEmpty()) {
			content.getChildren().add(new Label(RobotText.text("robot.scripts.unavailable")));
			return;
		}
		for (RobotScriptCatalog.ScriptFile file : scripts) {
			VBox card = new VBox(5);
			List<RobotScriptCatalog.Script> roles = new ArrayList<>();
			for (RobotScriptCatalog.Script script : file.scripts) {
				if (roles.stream().anyMatch(role -> role.type.equals(script.type) && role.owner.equals(script.owner)))
					continue;
				roles.add(script);
				String description = RobotText.text("robot.scripts." + script.type + ".description");
				Label title = new Label(RobotText.text("robot.scripts." + script.type)
						+ (script.owner.isEmpty() ? "" : ": " + script.owner));
				title.setTooltip(new Tooltip(description));
				Label detail = new Label(description);
				detail.setWrapText(true);
				card.getChildren().addAll(title, detail);
			}
			Label filename = new Label(RobotText.text("robot.scripts.filename") + ": "
					+ file.file.map(File::getPath).orElseGet(() -> file.scripts.get(0).filename
							.orElseGet(() -> RobotText.text("robot.scripts.unavailable"))));
			filename.setWrapText(true);
			file.file.ifPresent(actual -> filename.setTooltip(new Tooltip(actual.getAbsolutePath())));
			Button eclipse = new Button(RobotText.text("robot.scripts.eclipse"));
			eclipse.setGraphic(icon("robot-script-eclipse-icon"));
			eclipse.setTooltip(new Tooltip(RobotText.text("robot.scripts.eclipse.tooltip")));
			eclipse.setDisable(!file.canOpen());
			eclipse.setOnAction(event -> open(file, eclipse));
			actions.put(file, eclipse);
			card.getChildren().addAll(filename, eclipse);
			content.getChildren().add(card);
		}
	}

	private void open(RobotScriptCatalog.ScriptFile script, Button button) {
		button.setDisable(true);
		List<RobotScriptCatalog.ScriptFile> snapshot = displayed;
		worker.accept(() -> {
			try {
				File file = script.resolve().getCanonicalFile();
				List<RobotScriptCatalog.ScriptFile> refreshed = new ArrayList<>(snapshot);
				if (!script.file.isPresent()) {
					refreshed.set(refreshed.indexOf(script),
							new RobotScriptCatalog.ScriptFile(script.scripts, Optional.of(file)));
					refreshed = RobotScriptCatalog.groupFiles(refreshed, errors);
				}
				List<RobotScriptCatalog.ScriptFile> grouped = refreshed;
				ui.accept(() -> {
					Button launch = button;
					try {
						if (!script.file.isPresent() && displayed == snapshot) {
							render(grouped);
							for (RobotScriptCatalog.ScriptFile group : grouped) {
								if (group.scripts.contains(script.scripts.get(0))) {
									launch = actions.get(group);
									break;
								}
							}
							launch.setDisable(true);
						}
						editor.open(file, launch);
					} catch (Exception failure) {
						errors.accept(failure);
						launch.setDisable(false);
					}
				});
			} catch (Exception failure) {
				errors.accept(failure);
				ui.accept(() -> button.setDisable(false));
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
