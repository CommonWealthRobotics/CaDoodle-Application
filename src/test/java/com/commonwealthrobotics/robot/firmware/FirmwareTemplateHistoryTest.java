package com.commonwealthrobotics.robot.firmware;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareTemplateHistory;

class FirmwareTemplateHistoryTest {
	@TempDir
	Path temporary;

	@Test
	void recognizesOnlyDeclaredHistoricalBytesWithoutModifyingFiles() throws Exception {
		Path source = write("Firmware/Controller/main.py", "new script");
		Path destination = write("export/Controller/main.py", "old script");
		history("{\"Controller/main.py\":[\"" + digest("another old script") + "\",\"" + digest("old script") + "\"]}");
		FirmwareTemplateHistory history = FirmwareTemplateHistory.load(source.getParent());
		assertTrue(history.mayReplace(source, destination));
		assertEquals("old script", new String(Files.readAllBytes(destination), StandardCharsets.UTF_8));
		Files.write(destination, "old script\n# user edit".getBytes(StandardCharsets.UTF_8));
		assertFalse(history.mayReplace(source, destination));
		Files.write(destination, Files.readAllBytes(source));
		assertFalse(history.mayReplace(source, destination));
		assertFalse(Files.exists(destination.getParent().resolve("template-history.json")));
	}

	@Test
	void absentHistoryPreservesExistingFilesEvenWhenTheyMatchTheSource() throws Exception {
		Path source = write("Firmware/Controller/main.py", "same script");
		Path destination = write("export/main.py", "same script");
		assertFalse(FirmwareTemplateHistory.load(source.getParent()).mayReplace(source, destination));
	}

	@Test
	void historyUsesRoleAndPortableRelativePathWithoutCrossFileMatches() throws Exception {
		Path controller = write("Firmware/Controller/main.py", "new controller");
		Path robot = write("Firmware/Robot/main.py", "new robot");
		Path nested = write("Firmware/Controller/lib/protocol.py", "new protocol");
		Path unlisted = write("Firmware/Controller/controller.py", "new runtime");
		Path destination = write("export/main.py", "old controller");
		history("{\"Controller/main.py\":[\"" + digest("old controller") + "\"]," + "\"Robot/main.py\":[\""
				+ digest("old robot") + "\"]," + "\"Controller/lib/protocol.py\":[\"" + digest("old protocol")
				+ "\"]}");
		FirmwareTemplateHistory controllerHistory = FirmwareTemplateHistory.load(controller.getParent());
		FirmwareTemplateHistory robotHistory = FirmwareTemplateHistory.load(robot.getParent());
		assertTrue(controllerHistory.mayReplace(controller, destination));
		assertFalse(robotHistory.mayReplace(robot, destination));
		assertFalse(controllerHistory.mayReplace(nested, destination));
		assertFalse(controllerHistory.mayReplace(unlisted, destination));
		Files.write(destination, "old protocol".getBytes(StandardCharsets.UTF_8));
		assertTrue(controllerHistory.mayReplace(nested, destination));
		assertFalse(controllerHistory.mayReplace(controller, destination));
		Files.write(destination, "old robot".getBytes(StandardCharsets.UTF_8));
		assertTrue(robotHistory.mayReplace(robot, destination));
		assertThrows(IOException.class, () -> controllerHistory.mayReplace(robot, destination));
	}

	@Test
	void acceptsEmptyMapsAndListsAndCaseInsensitiveHex() throws Exception {
		Path source = write("Firmware/Controller/main.py", "new");
		Path destination = write("export/main.py", "old");
		for (String empty : Arrays.asList("{}", "{\"Controller/main.py\":[]}")) {
			history(empty);
			assertFalse(FirmwareTemplateHistory.load(source.getParent()).mayReplace(source, destination));
		}
		history("{\"Controller/main.py\":[\"" + digest("old").toUpperCase(Locale.ROOT) + "\"]}");
		assertTrue(FirmwareTemplateHistory.load(source.getParent()).mayReplace(source, destination));
	}

