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
        onFx(() -> panel.set(new ScriptErrorPanel(Platform::runLater, () -> Optional.of(database))));
        try {
            File script = directory.resolve("broken.groovy").toFile();
            Files.write(script.toPath(), "def broken = {".getBytes(StandardCharsets.UTF_8));
            Exception compilation = assertThrows(Exception.class, () -> ScriptingEngine.inlineFileScriptRun(database, script, null));
            onFx(() -> {
                String text = trace(panel.get()).getText();
                assertTrue(text.contains(script.getAbsolutePath()));
                assertTrue(text.contains(compilation.getClass().getName()));
            });
            Files.write(script.toPath(), ("throw new IllegalArgumentException('runtime failure', "
                    + "new IllegalStateException('underlying cause'))").getBytes(StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class, () -> ScriptingEngine.inlineFileScriptRun(database, script, null));
            onFx(() -> {
                String text = trace(panel.get()).getText();
                assertTrue(text.contains("IllegalArgumentException: runtime failure"));
                assertTrue(text.contains("Caused by: java.lang.IllegalStateException: underlying cause"));
                assertTrue(text.contains("broken.groovy:"));
            });
        } finally {
            onFx(() -> panel.get().close());
        }
    }

    @Test
    void actualCadGenerationCatchReportsTraceAndPreservesUiDelegate() throws Exception {
        CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
        MobileBaseCadManager manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
        MobileBase base = mock(MobileBase.class);
        DHParameterKinematics limb = mock(DHParameterKinematics.class);
        when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
        when(limb.getNumberOfLinks()).thenReturn(1);
        set(manager, "db", database);
        set(manager, "base", base);
        set(manager, "pi", new SimpleDoubleProperty());
        set(manager, "configMode", true);
        set(manager, "configDisplayData", new String[]{"local", "cad.groovy"});
        File script = directory.resolve("cad.groovy").toFile();
        doReturn(script).when(manager).getCadScriptFromLimnb(limb);
        ICadGenerator generator = mock(ICadGenerator.class);
        IllegalArgumentException failure = new IllegalArgumentException("CAD generation failed");
        when(generator.generateCad(limb, 0)).thenThrow(failure);
        IMobileBaseUI delegate = mock(IMobileBaseUI.class);
        manager.setUi(delegate);
        AtomicReference<ScriptErrorPanel> panel = new AtomicReference<>();
        onFx(() -> panel.set(new ScriptErrorPanel(Platform::runLater, () -> Optional.of(database))));
        Field configuration = MobileBaseCadManager.class.getDeclaredField("cadEngineConfiguration");
        configuration.setAccessible(true);
        Object previous = configuration.get(null);
        try {
            configuration.set(null, generator);
            manager.generateCad(database, limb);
            verify(delegate, atLeastOnce()).highlightException(script, failure);
            onFx(() -> {
                String text = trace(panel.get()).getText();
                assertTrue(text.contains(script.getAbsolutePath()));
                assertTrue(text.contains("IllegalArgumentException: CAD generation failed"));
                assertEquals(text.indexOf("IllegalArgumentException:"), text.lastIndexOf("IllegalArgumentException:"));
            });
        } finally {
            configuration.set(null, previous);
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
