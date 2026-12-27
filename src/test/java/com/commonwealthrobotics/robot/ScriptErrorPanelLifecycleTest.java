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
import javafx.scene.Scene;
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
	void fullTraceIsSelectableAndIncludesSourceCausesAndSuppressedFailures() throws Exception {
		onFx(() -> {
			try (ScriptErrorPanel panel = new ScriptErrorPanel(Runnable::run, Optional::empty)) {
				IllegalArgumentException cause = new IllegalArgumentException("Invalid rod length");
				IllegalStateException failure = new IllegalStateException("CAD generation failed", cause);
				failure.addSuppressed(new IllegalStateException("Additional script diagnostic"));
				File source = new File("ThreeDPrintCad.groovy");
				ScriptErrorReporter.report(Optional.empty(), Optional.of(source), failure);
				TextArea trace = trace(panel);
				assertFalse(trace.isEditable());
				assertTrue(trace.getText().contains(source.getAbsolutePath()));
				assertTrue(trace.getText().contains(failure.toString()));
				assertTrue(trace.getText().contains("Caused by: " + cause));
				assertTrue(trace.getText()
						.contains("Suppressed: java.lang.IllegalStateException: Additional script diagnostic"));
				assertTrue(trace.getText().contains(failure.getStackTrace()[0].toString()));
				trace.selectAll();
				assertEquals(trace.getText(), trace.getSelectedText());
				String once = trace.getText();
				ScriptErrorReporter.report(Optional.empty(), Optional.of(source), failure);
				assertEquals(once, trace.getText());
				clearButton(panel).fire();
				assertTrue(trace.getText().isEmpty());
				ScriptErrorReporter.report(Optional.empty(), Optional.of(source), failure);
				assertEquals(once, trace.getText());
			}
		});
	}

	@Test
	void errorsArrivingWhileScriptsAreHiddenSurviveSelectionAndListRefresh() throws Exception {
		onFx(() -> {
			VBox content = new VBox();
			Tab scripts = new Tab("Scripts", content);
			Tab other = new Tab("Other", new VBox());
			TabPane tabs = new TabPane(other, scripts);
			RobotScriptsTab panel = new RobotScriptsTab(scripts, content, Runnable::run, Runnable::run,
					(file, button) -> fail("Unexpected editor launch"), failure -> fail(failure));
			try {
				new Scene(tabs);
				tabs.applyCss();
				tabs.layout();
				assertFalse(scripts.isSelected());
				RuntimeException failure = new RuntimeException("Hidden-tab CAD failure");
				ScriptErrorReporter.report(Optional.empty(), Optional.empty(), failure);
				String recorded = trace(panel.diagnostics()).getText();
				assertTrue(recorded.contains(failure.toString()));
				tabs.getSelectionModel().select(scripts);
				panel.render(Collections.emptyList());
				panel.clear();
				assertEquals(recorded, trace(panel.diagnostics()).getText());
				assertTrue(content.getChildren().contains(panel.diagnostics()));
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
				ScriptErrorReporter.report(Optional.of(first), Optional.empty(), new RuntimeException("Old project"));
				project.set(Optional.of(second));
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				ScriptErrorReporter.report(Optional.of(first), Optional.empty(),
						new RuntimeException("Late old project"));
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				ScriptErrorReporter.report(Optional.of(second), Optional.empty(),
						new RuntimeException("Current project"));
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
			try (ScriptErrorPanel panel = new ScriptErrorPanel(ui::add, Optional::empty)) {
				ScriptErrorReporter.report(Optional.empty(), Optional.empty(),
						new RuntimeException("Queued before close"));
				panel.close();
				int queued = ui.size();
				ScriptErrorReporter.report(Optional.empty(), Optional.empty(),
						new RuntimeException("While disconnected"));
				assertEquals(queued, ui.size());
				panel.connect();
				drain(ui);
				assertTrue(trace(panel).getText().isEmpty());
				ScriptErrorReporter.report(Optional.empty(), Optional.empty(), new RuntimeException("After reconnect"));
				drain(ui);
				assertTrue(trace(panel).getText().contains("After reconnect"));
			}
		});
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
