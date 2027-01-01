package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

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

import org.junit.jupiter.api.Test;

class RobotPartsFirmwareResourcesTest {
	@Test
	void everyLocaleContainsAllTabMessagesWithoutFallbackOrDuplicateKeys() throws Exception {
		Path directory = Paths.get("src/main/resources/lang");
		PropertyResourceBundle english = bundle(directory.resolve("Messages_en.properties"));
		List<String> keys = english.keySet().stream()
				.filter(key -> key.startsWith("robot.parts.") || key.startsWith("robot.firmware."))
				.collect(Collectors.toList());
		assertTrue(keys.contains("robot.parts.title"));
		assertTrue(keys.contains("robot.firmware.tab"));
		try (Stream<Path> files = Files.list(directory)) {
			for (Path path : files.filter(p -> p.getFileName().toString().matches("Messages_.*\\.properties"))
					.collect(Collectors.toList())) {
				PropertyResourceBundle messages = bundle(path);
				List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
				for (String key : keys) {
					assertTrue(messages.containsKey(key), path + ": " + key);
					assertFalse(messages.getString(key).trim().isEmpty(), path + ": " + key);
					assertEquals(1, lines.stream().filter(line -> line.startsWith(key + "=")).count(),
							path + ": " + key);
				}
			}
		}
	}

	@Test
	void allTabAndActionIconsHaveLightAndDarkAssets() throws Exception {
		Path resources = Paths.get("src/main/resources/com/commonwealthrobotics");
		String css = new String(Files.readAllBytes(resources.resolve("stylesheet.css")), StandardCharsets.UTF_8);
		for (String name : Arrays.asList("robot-parts", "robot-firmware", "robot-firmware-folder",
				"robot-firmware-thonny")) {
			assertTrue(css.contains("." + name + "-icon"), name);
			for (String theme : Arrays.asList("light", "dark"))
				assertTrue(Files.size(resources.resolve(theme).resolve(name + ".png")) > 0, theme + ": " + name);
		}
	}

	private static PropertyResourceBundle bundle(Path path) throws Exception {
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			return new PropertyResourceBundle(reader);
		}
	}
}
