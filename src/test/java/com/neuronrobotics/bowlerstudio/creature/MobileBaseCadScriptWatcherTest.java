package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.util.FileChangeWatcher;
import com.neuronrobotics.bowlerstudio.util.IFileChangeListener;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.common.IDeviceConnectionEventListener;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class MobileBaseCadScriptWatcherTest extends JavaFxTest {
	@TempDir
	Path directory;
	private File script;
	private MobileBaseCadManager manager;
	private MobileBase base;
	private CSGDatabaseInstance database;
	private final HashMap<String, Object> cache = new HashMap<>();
	private final AtomicInteger runs = new AtomicInteger();

	@BeforeEach
	void setup() throws Exception {
		script = directory.resolve("cad.groovy").toFile();
		write("first");
		database = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		base = mock(MobileBase.class);
		field("base", base);
		field("cadScriptCache", cache);
	}

	@AfterEach
	void cleanup() {
		FileChangeWatcher.close(script);
	}

	@Test
	void timelineManagedCadLoadsCurrentScriptWithoutAnIndependentWatcher() throws Exception {
		doReturn(false).when(manager).getAutoRegen();
		assertEquals("first", load());
		verify(base, never()).addConnectionEventListener(any(IDeviceConnectionEventListener.class));
		write("second");
		cache.clear();
		assertEquals("second", load());
		assertEquals(0, runs.get());
		verify(base, never()).addConnectionEventListener(any(IDeviceConnectionEventListener.class));
	}

	@Test
	void standaloneBowlerStudioStillRecompilesAndRegeneratesOnSave() throws Exception {
		doReturn(true).when(manager).getAutoRegen();
		assertEquals("first", load());
		IFileChangeListener changed = registeredListener();
		write("second");
		changed.onFileChange(script, null);
		assertEquals(1, runs.get());
		assertEquals("second", load());
	}

	@Test
	void existingStandaloneListenerDefersToTheTimelineAfterAutoRegenerationIsDisabled() throws Exception {
		doReturn(true).when(manager).getAutoRegen();
		assertEquals("first", load());
		IFileChangeListener changed = registeredListener();
		doReturn(false).when(manager).getAutoRegen();
		write("second");
		changed.onFileChange(script, null);
		assertEquals(0, runs.get());
		assertEquals("first", load());
		cache.clear();
		assertEquals("second", load());
		verify(base, times(1)).addConnectionEventListener(any(IDeviceConnectionEventListener.class));
	}

	private Object load() throws Exception {
		Method method = MobileBaseCadManager.class.getDeclaredMethod("scriptFromFileInfo", CSGDatabaseInstance.class,
				String.class, String[].class, Runnable.class);
		method.setAccessible(true);
		return method.invoke(manager, database, "test-limb", new String[]{directory.toString(), script.getName()},
				(Runnable) runs::incrementAndGet);
	}

	@SuppressWarnings("unchecked")
	private IFileChangeListener registeredListener() throws Exception {
		FileChangeWatcher watcher = FileChangeWatcher.watch(script);
		Field listeners = FileChangeWatcher.class.getDeclaredField("listeners");
		listeners.setAccessible(true);
		ArrayList<IFileChangeListener> registered = (ArrayList<IFileChangeListener>) listeners.get(watcher);
		assertEquals(1, registered.size());
		// Invoke the actual callback deterministically; avoid a simultaneous OS notification
		watcher.close();
		return registered.get(0);
	}

	private void write(String value) throws Exception {
		Files.write(script.toPath(), ("return '" + value + "'\n").getBytes(StandardCharsets.UTF_8));
	}

	private void field(String name, Object value) throws Exception {
		Field field = MobileBaseCadManager.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(manager, value);
	}
}
