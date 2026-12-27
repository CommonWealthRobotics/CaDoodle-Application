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

class RobotScriptsResourcesTest {
    @Test
    void scriptsMessagesExistWithoutFallbackInEveryLanguage() throws Exception {
        Path directory = Paths.get("src/main/resources/lang");
        List<Path> bundles;
        try (Stream<Path> files = Files.list(directory)) {
            bundles = files.filter(p -> p.getFileName().toString().matches("Messages_.*\\.properties"))
                    .collect(Collectors.toList());
        }
        List<String> keys = Arrays.asList("tab", "controller", "controller.description", "cad", "cad.description",
                "walking", "walking.description", "ik", "ik.description", "filename", "unavailable", "eclipse",
                "eclipse.tooltip");
        PropertyResourceBundle english = bundle(directory.resolve("Messages_en.properties"));
        for (Path path : bundles) {
            PropertyResourceBundle messages = bundle(path);
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String suffix : keys) {
                String key = "robot.scripts." + suffix;
                String context = path.getFileName() + ": " + key;
                assertTrue(messages.containsKey(key), context);
                assertFalse(messages.getString(key).trim().isEmpty(), context);
                assertEquals(1L, lines.stream().filter(line -> line.startsWith(key + "=")).count(), context);
                if (!path.getFileName().toString().equals("Messages_en.properties")
                        && (suffix.endsWith(".description") || suffix.endsWith(".tooltip"))) {
                    assertNotEquals(english.getString(key), messages.getString(key), context);
                }
            }
        }
    }

    @Test
    void scriptIconsResolveFromTheApplicationStylesheet() throws Exception {
        Path resources = Paths.get("src/main/resources/com/commonwealthrobotics");
        String css = new String(Files.readAllBytes(resources.resolve("stylesheet.css")), StandardCharsets.UTF_8);
        for (String style : Arrays.asList("robot-scripts-icon", "robot-script-eclipse-icon")) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\." + style
                    + "\\s*\\{\\s*-fx-image:\\s*url\\(\"([^\"]+)\"\\)").matcher(css);
            assertTrue(matcher.find(), style);
            assertTrue(Files.isRegularFile(resources.resolve(matcher.group(1))), style);
            assertFalse(matcher.find(), "Duplicate icon rule: " + style);
        }
    }

    private static PropertyResourceBundle bundle(Path path) throws Exception {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return new PropertyResourceBundle(reader);
        }
    }
}