	@Test
	void malformedHistoryFailsClearlyEvenForUnrelatedEntries() throws Exception {
		Path project = Files.createDirectories(temporary.resolve("Firmware/Controller"));
		for (String malformed : Arrays.asList("", "null", "[]", "42", "{", "{} {}", "{unquoted:[]}",
				"{\"Robot/main.py\":null}", "{\"Robot/main.py\":{}}", "{\"Robot/main.py\":\"abc\"}",
				"{\"Robot/main.py\":[null]}", "{\"Robot/main.py\":[true]}", "{\"Robot/main.py\":[123]}",
				"{\"Robot/main.py\":[{}]}", "{\"Robot/main.py\":[\"abc\"]}",
				"{\"Robot/main.py\":[\"" + digest("old").substring(1) + "\"]}",
				"{\"Robot/main.py\":[\"g" + digest("old").substring(1) + "\"]}",
				"{\"Robot/main.py\":[],\"Robot/main.py\":[]}")) {
			history(malformed);
			IOException failure = assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(project),
					malformed);
			assertTrue(failure.getMessage().contains("template-history.json"));
		}
		for (String key : Arrays.asList("main.py", "/Controller/main.py", "Controller/../main.py",
				"Controller//main.py", "Controller/./main.py", "Controller/main.py/", "C:/main.py",
				"Controller\\\\main.py")) {
			history("{\"" + key + "\":[]}");
			assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(project), key);
		}
	}

	@Test
	void rejectsNonregularFilesAndMissingSourceOrDestination() throws Exception {
		Path source = write("Firmware/Controller/main.py", "new");
		Path destination = write("export/main.py", "old");
		FirmwareTemplateHistory loaded = FirmwareTemplateHistory.load(source.getParent());
		assertThrows(IOException.class, () -> loaded.mayReplace(source, destination.getParent()));
		assertThrows(IOException.class, () -> loaded.mayReplace(source.getParent(), destination));
		assertThrows(IOException.class, () -> loaded.mayReplace(source.resolveSibling("missing.py"), destination));
		assertThrows(IOException.class, () -> loaded.mayReplace(source, destination.resolveSibling("missing.py")));
		assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(source));
		Files.createDirectory(temporary.resolve("Firmware/template-history.json"));
		assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(source.getParent()));
	}

	@Test
	@EnabledOnOs(OS.LINUX)
	void rejectsLinkedFilesAndEscapingSourcesButAllowsWorkspaceDirectoryAliases() throws Exception {
		Path source = write("Firmware/Controller/main.py", "new");
		Path destination = write("export/main.py", "old");
		history("{\"Controller/main.py\":[\"" + digest("old") + "\"]}");
		FirmwareTemplateHistory loaded = FirmwareTemplateHistory.load(source.getParent());
		Path destinationLink = Files.createSymbolicLink(destination.resolveSibling("link.py"), destination);
		Path sourceLink = Files.createSymbolicLink(source.resolveSibling("link.py"), source);
		assertThrows(IOException.class, () -> loaded.mayReplace(source, destinationLink));
		assertThrows(IOException.class, () -> loaded.mayReplace(sourceLink, destination));
		Path directoryLink = Files.createSymbolicLink(temporary.resolve("export-link"), destination.getParent());
		assertTrue(loaded.mayReplace(source, directoryLink.resolve("main.py")));
		Path workspaceLink = Files.createSymbolicLink(temporary.resolve("templates-link"),
				source.getParent().getParent());
		assertTrue(FirmwareTemplateHistory.load(workspaceLink.resolve("Controller"))
				.mayReplace(workspaceLink.resolve("Controller/main.py"), destination));
		Path escapingDirectory = Files.createSymbolicLink(source.getParent().resolve("outside"),
				destination.getParent());
		assertThrows(IOException.class, () -> loaded.mayReplace(escapingDirectory.resolve("main.py"), destination));
		Path projectLink = Files.createSymbolicLink(temporary.resolve("Firmware/Linked"), source.getParent());
		assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(projectLink));
		Path history = temporary.resolve("Firmware/template-history.json");
		Files.delete(history);
		Files.createSymbolicLink(history, destination);
		assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(source.getParent()));
		Files.delete(history);
		Files.createSymbolicLink(history, temporary.resolve("missing.json"));
		assertThrows(IOException.class, () -> FirmwareTemplateHistory.load(source.getParent()));
	}

	private Path write(String relative, String content) throws IOException {
		Path path = temporary.resolve(relative);
		Files.createDirectories(path.getParent());
		return Files.write(path, content.getBytes(StandardCharsets.UTF_8));
	}

	private void history(String json) throws IOException {
		write("Firmware/template-history.json", json);
	}

	private static String digest(String content) throws Exception {
		byte[] bytes = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
		StringBuilder hex = new StringBuilder();
		for (byte value : bytes)
			hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
		return hex.toString();
	}
}
