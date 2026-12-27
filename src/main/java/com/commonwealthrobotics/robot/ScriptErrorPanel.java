package com.commonwealthrobotics.robot;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;

/** Keeps diagnostics independent of the script list and tab selection. */
final class ScriptErrorPanel extends VBox implements AutoCloseable {
	private final TextArea trace = new TextArea();
	private final Consumer<Runnable> ui;
	private final Supplier<Optional<CSGDatabaseInstance>> currentProject;
	private final Set<Throwable> displayed = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
	private Optional<CSGDatabaseInstance> project = Optional.empty();
	private Optional<ScriptErrorReporter.Subscription> subscription = Optional.empty();
	private long generation;

	ScriptErrorPanel(Consumer<Runnable> ui, Supplier<Optional<CSGDatabaseInstance>> currentProject) {
		super(5);
		this.ui = ui;
		this.currentProject = currentProject;
		trace.setEditable(false);
		trace.setWrapText(false);
		trace.setPrefRowCount(12);
		trace.setPromptText(RobotText.text("robot.scripts.errors.empty"));
		Label label = new Label(RobotText.text("robot.scripts.errors"));
		label.setLabelFor(trace);
		Button clear = new Button(RobotText.text("robot.scripts.errors.clear"));
		clear.setOnAction(event -> clear());
		getChildren().addAll(label, trace, clear);
		connect();
	}

	synchronized void connect() {
		if (subscription.isPresent())
			return;
		long token = ++generation;
		subscription = Optional.of(ScriptErrorReporter.subscribe(failure -> {
			Optional<CSGDatabaseInstance> receivedProject = currentProject.get();
			ui.accept(() -> {
				synchronized (ScriptErrorPanel.this) {
					if (generation != token || !subscription.isPresent())
						return;
					synchronizeProject();
					if (!receivedProject.equals(project) || (failure.database.isPresent() && project.isPresent()
							&& failure.database.get() != project.get()))
						return;
					if (!displayed.add(failure.cause))
						return;
					StringWriter text = new StringWriter();
					failure.source.ifPresent(file -> text.append(file.getAbsolutePath()).append('\n'));
					failure.cause.printStackTrace(new PrintWriter(text));
					trace.appendText((trace.getLength() == 0 ? "" : "\n") + text.toString());
				}
			});
		}));
	}

	void synchronizeProject() {
		Optional<CSGDatabaseInstance> current = currentProject.get();
		if (!current.equals(project)) {
			project = current;
			clear();
		}
	}

	private void clear() {
		displayed.clear();
		trace.clear();
	}

	@Override
	public synchronized void close() {
		generation++;
		subscription.ifPresent(ScriptErrorReporter.Subscription::close);
		subscription = Optional.empty();
	}
}
