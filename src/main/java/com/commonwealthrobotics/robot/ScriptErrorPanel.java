package com.commonwealthrobotics.robot;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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

/** Displays execution failures only for the current project and listed script files. */
final class ScriptErrorPanel extends VBox implements AutoCloseable {
	private final TextArea trace = new TextArea();
	private final Consumer<Runnable> ui;
	private final Supplier<Optional<CSGDatabaseInstance>> currentProject;
	private final Map<File, Set<Throwable>> displayed = new HashMap<>();
	private Optional<CSGDatabaseInstance> project = Optional.empty();
	private Optional<ScriptErrorReporter.Subscription> subscription = Optional.empty();
	private long generation;
	private long clearRevision;
	private Set<File> sources = Collections.emptySet();
	private final List<ScriptErrorReporter.Failure> failures = new ArrayList<>();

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
		synchronizeProject();
		connect();
	}

	synchronized void connect() {
		if (subscription.isPresent())
			return;
		long token = ++generation;
		subscription = Optional.of(ScriptErrorReporter.subscribe(failure -> {
			final long receivedRevision;
			final Optional<CSGDatabaseInstance> receivedProject = currentProject.get();
			final Optional<File> source = failure.source.flatMap(ScriptErrorPanel::canonical);
			synchronized (ScriptErrorPanel.this) {
				if (!failure.execution || !failure.database.isPresent() || !receivedProject.isPresent()
						|| failure.database.get() != receivedProject.get() || !source.isPresent())
					return;
				receivedRevision = clearRevision;
			}
			ui.accept(() -> {
				synchronized (ScriptErrorPanel.this) {
					if (generation != token || !subscription.isPresent() || clearRevision != receivedRevision)
						return;
					synchronizeProject();
					if (!receivedProject.equals(project))
						return;
					if (!displayed
							.computeIfAbsent(source.get(),
									key -> Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>()))
							.add(failure.cause))
						return;
					failures.add(failure);
					append(failure);
				}
			});
		}));
	}

	synchronized void setScripts(List<RobotScriptCatalog.ScriptFile> scripts) {
		synchronizeProject();
		Set<File> listed = new HashSet<>();
		for (RobotScriptCatalog.ScriptFile script : scripts)
			script.file.flatMap(ScriptErrorPanel::canonical).ifPresent(listed::add);
		if (!sources.equals(listed)) {
			sources = listed;
			trace.clear();
			failures.forEach(this::append);
		}
	}

	private void append(ScriptErrorReporter.Failure failure) {
		Optional<File> source = failure.source.flatMap(ScriptErrorPanel::canonical);
		if (!source.isPresent() || !sources.contains(source.get()))
			return;
		StringWriter text = new StringWriter();
		text.append(source.get().getName()).append(" (").append(source.get().getAbsolutePath()).append("): ");
		failure.cause.printStackTrace(new PrintWriter(text));
		trace.appendText((trace.getLength() == 0 ? "" : "\n") + text.toString());
	}

	private static Optional<File> canonical(File file) {
		try {
			return Optional.of(file.getCanonicalFile());
		} catch (IOException failure) {
			return Optional.empty();
		}
	}

	synchronized void synchronizeProject() {
		Optional<CSGDatabaseInstance> current = currentProject.get();
		if (!current.equals(project)) {
			project = current;
			sources = Collections.emptySet();
			clearContents();
		}
	}

	private synchronized void clear() {
		clearRevision++;
		clearContents();
	}

	private void clearContents() {
		displayed.clear();
		failures.clear();
		trace.clear();
	}

	@Override
	public synchronized void close() {
		generation++;
		subscription.ifPresent(ScriptErrorReporter.Subscription::close);
		subscription = Optional.empty();
	}
}
