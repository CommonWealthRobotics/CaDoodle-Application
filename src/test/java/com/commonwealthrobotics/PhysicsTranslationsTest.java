package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

class PhysicsTranslationsTest {
	private static final List<String> KEYS = Arrays.asList("physics.start", "physics.resume", "physics.pause",
			"physics.step", "physics.stop", "physics.status.stopped", "physics.status.starting",
			"physics.status.running", "physics.status.paused", "physics.status.error", "physics.error");
	private static final List<String> ENGLISH_VALUES = Arrays.asList("Start", "Resume", "Pause", "Step forward", "Stop",
			"Physics stopped", "Starting physics", "Physics running", "Physics paused", "Physics unavailable",
			"The physics simulation could not run.");

	@TestFactory
	Stream<DynamicTest> physicsControlsHaveLabelsInEveryLanguage() throws Exception {
		List<Path> bundles;
		try (Stream<Path> files = Files.list(Paths.get("src/main/resources/lang"))) {
			bundles = files.filter(path -> path.getFileName().toString().startsWith("Messages_"))
					.filter(path -> path.getFileName().toString().endsWith(".properties")).sorted()
					.collect(Collectors.toList());
		}
		assertFalse(bundles.isEmpty(), "Language bundles must exist");
		assertTrue(bundles.stream().anyMatch(path -> path.getFileName().toString().equals("Messages_en.properties")),
				"English bundle must exist");
		return bundles.stream().map(path -> DynamicTest.dynamicTest(path.getFileName().toString(), () -> {
			Properties properties = new Properties();
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				properties.load(reader);
			}
			for (int index = 0; index < KEYS.size(); index++) {
				String key = KEYS.get(index);
				assertTrue(properties.containsKey(key), key);
				String value = properties.getProperty(key);
				assertFalse(value.codePoints().allMatch(Character::isWhitespace), key);
				assertNotEquals(key, value);
				if (path.getFileName().toString().equals("Messages_en.properties")) {
					assertEquals(ENGLISH_VALUES.get(index), value, key);
				}
			}
		}));
	}
}
