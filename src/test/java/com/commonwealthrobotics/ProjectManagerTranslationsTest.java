package com.commonwealthrobotics;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.PropertyResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class ProjectManagerTranslationsTest {
	private static final List<String> KEYS = Arrays.asList("projectmanager.search", "projectmanager.sort_recent",
			"projectmanager.sort_created");

	@Test
	void everyLanguageDefinesUniqueLocalizedProjectManagerLabels() throws Exception {
		Path directory = Paths.get("src/main/resources/lang");
		PropertyResourceBundle english = readBundle(directory.resolve("Messages_en.properties"));
		List<Path> bundles;
		try (Stream<Path> files = Files.list(directory)) {
			bundles = files.filter(path -> path.getFileName().toString().startsWith("Messages_"))
					.filter(path -> path.getFileName().toString().endsWith(".properties")).sorted()
					.collect(Collectors.toList());
		}
		assertFalse(bundles.isEmpty(), "Supported language bundles must be discovered");
		for (Path path : bundles) {
			PropertyResourceBundle bundle = readBundle(path);
			KeyCounts counts = new KeyCounts();
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				counts.load(reader);
			}
			for (String key : KEYS) {
				String context = path.getFileName() + ": " + key;
				assertTrue(bundle.containsKey(key), context);
				assertEquals(Integer.valueOf(1), counts.occurrences.get(key), context);
				String label = bundle.getString(key);
				assertFalse(label.codePoints().allMatch(Character::isWhitespace), context);
				assertNotEquals(key, label, context);
				if (!path.getFileName().toString().equals("Messages_en.properties")) {
					assertNotEquals(english.getString(key), label, context);
				}
			}
		}
	}

	private static PropertyResourceBundle readBundle(Path path) throws IOException {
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
