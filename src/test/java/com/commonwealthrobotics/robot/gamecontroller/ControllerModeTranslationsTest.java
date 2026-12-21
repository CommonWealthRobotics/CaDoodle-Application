package com.commonwealthrobotics.robot.gamecontroller;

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
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.PropertyResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class ControllerModeTranslationsTest {
	private static final Path LANGUAGES = Paths.get("src/main/resources/lang");
	private static final String HINT = "robot.controller.mode.hint";
	private static final List<String> KEYS = Arrays.asList("robot.controller.mode.pose", "robot.controller.mode.drive",
			HINT, "robot.controller.mode.profileHint", "robot.controller.mode.unavailable",
			"robot.controller.inputHelp");
	private static final List<String> ENGLISH = Arrays.asList("Pose mode", "Drive mode",
			"Drive: press {0}. Pose: press {1}.", "Use the mode-switch controls defined in your controller profile.",
			"Controller mode unavailable", "Drag sticks · Hold buttons");

	@Test
	void englishLabelsMatchTheControllerContract() throws IOException {
		PropertyResourceBundle bundle = readBundle(LANGUAGES.resolve("Messages_en.properties"));
		for (int index = 0; index < KEYS.size(); index++) {
			assertEquals(ENGLISH.get(index), bundle.getString(KEYS.get(index)), KEYS.get(index));
		}
	}

	@TestFactory
	Stream<DynamicTest> everyLanguageDefinesUniqueLocalizedLabelsAndFormatsModeButtons() throws IOException {
		List<Path> bundles;
		try (Stream<Path> files = Files.list(LANGUAGES)) {
			bundles = files.filter(Files::isRegularFile)
					.filter(path -> path.getFileName().toString().startsWith("Messages_"))
					.filter(path -> path.getFileName().toString().endsWith(".properties")).sorted()
					.collect(Collectors.toList());
		}
		assertFalse(bundles.isEmpty(), "Supported language bundles must be discovered");
		return bundles.stream().map(path -> DynamicTest.dynamicTest(path.getFileName().toString(), () -> {
			PropertyResourceBundle bundle = readBundle(path);
			KeyCounts counts = new KeyCounts();
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				counts.load(reader);
			}
			String filename = path.getFileName().toString();
			for (String key : KEYS) {
				String context = filename + ": " + key;
				assertTrue(bundle.containsKey(key), context);
				assertEquals(Integer.valueOf(1), counts.occurrences.get(key), context);
				String label = bundle.getString(key);
				assertFalse(label.codePoints().allMatch(Character::isWhitespace), context);
				assertNotEquals(key, label, context);
				if (!filename.equals("Messages_en.properties")) {
					assertFalse(ENGLISH.contains(label), context + ": untranslated English label");
				}
			}
			String hint = bundle.getString(HINT);
			assertTrue(hint.contains("{0}"), filename + ": missing drive placeholder");
			assertTrue(hint.contains("{1}"), filename + ": missing pose placeholder");
			String language = filename.substring("Messages_".length(), filename.length() - ".properties".length());
			MessageFormat format = new MessageFormat(hint, Locale.forLanguageTag(language.replace('_', '-')));
			assertEquals(2, format.getFormatsByArgumentIndex().length, filename + ": hint arguments");
			String formatted = format.format(new Object[]{"X", "Y"});
			assertTrue(formatted.contains("X"), filename + ": lost drive button");
			assertTrue(formatted.contains("Y"), filename + ": lost pose button");
			assertFalse(formatted.contains("{"), filename + ": unexpanded placeholder");
			assertFalse(formatted.contains("}"), filename + ": unexpanded placeholder");
		}));
	}

	private static PropertyResourceBundle readBundle(Path path) throws IOException {
		// Read UTF-8 directly; no parent-bundle fallback
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			return new PropertyResourceBundle(reader);
		}
	}

	private static class KeyCounts extends Properties {
		private static final long serialVersionUID = 1L;
		private final Map<String, Integer> occurrences = new HashMap<>();

		@Override
		public synchronized Object put(Object key, Object value) {
			// Count parsed keys; escaped keys and alternate separators still identify duplicates
			if (KEYS.contains(key)) {
				String name = (String) key;
				occurrences.put(name, occurrences.getOrDefault(name, 0) + 1);
			}
			return super.put(key, value);
		}
	}
}
