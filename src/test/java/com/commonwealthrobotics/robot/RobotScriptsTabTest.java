package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.layout.VBox;

class RobotScriptsTabTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {});
		Platform.setImplicitExit(false);
	}

	@Test
	void eclipseResolvesOnWorkerAndLaunchesExactFileOnUi() throws Exception {
		File source = Files.createFile(directory.resolve("controller.groovy")).toFile();
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<File> opened = new ArrayList<>();
			RobotScriptsTab panel = new RobotScriptsTab(workers::add, ui::add, (file, button) -> opened.add(file), failure -> fail(failure));
			panel.render(Collections.singletonList(new RobotScriptCatalog.Script("controller", "robot", Optional.of(source.getName()), Optional.of(() -> source))));
			Button button = button(panel, 0);
			button.fire();
			assertTrue(button.isDisabled());
			assertTrue(opened.isEmpty());
			workers.remove().run();
			assertTrue(opened.isEmpty());
			ui.remove().run();
			assertEquals(Collections.singletonList(source), opened);
			assertFalse(button.isDisabled());
		});
	}

	@Test
	void unavailableSourcesDisableLaunchAndFailuresPermitRetry() throws Exception {
		onFx(() -> {
			List<File> opened = new ArrayList<>();
			List<Exception> errors = new ArrayList<>();
			RobotScriptsTab panel = new RobotScriptsTab(Runnable::run, Runnable::run, (file, button) -> opened.add(file), errors::add);
			panel.render(Collections.singletonList(RobotScriptCatalog.git("ik", "arm", null)));
			assertTrue(button(panel, 0).isDisabled());
			button(panel, 0).fire();
			assertTrue(opened.isEmpty());
			panel.render(Collections.singletonList(new RobotScriptCatalog.Script("cad", "body", Optional.of("missing.groovy"), Optional.of(() -> directory.resolve("missing.groovy").toFile()))));
			Button retry = button(panel, 0);
			retry.fire();
			assertEquals(1, errors.size());
			assertTrue(opened.isEmpty());
			assertFalse(retry.isDisabled());
			retry.fire();
			assertEquals(2, errors.size());
		});
	}

	@Test
	void staleLoadCannotReplaceClearedSelectionAndInactiveTabDoesNotLoad() throws Exception {
		File source = Files.createFile(directory.resolve("controller.groovy")).toFile();
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			RobotScriptsTab panel = new RobotScriptsTab(workers::add, ui::add, (file, button) -> fail("Unexpected launch"), failure -> fail(failure));
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			CaDoodleFile project = mock(CaDoodleFile.class);
			when(builder.getControllerScript(project)).thenReturn(source);
			panel.refresh(project, Optional.of(builder));
			assertTrue(workers.isEmpty());
			new TabPane(panel.getTab());
			panel.refresh(project, Optional.of(builder));
			assertEquals(1, workers.size());
			workers.remove().run();
			panel.refresh(project, Optional.empty());
			ui.remove().run();
			assertFalse(content(panel).getChildren().get(0) instanceof VBox);
			panel.refresh(project, Optional.of(builder));
			workers.remove().run();
			ui.remove().run();
			assertFalse(button(panel, 0).isDisabled());
			panel.clear();
			assertFalse(content(panel).getChildren().get(0) instanceof VBox);
		});
	}

	private static VBox content(RobotScriptsTab panel) {
		return (VBox) ((ScrollPane) panel.getTab().getContent()).getContent();
	}

	private static Button button(RobotScriptsTab panel, int row) {
		return (Button) ((VBox) content(panel).getChildren().get(row)).getChildren().get(3);
	}

	private static void onFx(CheckedRunnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private interface CheckedRunnable {
		void run() throws Exception;
	}
}
