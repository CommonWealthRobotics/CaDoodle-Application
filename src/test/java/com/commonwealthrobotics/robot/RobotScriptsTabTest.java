package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.VBox;

class RobotScriptsTabTest {
	private static final List<RobotScriptsTab> panels = new ArrayList<>();

	@AfterEach
	void closePanels() throws Exception {
		onFx(() -> {
			panels.forEach(panel -> panel.diagnostics().close());
			panels.clear();
		});
	}

	@TempDir
	Path directory;

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void eclipseOpensCachedActualFileOnWorkerAndLaunchesExactFileOnUi() throws Exception {
		File source = Files.createFile(directory.resolve("controller.groovy")).toFile();
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<File> opened = new ArrayList<>();
			RobotScriptsTab panel = createPanel(workers::add, ui::add, (file, button) -> opened.add(file),
					failure -> fail(failure));
			render(panel, Collections.singletonList(new RobotScriptCatalog.Script("controller", "robot",
					Optional.of(source.getName()), Optional.of(() -> source))));
			Button button = button(panel, 0);
			button.fire();
			assertTrue(button.isDisabled());
			assertTrue(opened.isEmpty());
			workers.remove().run();
			assertTrue(opened.isEmpty());
			ui.remove().run();
			assertEquals(Collections.singletonList(source), opened);
			assertTrue(button.isDisabled());
			button.fire();
			assertTrue(workers.isEmpty());
			button.setDisable(false);
			assertFalse(button.isDisabled());
			button.fire();
			assertEquals(1, workers.size());
		});
	}

	@Test
	void synchronousEditorFailurePermitsRetry() throws Exception {
		File source = Files.createFile(directory.resolve("controller.groovy")).toFile();
		onFx(() -> {
			List<Exception> errors = new ArrayList<>();
			RobotScriptsTab panel = createPanel(Runnable::run, Runnable::run, (file, button) -> {
				throw new IllegalStateException("Editor startup failed");
			}, errors::add);
			render(panel, Collections.singletonList(new RobotScriptCatalog.Script("controller", "robot",
					Optional.of(source.getName()), Optional.of(() -> source))));
			Button button = button(panel, 0);
			button.fire();
			assertFalse(button.isDisabled());
			assertEquals(1, errors.size());
			button.fire();
			assertEquals(2, errors.size());
			assertTrue(((javafx.scene.control.TextArea) panel.diagnostics().getChildren().get(1)).getText().isEmpty());
		});
	}

	@Test
	void unavailableSourcesDisableLaunchAndFailuresPermitRetry() throws Exception {
		onFx(() -> {
			List<File> opened = new ArrayList<>();
			List<Exception> errors = new ArrayList<>();
			RobotScriptsTab panel = createPanel(Runnable::run, Runnable::run, (file, button) -> opened.add(file),
					errors::add);
			render(panel, Collections.singletonList(RobotScriptCatalog.git("ik", "arm", null)));
			assertTrue(button(panel, 0).isDisabled());
			button(panel, 0).fire();
			assertTrue(opened.isEmpty());
			panel.render(RobotScriptCatalog.resolveAndGroup(Collections.singletonList(
					new RobotScriptCatalog.Script("cad", "body", Optional.of("generators/missing.groovy"),
							Optional.of(() -> directory.resolve("missing.groovy").toFile()))),
					errors::add));
			Button retry = button(panel, 0);
			javafx.scene.control.Label filename = (javafx.scene.control.Label) ((VBox) content(panel).getChildren()
					.get(0)).getChildren().get(1);
			assertEquals(RobotText.text("robot.scripts.filename") + ": missing.groovy", filename.getText());
			retry.fire();
			assertEquals(RobotText.text("robot.scripts.filename") + ": missing.groovy", filename.getText());
			assertEquals(2, errors.size());
			assertTrue(opened.isEmpty());
			assertFalse(retry.isDisabled());
			retry.fire();
			assertEquals(3, errors.size());
		});
	}

	@Test
	void staleLoadCannotReplaceClearedSelectionAndInactiveTabDoesNotLoad() throws Exception {
		File source = Files.createFile(directory.resolve("controller.groovy")).toFile();
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			RobotScriptsTab panel = createPanel(workers::add, ui::add, (file, button) -> fail("Unexpected launch"),
					failure -> fail(failure));
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			CaDoodleFile project = mock(CaDoodleFile.class);
			when(project.getCsgDBinstance()).thenReturn(mock(CSGDatabaseInstance.class));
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

	@Test
	void sharedFileKeepsOnlyFirstDescriptionFilenameAndButton() throws Exception {
		File source = Files.createFile(directory.resolve("shared.groovy")).toFile().getCanonicalFile();
		List<RobotScriptCatalog.Script> references = Arrays.asList(
				new RobotScriptCatalog.Script("cad", "robot.xml", Optional.of("alias.groovy"),
						Optional.of(() -> source)),
				new RobotScriptCatalog.Script("ik", "arm", Optional.of("solver.groovy"), Optional.of(() -> source)),
				new RobotScriptCatalog.Script("ik", "leg", Optional.of("alias-again.groovy"),
						Optional.of(() -> source)));
		List<RobotScriptCatalog.ScriptFile> files = RobotScriptCatalog.resolveAndGroup(references,
				failure -> fail(failure));
		onFx(() -> {
			List<File> opened = new ArrayList<>();
			RobotScriptsTab panel = createPanel(Runnable::run, Runnable::run, (file, button) -> opened.add(file),
					failure -> fail(failure));
			panel.render(files);
			assertEquals(2, content(panel).getChildren().size());
			VBox card = (VBox) content(panel).getChildren().get(0);
			assertEquals(1L, card.getChildren().stream().filter(Button.class::isInstance).count());
			assertEquals(3, card.getChildren().size());
			javafx.scene.control.Label description = (javafx.scene.control.Label) card.getChildren().get(0);
			assertEquals(RobotText.text("robot.scripts.cad.description"), description.getText());
			assertEquals(description.getText(), button(panel, 0).getTooltip().getText());
			javafx.scene.control.Label filename = (javafx.scene.control.Label) card.getChildren().get(1);
			assertEquals(RobotText.text("robot.scripts.filename") + ": " + source.getName(), filename.getText());
			assertNull(filename.getTooltip());
			button(panel, 0).fire();
			assertEquals(Collections.singletonList(source), opened);
		});
	}

	@Test
	void successfulRetryMergesWithAnAlreadyDisplayedFile() throws Exception {
		File source = Files.createFile(directory.resolve("shared.groovy")).toFile().getCanonicalFile();
		java.util.concurrent.atomic.AtomicBoolean failing = new java.util.concurrent.atomic.AtomicBoolean(true);
		List<Exception> errors = new ArrayList<>();
		RobotScriptCatalog.Script retry = new RobotScriptCatalog.Script("ik", "arm", Optional.of("solver.groovy"),
				Optional.of(() -> {
					if (failing.get())
						throw new java.io.IOException("Offline");
					return source;
				}));
		List<RobotScriptCatalog.ScriptFile> files = RobotScriptCatalog.resolveAndGroup(Arrays.asList(
				new RobotScriptCatalog.Script("cad", "body", Optional.of(source.getName()), Optional.of(() -> source)),
				retry), errors::add);
		assertEquals(1, errors.size());
		onFx(() -> {
			List<File> opened = new ArrayList<>();
			RobotScriptsTab panel = createPanel(Runnable::run, Runnable::run, (file, button) -> opened.add(file),
					errors::add);
			panel.render(files);
			assertEquals(3, content(panel).getChildren().size());
			String initialDescription = ((javafx.scene.control.Label) ((VBox) content(panel).getChildren().get(0))
					.getChildren().get(0)).getText();
			failing.set(false);
			button(panel, 1).fire();
			assertEquals(2, content(panel).getChildren().size());
			assertEquals(3, ((VBox) content(panel).getChildren().get(0)).getChildren().size());
			assertEquals(initialDescription,
					((javafx.scene.control.Label) ((VBox) content(panel).getChildren().get(0)).getChildren().get(0))
							.getText());
			assertEquals(Collections.singletonList(source), opened);
			assertTrue(button(panel, 0).isDisabled());
			assertEquals(1, errors.size());
		});
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void preservesSuppliedTabScrollAndContentWhenRenderingAndClearing(boolean defaultServices) throws Exception {
		onFx(() -> {
			VBox content = new VBox();
			ScrollPane scroll = new ScrollPane(content);
			Tab tab = new Tab("Scripts", scroll);
			Tab head = new Tab("Options");
			Tab advanced = new Tab("Advanced");
			TabPane tabs = new TabPane(head, tab, advanced);
			RobotScriptsTab panel = defaultServices
					? new RobotScriptsTab(tab, content, Runnable::run)
					: new RobotScriptsTab(tab, content, Runnable::run, Runnable::run,
							(file, button) -> fail("Unexpected launch"), failure -> fail(failure));
			panels.add(panel);
			assertSame(tab, panel.getTab());
			assertSame(scroll, tab.getContent());
			assertSame(content, scroll.getContent());
			assertFalse(content.getChildren().isEmpty());
			render(panel, Collections.singletonList(RobotScriptCatalog.git("ik", "arm", null)));
			assertTrue(content.getChildren().get(0) instanceof VBox);
			assertTrue(button(panel, 0).isDisabled());
			panel.clear();
			assertFalse(content.getChildren().get(0) instanceof VBox);
			assertSame(scroll, tab.getContent());
			assertSame(content, scroll.getContent());
			assertEquals(Arrays.asList(head, tab, advanced), tabs.getTabs());
		});
	}

	private static RobotScriptsTab createPanel(Consumer<Runnable> worker, Consumer<Runnable> ui,
			RobotScriptsTab.Editor editor, Consumer<Exception> errors) {
		VBox content = new VBox();
		Tab tab = new Tab("Scripts", new ScrollPane(content));
		RobotScriptsTab panel = new RobotScriptsTab(tab, content, worker, ui, editor, errors);
		panels.add(panel);
		return panel;
	}

	private static void render(RobotScriptsTab panel, List<RobotScriptCatalog.Script> scripts) {
		panel.render(RobotScriptCatalog.resolveAndGroup(scripts, failure -> fail(failure)));
	}

	private static VBox content(RobotScriptsTab panel) {
		return (VBox) ((ScrollPane) panel.getTab().getContent()).getContent();
	}

	private static Button button(RobotScriptsTab panel, int row) {
		VBox card = (VBox) content(panel).getChildren().get(row);
		return (Button) card.getChildren().get(card.getChildren().size() - 1);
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
