package com.commonwealthrobotics.robot.firmware;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareDirectory;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareDirectory.Scope;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareExporter;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareProjects;

class FirmwareDirectoryTest {
	private final Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@Test
	void exposedDirectoryListRoundTripsAllFields() {
		ControllerOption option = gson.fromJson("{\"type\":\"Custom board\",\"firmwareDirectories\":["
				+ "{\"name\":\"Console\",\"git\":\"shared.git\",\"directory\":\"tools/console\",\"scope\":\"SHARED\"},"
				+ "{\"name\":\"Servo\",\"git\":\"device.git\",\"directory\":\"devices/servo\",\"scope\":\"CONTROLLER\"}]}",
				ControllerOption.class);
		JsonObject serialized = gson.toJsonTree(option).getAsJsonObject();
		assertEquals(2, serialized.getAsJsonArray("firmwareDirectories").size());
		assertEquals(4, serialized.getAsJsonArray("firmwareDirectories").get(0).getAsJsonObject().entrySet().size());
		ControllerOption restored = gson.fromJson(serialized, ControllerOption.class);
		assertDirectory(restored.getFirmwareDirectories().get(0), "Console", "shared.git", "tools/console",
				Scope.SHARED);
		assertDirectory(restored.getFirmwareDirectories().get(1), "Servo", "device.git", "devices/servo",
				Scope.CONTROLLER);
	}

	@Test
	void omittedScopeDefaultsToController() {
		FirmwareDirectory directory = gson.fromJson(
				"{\"name\":\"Servo\",\"git\":\"device.git\",\"directory\":\"servo\"}", FirmwareDirectory.class);
		assertDirectory(directory, "Servo", "device.git", "servo", Scope.CONTROLLER);
		assertEquals(Scope.CONTROLLER, new FirmwareDirectory("Servo", "device.git", "servo").getScope());
	}

	@Test
	void legacyMetadataMapsToTwoDirectProjects() {
		ControllerOption option = gson.fromJson(
				"{\"type\":\"Custom board\",\"firmwareGit\":\"custom.git\",\"firmwareFile\":\"projects\"}",
				ControllerOption.class);
		List<FirmwareDirectory> directories = option.getFirmwareDirectories();
		assertEquals(2, directories.size());
		assertDirectory(directories.get(0), "Controller", "custom.git", "projects/Controller", Scope.SHARED);
		assertDirectory(directories.get(1), "Robot", "custom.git", "projects/Robot", Scope.CONTROLLER);
	}

	@Test
	void supportedLegacyBoardUsesDefaultRepositoryAndUnknownBoardDoesNotGuess() {
		ControllerOption option = gson.fromJson("{\"type\":\"Micro:BIT ElecFreak\"}", ControllerOption.class);
		List<FirmwareDirectory> directories = option.getFirmwareDirectories();
		assertEquals(2, directories.size());
		assertDirectory(directories.get(0), "Controller", FirmwareExporter.CARL_GIT, "Firmware/Controller",
				Scope.SHARED);
		assertDirectory(directories.get(1), "Robot", FirmwareExporter.CARL_GIT, "Firmware/Robot", Scope.CONTROLLER);
		assertTrue(gson.fromJson("{\"type\":\"Unknown\"}", ControllerOption.class).getFirmwareDirectories().isEmpty());
	}

	@Test
	void explicitEmptyListOverridesLegacyFallback() {
		ControllerOption option = gson.fromJson("{\"type\":\"Micro:BIT ElecFreak\",\"firmwareDirectories\":[]}",
				ControllerOption.class);
		assertTrue(option.getFirmwareDirectories().isEmpty());
		assertTrue(gson.fromJson(gson.toJson(option), ControllerOption.class).getFirmwareDirectories().isEmpty());
	}

