package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class CadScriptExecutionReportingTest extends JavaFxTest {
	@TempDir
	Path directory;
	private File script;
	private MobileBaseCadManager manager;
	private MobileBase base;
	private DHParameterKinematics limb;
	private CSGDatabaseInstance database;
	private final HashMap<String, Object> cache = new HashMap<>();
	private final ArrayList<ScriptErrorReporter.Failure> failures = new ArrayList<>();

	@BeforeEach
	void setup() throws Exception {
		script = directory.resolve("cad.groovy").toFile();
		database = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		base = mock(MobileBase.class);
		limb = mock(DHParameterKinematics.class);
		field("db", database);
		field("base", base);
		field("cadScriptCache", cache);
		doReturn(false).when(manager).getAutoRegen();
		when(base.getGitCadEngine()).thenReturn(location());
		when(limb.getGitCadEngine()).thenReturn(location());
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void bodyCallbackRetainsLoadedSourceAfterConfigurationChanges(boolean compiledCacheHit) throws Throwable {
		write("import com.neuronrobotics.bowlerstudio.creature.IgenerateBody\n"
				+ "def failure = new IllegalArgumentException('body callback', new IllegalStateException('body cause'))\n"
				+ "return { robot -> throw failure } as IgenerateBody\n");
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failures::add)) {
			if (compiledCacheHit)
				manager.getIgenerateBody(database, base);
			IgenerateBody generator = manager.getIgenerateBody(database, base);
			assertTrue(failures.isEmpty());
			IgenerateBody original = (IgenerateBody) cache.get(key());
			IllegalArgumentException expected = assertThrows(IllegalArgumentException.class,
					() -> original.generateBody(base));
			when(base.getGitCadEngine()).thenReturn(changedLocation());
			field("db", mock(CSGDatabaseInstance.class));
			IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
					() -> generator.generateBody(base));
			assertReported(expected, thrown);
			assertEquals("body cause", thrown.getCause().getMessage());
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void ordinaryLimbCallbackRetainsLoadedSourceAfterConfigurationChanges(boolean compiledCacheHit) throws Throwable {
		write("import com.neuronrobotics.bowlerstudio.creature.IgenerateCad\n"
				+ "def failure = new IllegalArgumentException('limb callback', new IllegalStateException('limb cause'))\n"
				+ "return { robot, index -> assert index == 3; throw failure } as IgenerateCad\n");
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failures::add)) {
			if (compiledCacheHit)
				manager.getIgenerateCad(database, limb);
			IgenerateCad generator = manager.getIgenerateCad(database, limb);
			assertFalse(generator instanceof ICachedCadGenerator);
			assertTrue(failures.isEmpty());
			IgenerateCad original = (IgenerateCad) cache.get(key());
			IllegalArgumentException expected = assertThrows(IllegalArgumentException.class,
					() -> original.generateCad(limb, 3));
			when(limb.getGitCadEngine()).thenReturn(changedLocation());
			field("db", mock(CSGDatabaseInstance.class));
			IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
					() -> generator.generateCad(limb, 3));
			assertReported(expected, thrown);
			assertEquals("limb cause", thrown.getCause().getMessage());
		}
	}

	@ParameterizedTest
	@CsvSource({"false, false", "false, true", "true, false", "true, true"})
	void cachedLimbDispatchesThreeArgumentHitAndMissWithOriginalSource(boolean compiledCacheHit,
			boolean geometryCacheHit) throws Throwable {
		write("import com.neuronrobotics.bowlerstudio.creature.ICachedCadGenerator\n"
				+ "def miss = new IllegalArgumentException('cache miss', new IllegalStateException('miss cause'))\n"
				+ "def hit = new IllegalArgumentException('cache hit', new IllegalStateException('hit cause'))\n"
				+ "return { robot, index, parts ->\n" + "  assert index == 7\n" + "  if (parts.isEmpty()) throw miss\n"
				+ "  assert parts.size() == 1\n" + "  assert parts.keySet().first().name == 'part.3mf'\n"
				+ "  assert parts.values().first() != null\n" + "  throw hit\n" + "} as ICachedCadGenerator\n");
		Map<File, CSG> parts = new HashMap<>();
		if (geometryCacheHit)
			parts.put(directory.resolve("part.3mf").toFile(), mock(CSG.class));
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failures::add)) {
			if (compiledCacheHit)
				manager.getIgenerateCad(database, limb);
			IgenerateCad loaded = manager.getIgenerateCad(database, limb);
			assertTrue(loaded instanceof ICachedCadGenerator);
			ICachedCadGenerator generator = (ICachedCadGenerator) loaded;
			assertTrue(failures.isEmpty());
			ICachedCadGenerator original = (ICachedCadGenerator) cache.get(key());
			IllegalArgumentException expected = assertThrows(IllegalArgumentException.class,
					() -> original.generateCad(limb, 7, parts));
			when(limb.getGitCadEngine()).thenReturn(changedLocation());
			field("db", mock(CSGDatabaseInstance.class));
			IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
					() -> generator.generateCad(limb, 7, parts));
			assertReported(expected, thrown);
			assertEquals(geometryCacheHit ? "cache hit" : "cache miss", thrown.getMessage());
			assertEquals(geometryCacheHit ? "hit cause" : "miss cause", thrown.getCause().getMessage());
		}
	}

	@Test
	void bedCallbackRetainsLoadedSourceAfterConfigurationChanges() throws Throwable {
		write("import com.neuronrobotics.bowlerstudio.creature.IgenerateBed\n"
				+ "def failure = new IllegalArgumentException('bed callback', new IllegalStateException('bed cause'))\n"
				+ "return [arrangeBed: { robot -> throw failure }, generateBody: { robot -> [] },\n"
				+ "  generateCad: { robot, index -> [] }] as IgenerateBed\n");
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failures::add)) {
			IgenerateBed generator = manager.getIgenerateBed();
			assertTrue(failures.isEmpty());
			IgenerateBed original = (IgenerateBed) cache.get(key());
			IllegalArgumentException expected = assertThrows(IllegalArgumentException.class,
					() -> original.arrangeBed(base));
			when(base.getGitCadEngine()).thenReturn(changedLocation());
			field("db", mock(CSGDatabaseInstance.class));
			IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
					() -> generator.arrangeBed(base));
			assertReported(expected, thrown);
			assertEquals("bed cause", thrown.getCause().getMessage());
		}
	}

	@Test
	void cachedGeneratorPreservesItsExplicitTwoArgumentOverride() throws Throwable {
		write("import com.neuronrobotics.bowlerstudio.creature.ICachedCadGenerator\n"
				+ "import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics\n"
				+ "class Generator implements ICachedCadGenerator {\n"
				+ "  final IllegalArgumentException failure = new IllegalArgumentException('two argument callback')\n"
				+ "  ArrayList generateCad(DHParameterKinematics robot, int index) {\n"
				+ "    assert index == 4; throw failure\n" + "  }\n"
				+ "  ArrayList generateCad(DHParameterKinematics robot, int index, Map parts) {\n"
				+ "    throw new AssertionError('wrong overload')\n" + "  }\n" + "}\nreturn new Generator()\n");
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failures::add)) {
			IgenerateCad generator = manager.getIgenerateCad(database, limb);
			assertTrue(generator instanceof ICachedCadGenerator);
			assertTrue(failures.isEmpty());
			IgenerateCad original = (IgenerateCad) cache.get(key());
			IllegalArgumentException expected = assertThrows(IllegalArgumentException.class,
					() -> original.generateCad(limb, 4));
			when(limb.getGitCadEngine()).thenReturn(changedLocation());
			field("db", mock(CSGDatabaseInstance.class));
			IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
					() -> generator.generateCad(limb, 4));
			assertReported(expected, thrown);
		}
	}

	@Test
	void configurationDisplayCallbacksAreNotReportedAsRobotScriptExecution() throws Throwable {
		ICadGenerator display = mock(ICadGenerator.class);
		IllegalArgumentException bodyFailure = new IllegalArgumentException("configuration body");
		IllegalArgumentException limbFailure = new IllegalArgumentException("configuration limb");
		when(display.generateBody(base)).thenThrow(bodyFailure);
		when(display.generateCad(limb, 2)).thenThrow(limbFailure);
		doReturn(true).when(manager).isConfigMode();
		doReturn(display).when(manager).getConfigurationDisplay(database);
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(failures::add)) {
			IgenerateBody body = manager.getIgenerateBody(database, base);
			IgenerateCad cad = manager.getIgenerateCad(database, limb);
			assertSame(bodyFailure, assertThrows(IllegalArgumentException.class, () -> body.generateBody(base)));
			assertSame(limbFailure, assertThrows(IllegalArgumentException.class, () -> cad.generateCad(limb, 2)));
			assertTrue(failures.isEmpty());
			assertTrue(cache.isEmpty());
		}
	}

	private void assertReported(Throwable expected, Throwable thrown) throws Exception {
		assertSame(expected, thrown);
		assertEquals(1, failures.size());
		ScriptErrorReporter.Failure failure = failures.get(0);
		assertTrue(failure.execution);
		assertSame(database, failure.database.get());
		assertEquals(script.getCanonicalFile(), failure.source.get().getCanonicalFile());
		assertSame(thrown, failure.cause);
	}

	private void write(String code) throws Exception {
		Files.write(script.toPath(), code.getBytes(StandardCharsets.UTF_8));
		assertEquals(script.getCanonicalFile(),
				ScriptingEngine.fileFromGit(directory.toString(), script.getName()).getCanonicalFile());
	}

	private String[] location() {
		return new String[]{directory.toString(), script.getName()};
	}

	private String[] changedLocation() {
		return new String[]{directory.toString(), "different-cad.groovy"};
	}

	private String key() {
		return directory.toString() + ":" + script.getName();
	}

	private void field(String name, Object value) throws Exception {
		Field field = MobileBaseCadManager.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(manager, value);
	}
}
