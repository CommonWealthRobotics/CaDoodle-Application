package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.robot.gamecontroller.ProjectControllerSettings.Selection;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import eu.mihosoft.vrl.v3d.parametrics.LengthParameter;
import eu.mihosoft.vrl.v3d.parametrics.StringParameter;

class ProjectControllerSettingsTest {
	@TempDir
	Path directory;

	@Test
	void persistsPartialMappingAndCanUpdateAfterReopeningDatabase() {
		CSGDatabaseInstance database = database("project.json");
		ProjectControllerSettings settings = new ProjectControllerSettings(database);
		assertFalse(settings.load().isPresent());
		Map<String, String> mapping = new LinkedHashMap<>();
		mapping.put("l-joy-up-down", "Y axis");
		mapping.put("a-mode", "Button 0");
		settings.save(new Selection("Pad \"one\" \\ USB", 3, mapping));
		ProjectControllerSettings reopened = new ProjectControllerSettings(database("project.json"));
		assertSelection(reopened, "Pad \"one\" \\ USB", 3, mapping);
		Map<String, String> replacement = Collections.singletonMap("r-joy-left-right", "X axis");
		reopened.save(new Selection("Another pad", 0, replacement));
		assertSelection(new ProjectControllerSettings(database("project.json")), "Another pad", 0, replacement);
	}

	@Test
	void settingsAreIsolatedBetweenProjectDatabases() {
		ProjectControllerSettings first = new ProjectControllerSettings(database("first.json"));
		ProjectControllerSettings second = new ProjectControllerSettings(database("second.json"));
		Map<String, String> firstMapping = Collections.singletonMap("a-mode", "Button 0");
		Map<String, String> secondMapping = Collections.singletonMap("a-mode", "Button 7");
		first.save(new Selection("Same pad", 1, firstMapping));
		assertFalse(second.load().isPresent());
		second.save(new Selection("Same pad", 1, secondMapping));
		assertSelection(first, "Same pad", 1, firstMapping);
		assertSelection(new ProjectControllerSettings(database("first.json")), "Same pad", 1, firstMapping);
		assertSelection(new ProjectControllerSettings(database("second.json")), "Same pad", 1, secondMapping);
	}

	@Test
	void emptyMappingIsValidAndSelectionMakesAnImmutableCopy() {
		Map<String, String> mapping = new LinkedHashMap<>();
		mapping.put("start", "button");
		Selection selection = new Selection("pad", 0, mapping);
		mapping.clear();
		assertEquals(Collections.singletonMap("start", "button"), selection.getMapping());
		assertThrows(UnsupportedOperationException.class, () -> selection.getMapping().put("select", "other"));
		ProjectControllerSettings settings = new ProjectControllerSettings(database("empty.json"));
		settings.save(new Selection("pad", 0, Collections.emptyMap()));
		assertSelection(new ProjectControllerSettings(database("empty.json")), "pad", 0, Collections.emptyMap());
	}

	@Test
	void invalidPersistedDataIsIgnored() {
		String[] invalid = {"not json", "null", "[]", "{}", "{\"name\":\"pad\",\"index\":\"0\"}",
				"{\"name\":null,\"index\":\"0\",\"mapping\":{}}", "{\"name\":7,\"index\":\"0\",\"mapping\":{}}",
				"{\"name\":\" \",\"index\":\"0\",\"mapping\":{}}", "{\"name\":\"pad\",\"index\":0,\"mapping\":{}}",
				"{\"name\":\"pad\",\"index\":\"-1\",\"mapping\":{}}",
				"{\"name\":\"pad\",\"index\":\"1.5\",\"mapping\":{}}",
				"{\"name\":\"pad\",\"index\":\"2147483648\",\"mapping\":{}}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":null}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":[]}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":{\"unknown\":\"axis\"}}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":{\"start\":null}}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":{\"start\":1}}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":{\"start\":\" \"}}",
				"{\"name\":\"pad\",\"index\":\"0\",\"mapping\":{\"start\":\"axis\",\"select\":\"axis\"}}"};
		for (int index = 0; index < invalid.length; index++) {
			CSGDatabaseInstance database = database("invalid-" + index + ".json");
			new StringParameter(database, ProjectControllerSettings.KEY, invalid[index], new ArrayList<String>());
			assertFalse(new ProjectControllerSettings(database).load().isPresent(), invalid[index]);
		}
	}

	@Test
	void nonStringParameterIsIgnoredAndCanBeReplacedByValidSettings() {
		CSGDatabaseInstance database = database("numeric.json");
		new LengthParameter(database, ProjectControllerSettings.KEY, 5.0, new ArrayList<Double>());
		ProjectControllerSettings settings = new ProjectControllerSettings(database);
		assertFalse(settings.load().isPresent());
		settings.save(new Selection("pad", 0, Collections.emptyMap()));
		assertSelection(new ProjectControllerSettings(database("numeric.json")), "pad", 0, Collections.emptyMap());
	}

	@Test
	void rejectsInvalidSelectionsBeforePersistence() {
		assertThrows(IllegalArgumentException.class, () -> new Selection(" ", 0, Collections.emptyMap()));
		assertThrows(IllegalArgumentException.class, () -> new Selection("pad", -1, Collections.emptyMap()));
		assertThrows(NullPointerException.class, () -> new Selection(null, 0, Collections.emptyMap()));
		assertThrows(NullPointerException.class, () -> new Selection("pad", 0, null));
		assertThrows(IllegalArgumentException.class,
				() -> new Selection("pad", 0, Collections.singletonMap("unknown", "raw")));
		assertThrows(IllegalArgumentException.class,
				() -> new Selection("pad", 0, Collections.singletonMap("start", " ")));
		assertThrows(IllegalArgumentException.class,
				() -> new Selection("pad", 0, Collections.singletonMap("start", null)));
		Map<String, String> duplicate = new LinkedHashMap<>();
		duplicate.put("start", "same raw");
		duplicate.put("select", "same raw");
		assertThrows(IllegalArgumentException.class, () -> new Selection("pad", 0, duplicate));
	}

	@Test
	void persistenceFailureIsReportedToTheConnectionFlow() throws Exception {
		CSGDatabaseInstance database = database("unwritable.json");
		Path file = directory.resolve("unwritable.json");
		java.nio.file.Files.delete(file);
		java.nio.file.Files.createDirectory(file);
		ProjectControllerSettings settings = new ProjectControllerSettings(database);
		assertThrows(IllegalStateException.class, () -> settings.save(new Selection("pad", 0, Collections.emptyMap())));
	}

	private CSGDatabaseInstance database(String name) {
		return new CSGDatabaseInstance(directory.resolve(name).toFile());
	}

	private static void assertSelection(ProjectControllerSettings settings, String name, int index,
			Map<String, String> mapping) {
		assertTrue(settings.load().isPresent());
		Selection selection = settings.load().get();
		assertEquals(name, selection.getDeviceName());
		assertEquals(index, selection.getDeviceIndex());
		assertEquals(mapping, selection.getMapping());
	}
}
