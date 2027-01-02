package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.creature.ICadGenerator;
import com.neuronrobotics.bowlerstudio.creature.IMobileBaseUI;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.application.Platform;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.scene.control.TextArea;

class ScriptErrorRoutesTest extends JavaFxTest {
	@TempDir
	Path directory;

	@Test
	void realGroovyCompilationAndExecutionFailuresReachPanelAndStillThrow() throws Exception {
		CSGDatabaseInstance database = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		AtomicReference<ScriptErrorPanel> panel = new AtomicReference<>();
		File script = directory.resolve("broken.groovy").toFile();
		onFx(() -> panel.set(listedPanel(database, script)));
		try {
			Files.write(script.toPath(), "def broken = {".getBytes(StandardCharsets.UTF_8));
			Exception compilation = assertThrows(Exception.class,
					() -> ScriptingEngine.inlineFileScriptRun(database, script, null));
			onFx(() -> {
				String text = trace(panel.get()).getText();
				assertTrue(text.contains(script.getAbsolutePath()));
				assertTrue(text.contains(compilation.getClass().getName()));
			});
			Files.write(script.toPath(), ("throw new IllegalArgumentException('runtime failure', "
					+ "new IllegalStateException('underlying cause'))").getBytes(StandardCharsets.UTF_8));
			IllegalArgumentException runtime = assertThrows(IllegalArgumentException.class,
					() -> ScriptingEngine.inlineFileScriptRun(database, script, null));
			onFx(() -> {
				String text = trace(panel.get()).getText();
				assertTrue(text.contains("IllegalArgumentException: runtime failure"));
				assertTrue(text.contains("Caused by: java.lang.IllegalStateException: underlying cause"));
				assertTrue(text.contains(runtime.getStackTrace()[0].toString()));
			});
		} finally {
			onFx(() -> panel.get().close());
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void onlyRobotCadExecutionReportsTraceWhileConfigurationErrorsStillReachUi(boolean configurationMode)
			throws Exception {
		CSGDatabaseInstance database = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		MobileBaseCadManager manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		MobileBase base = mock(MobileBase.class);
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getDhLink(0)).thenReturn(mock(com.neuronrobotics.sdk.addons.kinematics.DHLink.class));
		set(manager, "db", database);
		set(manager, "base", base);
		set(manager, "DHtoCadMap", new java.util.HashMap<>());
		set(manager, "allCad", new ArrayList<>());
		set(manager, "pi", new SimpleDoubleProperty());
		set(manager, "configMode", configurationMode);
		set(manager, "cadScriptCache", new java.util.HashMap<>());
		set(manager, "configDisplayData", new String[]{"local", "cad.groovy"});
		File script = directory.resolve("cad.groovy").toFile();
		Files.write(script.toPath(), ("import com.neuronrobotics.bowlerstudio.creature.IgenerateCad\n"
				+ "return { limb, index -> throw new IllegalArgumentException('CAD generation failed') } as IgenerateCad\n")
				.getBytes(StandardCharsets.UTF_8));
		when(limb.getGitCadEngine()).thenReturn(new String[]{directory.toString(), script.getName()});
		doReturn(script).when(manager).getCadScriptFromLimnb(limb);
		ICadGenerator generator = mock(ICadGenerator.class);
		IllegalArgumentException failure = new IllegalArgumentException("CAD generation failed");
		when(generator.generateCad(limb, 0)).thenThrow(failure);
		IMobileBaseUI delegate = mock(IMobileBaseUI.class);
		manager.setUi(delegate);
		AtomicReference<ScriptErrorPanel> panel = new AtomicReference<>();
		onFx(() -> panel.set(listedPanel(database, script)));
		Field configuration = MobileBaseCadManager.class.getDeclaredField("cadEngineConfiguration");
		configuration.setAccessible(true);
		Object previous = configuration.get(null);
		try {
			configuration.set(null, generator);
			manager.generateCad(database, limb);
			verify(delegate, atLeastOnce()).highlightException(eq(script), any(Throwable.class));
			onFx(() -> {
				String text = trace(panel.get()).getText();
				if (configurationMode)
					assertTrue(text.isEmpty());
				else {
					assertTrue(text.contains(script.getAbsolutePath()));
					assertTrue(text.contains("IllegalArgumentException: CAD generation failed"));
					assertEquals(text.indexOf("IllegalArgumentException:"),
							text.lastIndexOf("IllegalArgumentException:"));
				}
			});
		} finally {
			configuration.set(null, previous);
			onFx(() -> panel.get().close());
		}
	}

	@Test
	void controllerCallbacksCarryTheirOriginalScriptAndProject() throws Exception {
		CSGDatabaseInstance database = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		File source = directory.resolve("controller.groovy").toFile();
		String code = "import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent\n"
				+ "class Mapping implements IGameControlEvent, Runnable, AutoCloseable {\n"
				+ "void onEvent(String name, float value) { throw new IllegalStateException('event failure') }\n"
				+ "void run() { throw new IllegalStateException('tick failure') }\n"
				+ "void reset() { throw new IllegalStateException('reset failure') }\n"
				+ "boolean isMoving() { false }\n"
				+ "void close() { throw new IllegalStateException('close failure') }\n" + "}\nreturn new Mapping()\n";
		Files.write(source.toPath(), code.getBytes(StandardCharsets.UTF_8));
		AtomicReference<ScriptErrorPanel> panel = new AtomicReference<>();
		onFx(() -> panel.set(listedPanel(database, source)));
		try {
			com.commonwealthrobotics.robot.gamecontroller.ControllerMapping mapping = com.commonwealthrobotics.robot.gamecontroller.GroovyControllerMapping
					.load(source, mock(MobileBase.class), database);
			assertThrows(IllegalStateException.class, () -> mapping.onEvent("x", 1));
			assertThrows(IllegalStateException.class, mapping::run);
			assertThrows(IllegalStateException.class, mapping::reset);
			assertThrows(IllegalStateException.class, mapping::close);
			onFx(() -> {
				String text = trace(panel.get()).getText();
				assertTrue(text.contains(source.getName()));
				for (String callback : new String[]{"event", "tick", "reset", "close"})
					assertTrue(text.contains(callback + " failure"));
			});
		} finally {
			onFx(() -> panel.get().close());
		}
	}

	@Test
	void uiHighlightingWithAListedSourceIsNotScriptExecution() throws Exception {
		CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
		File source = directory.resolve("cad.groovy").toFile();
		MobileBaseCadManager manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		set(manager, "db", database);
		IMobileBaseUI delegate = mock(IMobileBaseUI.class);
		manager.setUi(delegate);
		AtomicReference<ScriptErrorPanel> panel = new AtomicReference<>();
		onFx(() -> panel.set(listedPanel(database, source)));
		try {
			RuntimeException failure = new RuntimeException("Mesh display failed");
			manager.getUi().highlightException(source, failure);
			verify(delegate).highlightException(source, failure);
			onFx(() -> assertTrue(trace(panel.get()).getText().isEmpty()));
		} finally {
			onFx(() -> panel.get().close());
		}
	}

	@Test
	void subscriberFailureDoesNotReplaceScriptExceptionOrSkipUiDelegate() throws Exception {
		CSGDatabaseInstance database = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		File script = directory.resolve("throw.groovy").toFile();
		Files.write(script.toPath(), "throw new IllegalArgumentException('original')".getBytes(StandardCharsets.UTF_8));
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failure -> {
			throw new AssertionError("subscriber failure");
		})) {
			IllegalArgumentException original = assertThrows(IllegalArgumentException.class,
					() -> ScriptingEngine.inlineFileScriptRun(database, script, null));
			assertEquals("original", original.getMessage());
			MobileBaseCadManager manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
			set(manager, "db", database);
			IMobileBaseUI delegate = mock(IMobileBaseUI.class);
			manager.setUi(delegate);
			manager.getUi().highlightException(script, original);
			verify(delegate).highlightException(script, original);
		}
	}

	@Test
	void managerUiReportsCurrentDatabaseAfterDatabaseChanges() throws Exception {
		MobileBaseCadManager manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		CSGDatabaseInstance first = mock(CSGDatabaseInstance.class);
		CSGDatabaseInstance second = mock(CSGDatabaseInstance.class);
		set(manager, "db", first);
		manager.setUi(mock(IMobileBaseUI.class));
		set(manager, "db", second);
		AtomicReference<ScriptErrorReporter.Failure> received = new AtomicReference<>();
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(received::set)) {
			manager.getUi().highlightException(null, new IllegalStateException("changed database"));
			assertSame(second, received.get().database.get());
		}
	}

	private static ScriptErrorPanel listedPanel(CSGDatabaseInstance database, File source) {
		ScriptErrorPanel panel = new ScriptErrorPanel(Platform::runLater, () -> Optional.of(database));
		RobotScriptCatalog.Script script = new RobotScriptCatalog.Script("cad", "robot", Optional.of(source.getName()),
				Optional.of(() -> source));
		panel.setScripts(Collections.singletonList(
				new RobotScriptCatalog.ScriptFile(Collections.singletonList(script), Optional.of(source))));
		return panel;
	}

	private static TextArea trace(ScriptErrorPanel panel) {
		return (TextArea) panel.getChildren().get(1);
	}

	private static void set(Object target, String name, Object value) throws Exception {
		Field field = MobileBaseCadManager.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
