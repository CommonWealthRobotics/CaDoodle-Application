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
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.neuronrobotics.bowlerstudio.creature.LimbType;

class RobotTranslationsTest {
	private static final Path LANGUAGES = Paths.get("src/main/resources/lang");

	@TestFactory
	Stream<DynamicTest> robotMessagesAreCompleteAndUsableInEveryBundle() throws IOException {
		ResourceBundle english = readBundle("en");
		List<String> keys = english.keySet().stream().filter(key -> key.startsWith("robot.")).sorted()
				.collect(Collectors.toList());
		assertFalse(keys.isEmpty(), "English robot messages must exist");
		List<Path> paths;
		try (Stream<Path> files = Files.list(LANGUAGES)) {
			paths = files.filter(path -> path.getFileName().toString().startsWith("Messages_"))
					.filter(path -> path.getFileName().toString().endsWith(".properties")).sorted()
					.collect(Collectors.toList());
		}
		assertFalse(paths.isEmpty(), "Language bundles must exist");
		return paths.stream().map(path -> DynamicTest.dynamicTest(path.getFileName().toString(), () -> {
			String filename = path.getFileName().toString();
			String language = filename.substring("Messages_".length(), filename.length() - ".properties".length());
			ResourceBundle bundle = readBundle(language);
			for (String key : keys) {
				assertTrue(bundle.containsKey(key), filename + ": missing " + key);
				assertFalse(bundle.getString(key).codePoints().allMatch(Character::isWhitespace),
						filename + ": blank " + key);
				int argumentCount = new MessageFormat(english.getString(key), Locale.ENGLISH)
						.getFormatsByArgumentIndex().length;
				if (argumentCount > 0) {
					assertEquals(argumentCount, new MessageFormat(bundle.getString(key), bundle.getLocale())
							.getFormatsByArgumentIndex().length, key + ": argument count");
					Object[] arguments = new Object[argumentCount];
					for (int index = 0; index < argumentCount; index++) {
						arguments[index] = "ARGUMENT_" + index + "_O'Brien_{unchanged}";
					}
					String formatted = RobotText.text(bundle, key, arguments);
					for (int index = 0; index < argumentCount; index++) {
						assertTrue(formatted.contains((String) arguments[index]), key + ": lost argument " + index);
						assertFalse(formatted.contains("{" + index + "}"), key + ": unexpanded placeholder");
					}
				}
			}
			for (LimbType type : LimbType.values()) {
				String key = "robot.limb." + type.name();
				assertTrue(bundle.containsKey(key), "Missing limb type: " + key);
				assertFalse(bundle.getString(key).codePoints().allMatch(Character::isWhitespace), key);
			}
			assertTrue(bundle.containsKey("robot.controller.microbitElecfreak"));
			assertEquals("Micro:BIT ElecFreak", RobotText.text(bundle, "robot.controller.microbitElecfreak"));
			String blocked = RobotText.text(bundle, "robot.placement.blocked");
			String allowed = RobotText.text(bundle, "robot.placement.powerWarning");
			assertNotEquals(blocked, allowed, "Blocked placement and allowed power warning must differ");
			assertThreeLines(blocked);
			assertThreeLines(allowed);
		}));
	}

	@Test
	void frenchMessagesLocalizeTypesWithoutChangingConfiguredNames() throws IOException {
		assertLocalizedFormatting("fr");
	}

	@Test
	void japaneseMessagesLocalizeTypesWithoutChangingConfiguredNames() throws IOException {
		assertLocalizedFormatting("ja");
	}

	private static void assertLocalizedFormatting(String language) throws IOException {
		ResourceBundle english = readBundle("en");
		ResourceBundle translated = readBundle(language);
		for (String key : Arrays.asList("robot.noBuilder", "robot.noControllers", "robot.option.add",
				"robot.type.controller", "robot.feature.servoChannels", "robot.feature.unavailable")) {
			assertNotEquals(RobotText.text(english, key), RobotText.text(translated, key), key);
		}
		String feature = RobotText.text(translated, "robot.feature.servoChannels");
		String provided = RobotText.text(translated, "robot.feature.provided", feature, "12");
		assertTrue(provided.contains(feature));
		assertTrue(provided.contains("12"));
		assertNotEquals(RobotText.text(english, "robot.feature.provided", feature, "12"), provided);
		for (LimbType type : LimbType.values()) {
			String key = "robot.limb." + type.name();
			String localizedType = RobotText.text(translated, key);
			assertNotEquals(RobotText.text(english, key), localizedType, key);
			for (String configuredName : Arrays.asList("Left arm", "O'Brien's {0} limb", "左腕 – Épaule",
					"  Custom (A)  ")) {
				String description = RobotText.text(translated, "robot.option.description", configuredName,
						localizedType);
				assertTrue(description.contains(configuredName),
						"Configured name must remain verbatim: " + configuredName);
				assertTrue(description.contains(localizedType), "Description must include the localized type");
			}
		}
	}

	private static void assertThreeLines(String message) {
		String[] lines = message.split("\\R", -1);
		assertEquals(3, lines.length, "Placement messages must have three logical lines");
		for (String line : lines) {
			assertFalse(line.codePoints().allMatch(Character::isWhitespace),
					"Placement message lines must not be blank");
		}
	}

	private static ResourceBundle readBundle(String language) throws IOException {
		Locale locale = Locale.forLanguageTag(language.replace('_', '-'));
		try (Reader reader = Files.newBufferedReader(LANGUAGES.resolve("Messages_" + language + ".properties"),
				StandardCharsets.UTF_8)) {
			// Direct property loading prevents parent-bundle fallback from hiding missing translations
			return new PropertyResourceBundle(reader) {
				@Override
				public Locale getLocale() {
					return locale;
				}
			};
		}
	}
}
