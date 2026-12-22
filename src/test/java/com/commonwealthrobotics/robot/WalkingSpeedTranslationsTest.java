package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.PropertyResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class WalkingSpeedTranslationsTest {
	private static final Path LANGUAGES = Paths.get("src/main/resources/lang");
	private static final List<String> KEYS = Arrays.asList("robot.controller.speed.label",
			"robot.controller.speed.invalid", "robot.controller.speed.unsupported");

	@TestFactory
	Stream<DynamicTest> walkingSpeedMessagesAreTranslatedInEveryBundle() throws IOException {
		PropertyResourceBundle english = readBundle(LANGUAGES.resolve("Messages_en.properties"));
		List<Path> paths;
		try (Stream<Path> files = Files.list(LANGUAGES)) {
			paths = files.filter(path -> path.getFileName().toString().startsWith("Messages_"))
					.filter(path -> path.getFileName().toString().endsWith(".properties")).sorted()
					.collect(Collectors.toList());
		}
		assertTrue(paths.size() >= 61, "All existing language bundles must be checked");
		return paths.stream().map(path -> DynamicTest.dynamicTest(path.getFileName().toString(), () -> {
			PropertyResourceBundle bundle = readBundle(path);
			List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
			for (String key : KEYS) {
				String context = path.getFileName() + ": " + key;
				assertTrue(bundle.containsKey(key), context);
				String value = bundle.getString(key);
				assertFalse(value.codePoints().allMatch(Character::isWhitespace), context);
				assertNotEquals(key, value, context);
				assertEquals(1L, lines.stream().filter(line -> line.startsWith(key + "=")).count(), context);
				if (!path.getFileName().toString().equals("Messages_en.properties")) {
					assertNotEquals(english.getString(key), value, context);
				}
			}
			assertTrue(bundle.getString("robot.controller.speed.label").contains("m/s"),
					"Walking speed must display its unit");
		}));
	}

	@Test
	void englishMessagesMatchTheRequestedCopy() throws IOException {
		PropertyResourceBundle english = readBundle(LANGUAGES.resolve("Messages_en.properties"));
		assertEquals("Walking speed (m/s)", english.getString("robot.controller.speed.label"));
		assertEquals("Enter a finite number greater than zero.", english.getString("robot.controller.speed.invalid"));
		assertEquals("This controller script does not support the walking speed setting.",
				english.getString("robot.controller.speed.unsupported"));
	}

	private static PropertyResourceBundle readBundle(Path path) throws IOException {
		// Load directly; locale fallback must not conceal missing translations
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			return new PropertyResourceBundle(reader);
		}
	}
}