	@Test
	void incompleteLegacyMetadataIsRejected() {
		for (String metadata : Arrays.asList("\"firmwareGit\":\"custom.git\"", "\"firmwareFile\":\"projects\"",
				"\"firmwareGit\":\"custom.git\",\"firmwareFile\":\" \"",
				"\"firmwareGit\":\" \",\"firmwareFile\":\"projects\"")) {
			ControllerOption option = gson.fromJson("{\"type\":\"Micro:BIT ElecFreak\"," + metadata + "}",
					ControllerOption.class);
			assertThrows(IllegalArgumentException.class, option::getFirmwareDirectories);
		}
	}

	@Test
	void folderNamesUseScopeIndexAndPortableControllerType() {
		FirmwareDirectory shared = new FirmwareDirectory("Console", "repo.git", "console", Scope.SHARED);
		FirmwareDirectory controller = new FirmwareDirectory("Servo", "repo.git", "servo", Scope.CONTROLLER);
		assertEquals("Console", FirmwareProjects.folderName(shared, 1, "Micro:BIT ElecFreak"));
		assertEquals("Servo 2 Micro-BIT ElecFreak", FirmwareProjects.folderName(controller, 2, "Micro:BIT ElecFreak"));
	}

	@Test
	void folderNamesRejectInvalidNamesAndControllerTypes() {
		for (String invalid : Arrays.asList("", " ", ".", "..", "../escape", "a/b", "a\\b", "a\0b", "a*", "a?", "a|",
				"a<", "a>", "a\"")) {
			FirmwareDirectory invalidName = new FirmwareDirectory(invalid, "repo.git", "servo", Scope.CONTROLLER);
			assertThrows(IllegalArgumentException.class, () -> FirmwareProjects.folderName(invalidName, 1, "Board"),
					invalid);
			FirmwareDirectory validName = new FirmwareDirectory("Servo", "repo.git", "servo", Scope.CONTROLLER);
			assertThrows(IllegalArgumentException.class, () -> FirmwareProjects.folderName(validName, 1, invalid),
					invalid);
		}
		assertThrows(IllegalArgumentException.class, () -> FirmwareProjects
				.folderName(new FirmwareDirectory("C:drive", "repo.git", "servo", Scope.CONTROLLER), 1, "Board"));
	}

	@Test
	void repositoryDirectoriesRejectAbsolutePathsAndTraversal() {
		for (String invalid : Arrays.asList("", " ", "/absolute", "../escape", "nested/../escape", "C:/drive", "a\\b",
				"a//b", "a\0b")) {
			JsonObject metadata = new JsonObject();
			metadata.add("firmwareDirectories",
					gson.toJsonTree(Arrays.asList(new FirmwareDirectory("Servo", "repo.git", invalid))));
			ControllerOption option = gson.fromJson(metadata, ControllerOption.class);
			assertThrows(IllegalArgumentException.class, () -> FirmwareProjects.directories(option), invalid);
		}
		for (String valid : Arrays.asList(".", "firmware", "nested/firmware")) {
			JsonObject metadata = new JsonObject();
			metadata.add("firmwareDirectories",
					gson.toJsonTree(Arrays.asList(new FirmwareDirectory("Servo", "repo.git", valid))));
			ControllerOption option = gson.fromJson(metadata, ControllerOption.class);
			assertEquals(valid, FirmwareProjects.directories(option).get(0).getDirectory());
		}
	}

	@Test
	void missingRepositoryAndUnknownScopeAreRejected() {
		for (String entry : Arrays.asList("null", "{\"name\":\"Servo\",\"directory\":\"firmware\"}",
				"{\"name\":\"Servo\",\"git\":\"repo.git\",\"directory\":\"firmware\",\"scope\":\"INVALID\"}")) {
			ControllerOption option = gson.fromJson("{\"firmwareDirectories\":[" + entry + "]}",
					ControllerOption.class);
			assertThrows(IllegalArgumentException.class, () -> FirmwareProjects.directories(option));
		}
	}

	private static void assertDirectory(FirmwareDirectory actual, String name, String git, String directory,
			Scope scope) {
		assertEquals(name, actual.getName());
		assertEquals(git, actual.getGit());
		assertEquals(directory, actual.getDirectory());
		assertEquals(scope, actual.getScope());
	}
}
