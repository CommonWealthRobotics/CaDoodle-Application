package com.commonwealthrobotics.robot;

import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;

import java.io.File;
import java.util.function.Supplier;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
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

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;

final class RobotScriptsTab {
	interface Editor {
		void open(File file, Button button);
	}

	private final ScriptErrorPanel diagnostics;
	private final Tab tab;
	private final VBox content;
	private final Consumer<Runnable> worker;
	private final Consumer<Runnable> ui;
	private final Editor editor;
	private final Consumer<Exception> errors;
	private final Supplier<Optional<CSGDatabaseInstance>> project;
	private long revision;
	private List<RobotScriptCatalog.ScriptFile> displayed = Collections.emptyList();
	private final Map<RobotScriptCatalog.ScriptFile, Button> actions = new IdentityHashMap<>();

	RobotScriptsTab(Tab tab, VBox content, Consumer<Runnable> worker) {
		this(tab, content, worker, BowlerStudio::runLater,
				(file, button) -> new GroovyEclipseExternalEditor().launch(file, button, () -> {
				}), Log::error);
	}

	RobotScriptsTab(Tab tab, VBox content, Consumer<Runnable> worker, Consumer<Runnable> ui, Editor editor,
			Consumer<Exception> errors) {
		this(tab, content, worker, ui, editor, errors, Optional::empty);
	}

	RobotScriptsTab(Tab tab, VBox content, Consumer<Runnable> worker, Consumer<Runnable> ui, Editor editor,
			Consumer<Exception> errors,
			Supplier<Optional<CSGDatabaseInstance>> project) {
		this.tab = tab;
		this.content = content;
		this.worker = worker;
		this.ui = ui;
		this.editor = editor;
		this.diagnostics = new ScriptErrorPanel(ui, project);
		this.errors = errors;
		this.project = project;
		render(Collections.emptyList());
	}

	Tab getTab() {
		return tab;
	}

	void refresh(CaDoodleFile project, Optional<MobileBaseBuilder> builder) {
		long requested = ++revision;
		Consumer<Exception> errors = errors(Optional.of(project.getCsgDBinstance()));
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

	ScriptErrorPanel diagnostics() {
		return diagnostics;
	}

	void render(List<RobotScriptCatalog.ScriptFile> scripts) {
		diagnostics.synchronizeProject();
		displayed = scripts;
		actions.clear();
		content.getChildren().clear();
		if (scripts.isEmpty()) {
			content.getChildren().addAll(new Label(RobotText.text("robot.scripts.unavailable")), diagnostics);
			return;
		}
		for (RobotScriptCatalog.ScriptFile file : scripts) {
			VBox card = new VBox(5);
			String description = RobotText.text("robot.scripts." + file.scripts.get(0).type + ".description");
			Label detail = new Label(description);
			detail.setWrapText(true);
			Label filename = new Label(RobotText.text("robot.scripts.filename") + ": "
					+ file.file.map(File::getName)
							.orElseGet(() -> file.scripts.get(0).filename.map(path -> new File(path).getName())
									.orElseGet(() -> RobotText.text("robot.scripts.unavailable"))));
			filename.setWrapText(true);
			Button eclipse = new Button(RobotText.text("robot.scripts.eclipse"));
			eclipse.setGraphic(icon("robot-script-eclipse-icon"));
			eclipse.setTooltip(new Tooltip(description));
			eclipse.setDisable(!file.canOpen());
			eclipse.setOnAction(event -> open(file, eclipse));
			actions.put(file, eclipse);
			card.getChildren().addAll(detail, filename, eclipse);
			content.getChildren().add(card);
		}
		content.getChildren().add(diagnostics);
	}

	private void open(RobotScriptCatalog.ScriptFile script, Button button) {
		button.setDisable(true);
		Consumer<Exception> errors = errors(project.get());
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

	private Consumer<Exception> errors(Optional<CSGDatabaseInstance> project) {
        return failure -> {
            errors.accept(failure);
            ScriptErrorReporter.report(project, Optional.empty(), failure);
        };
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
