package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;

class ScriptErrorPanelLifecycleTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void unrelatedAndSourceLessFailuresNeverReachDiagnostics() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
			try (ScriptErrorPanel panel = new ScriptErrorPanel(Runnable::run, () -> Optional.of(database))) {
				ScriptErrorReporter.report(Optional.empty(), Optional.empty(), new RuntimeException("Global"));
				ScriptErrorReporter.report(Optional.of(database), Optional.empty(), new RuntimeException("UI"));
				ScriptErrorReporter.report(Optional.of(database), Optional.of(new File("unlisted.groovy")),
						new RuntimeException("Unlisted"));
				assertTrue(trace(panel).getText().isEmpty());
			}
		});
	}

	@Test
	void fullTraceIsSelectableAndIncludesSourceCausesAndSuppressedFailures() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
			try (ScriptErrorPanel panel = new ScriptErrorPanel(Runnable::run, () -> Optional.of(database))) {
				IllegalArgumentException cause = new IllegalArgumentException("Invalid rod length");
				IllegalStateException failure = new IllegalStateException("CAD generation failed", cause);
				failure.addSuppressed(new IllegalStateException("Additional script diagnostic"));
				File source = new File("ThreeDPrintCad.groovy");
				list(panel, source);
				ScriptErrorReporter.reportExecution(database, source, failure);
				TextArea trace = trace(panel);
				assertFalse(trace.isEditable());
				String heading = trace.getText().split("\\R", 2)[0];
				assertTrue(heading.contains(source.getName()));
				assertTrue(heading.contains(failure.toString()));
				assertTrue(trace.getText().contains(source.getAbsolutePath()));
				assertTrue(trace.getText().contains(failure.toString()));
				assertTrue(trace.getText().contains("Caused by: " + cause));
				assertTrue(trace.getText()
						.contains("Suppressed: java.lang.IllegalStateException: Additional script diagnostic"));
				assertTrue(trace.getText().contains(failure.getStackTrace()[0].toString()));
				trace.selectAll();
				assertEquals(trace.getText(), trace.getSelectedText());
				String once = trace.getText();
				ScriptErrorReporter.reportExecution(database, source, failure);
				assertEquals(once, trace.getText());
				clearButton(panel).fire();
				assertTrue(trace.getText().isEmpty());
				ScriptErrorReporter.reportExecution(database, source, failure);
				assertEquals(once, trace.getText());
			}
		});
	}

	@Test
	void executionBeforeFirstVisitIsShownOnlyWhenItsFileIsListedAndSurvivesTabSwitch() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
			VBox content = new VBox();
			Tab scripts = new Tab("Scripts", content);
			Tab other = new Tab("Other", new VBox());
			TabPane tabs = new TabPane(other, scripts);
			RobotScriptsTab panel = new RobotScriptsTab(scripts, content, Runnable::run, Runnable::run,
					(file, button) -> fail("Unexpected editor launch"), failure -> fail(failure),
					() -> Optional.of(database));
			try {
				File source = new File("controller.groovy");
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("Hidden-tab failure"));
				ScriptErrorReporter.reportExecution(database, new File("elsewhere/controller.groovy"),
						new RuntimeException("Unrelated"));
				assertTrue(trace(panel.diagnostics()).getText().isEmpty());
				panel.render(files(source));
				String recorded = trace(panel.diagnostics()).getText();
				assertTrue(recorded.contains("Hidden-tab failure"));
				assertFalse(recorded.contains("Unrelated"));
				tabs.getSelectionModel().select(scripts);
				panel.render(files(source));
				assertEquals(recorded, trace(panel.diagnostics()).getText());
				panel.render(files(new File("other.groovy")));
				assertTrue(trace(panel.diagnostics()).getText().isEmpty());
				panel.clear();
				panel.render(files(source));
				assertEquals(recorded, trace(panel.diagnostics()).getText());
			} finally {
				panel.diagnostics().close();
			}
		});
	}

	@Test
	void queuedFailuresFromOldProjectsAreDiscardedAndCurrentFailuresRemain() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance first = mock(CSGDatabaseInstance.class);
			CSGDatabaseInstance second = mock(CSGDatabaseInstance.class);
			AtomicReference<Optional<CSGDatabaseInstance>> project = new AtomicReference<>(Optional.of(first));
			Deque<Runnable> ui = new ArrayDeque<>();
			try (ScriptErrorPanel panel = new ScriptErrorPanel(ui::add, project::get)) {
				File source = new File("cad.groovy");
				list(panel, source);
				ScriptErrorReporter.reportExecution(first, source, new RuntimeException("Old project"));
				project.set(Optional.of(second));
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				ScriptErrorReporter.reportExecution(first, source, new RuntimeException("Late old project"));
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				list(panel, source);
				ScriptErrorReporter.reportExecution(second, source, new RuntimeException("Current project"));
				drain(ui);
				assertTrue(trace(panel).getText().contains("Current project"));
				project.set(Optional.of(first));
				panel.synchronizeProject();
				assertTrue(trace(panel).getText().isEmpty());
			}
		});
	}

	@Test
	void closingUnsubscribesAndRejectsPreviouslyQueuedDeliveryAfterReconnect() throws Exception {
		onFx(() -> {
			Deque<Runnable> ui = new ArrayDeque<>();
			CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
			File source = new File("cad.groovy");
			try (ScriptErrorPanel panel = new ScriptErrorPanel(ui::add, () -> Optional.of(database))) {
				list(panel, source);
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("Queued before close"));
				panel.close();
				int queued = ui.size();
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("While disconnected"));
				assertEquals(queued, ui.size());
				panel.connect();
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("After reconnect"));
				drain(ui);
				assertTrue(trace(panel).getText().contains("After reconnect"));
			}
		});
	}

	@Test
	void matchingPathsAreNotEnoughAndQueuedErrorsAreFilteredByCurrentScripts() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
			File source = new File("cad.groovy");
			Deque<Runnable> ui = new ArrayDeque<>();
			try (ScriptErrorPanel panel = new ScriptErrorPanel(ui::add, () -> Optional.of(database))) {
				list(panel, source);
				ScriptErrorReporter.report(Optional.of(database), Optional.of(source), new RuntimeException("Editor"));
				ScriptErrorReporter.report(Optional.empty(), Optional.of(source),
						new RuntimeException("Unknown project"));
				ScriptErrorReporter.reportExecution(mock(CSGDatabaseInstance.class), source,
						new RuntimeException("Other project"));
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("Stale"));
				list(panel, new File("other.groovy"));
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				clearButton(panel).fire();
				list(panel, source);
				ScriptErrorReporter.reportExecution(database, new File("./cad.groovy"),
						new RuntimeException("Canonical"));
				drain(ui);
				assertTrue(trace(panel).getText().contains("Canonical"));
			}
		});
	}

	@Test
	void queuedExecutionSurvivesLoadingItsScriptList() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
			File source = new File("cad.groovy");
			Deque<Runnable> ui = new ArrayDeque<>();
			try (ScriptErrorPanel panel = new ScriptErrorPanel(ui::add, () -> Optional.of(database))) {
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("Before first visit"));
				list(panel, source);
				drain(ui);
				assertTrue(trace(panel).getText().contains("Before first visit"));
				ScriptErrorReporter.reportExecution(database, source, new RuntimeException("Before clear"));
				clearButton(panel).fire();
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
			}
		});
	}

	@Test
	void firstExecutionInNewProjectIsRetainedBeforeProjectSynchronization() throws Exception {
		onFx(() -> {
			CSGDatabaseInstance first = mock(CSGDatabaseInstance.class);
			CSGDatabaseInstance second = mock(CSGDatabaseInstance.class);
			AtomicReference<Optional<CSGDatabaseInstance>> project = new AtomicReference<>(Optional.of(first));
			File source = new File("cad.groovy");
			Deque<Runnable> ui = new ArrayDeque<>();
			try (ScriptErrorPanel panel = new ScriptErrorPanel(ui::add, project::get)) {
				ScriptErrorReporter.reportExecution(first, source, new RuntimeException("Old project"));
				project.set(Optional.of(second));
				ScriptErrorReporter.reportExecution(second, source, new RuntimeException("First new execution"));
				drain(ui);
				list(panel, source);
				assertTrue(trace(panel).getText().contains("First new execution"));
				assertFalse(trace(panel).getText().contains("Old project"));
			}
		});
	}

	private static java.util.List<RobotScriptCatalog.ScriptFile> files(File source) {
		RobotScriptCatalog.Script script = new RobotScriptCatalog.Script("cad", "robot", Optional.of(source.getName()),
				Optional.of(() -> source));
		return Collections.singletonList(
				new RobotScriptCatalog.ScriptFile(Collections.singletonList(script), Optional.of(source)));
	}

	private static void list(ScriptErrorPanel panel, File source) {
		panel.setScripts(files(source));
	}

	private static TextArea trace(ScriptErrorPanel panel) {
		return (TextArea) panel.getChildren().stream().filter(TextArea.class::isInstance).findFirst().get();
	}

	private static Button clearButton(ScriptErrorPanel panel) {
		return (Button) panel.getChildren().stream().filter(Button.class::isInstance).findFirst().get();
	}

	private static void drain(Deque<Runnable> ui) {
		while (!ui.isEmpty())
			ui.remove().run();
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
