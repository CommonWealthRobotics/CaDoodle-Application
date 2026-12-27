package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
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
import org.junit.jupiter.api.Test;

class HardwareControllerTranslationsTest {
	@Test
	void everyLocaleIncludesWizardAndConnectionInstructions() throws Exception {
		List<Path> bundles;
		try (Stream<Path> files = Files.list(Paths.get("src/main/resources/lang"))) {
			bundles = files.filter(path -> path.getFileName().toString().startsWith("Messages_"))
					.filter(path -> path.toString().endsWith(".properties")).collect(Collectors.toList());
		}
		assertFalse(bundles.isEmpty());
		for (Path bundle : bundles) {
			Properties properties = new Properties();
			try (Reader reader = Files.newBufferedReader(bundle, StandardCharsets.UTF_8)) {
				properties.load(reader);
			}
			for (String suffix : Arrays.asList("title", "connect", "disconnect", "choose", "none", "error",
					"instructions", "complete", "save", "reset", "cancel")) {
				String key = "robot.controller.hardware." + suffix;
				assertTrue(properties.containsKey(key), bundle + ": " + key);
				assertFalse(properties.getProperty(key).trim().isEmpty(), bundle + ": " + key);
			}
		}
	}
}
