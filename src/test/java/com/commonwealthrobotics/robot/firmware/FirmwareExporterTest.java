package com.commonwealthrobotics.robot.firmware;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareExporter;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareDirectory;
import com.neuronrobotics.bowlerstudio.creature.firmware.FirmwareDirectory.Scope;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class FirmwareExporterTest {
	@TempDir
	Path temporary;

	@Test
	void splitBoardChannelsCalibrationDhAndTransformsAreExportedWithoutHardware() {
		Fixture fixture = new Fixture();
		JsonObject config = json(exporter().configuration(fixture.builder, "17-robot", 3));
		assertEquals(2, config.getAsJsonArray("boards").size());
		JsonArray links = config.getAsJsonArray("links");
		assertEquals(12, links.size());
		for (int i = 0; i < 12; i++) {
			JsonObject link = links.get(i).getAsJsonObject();
			assertEquals("board-" + (i / 8), link.get("board").getAsString());
			assertEquals(i % 8, link.get("channel").getAsInt());
			assertEquals("leg-" + (i / 3) + "/" + (i % 3), link.get("name").getAsString());
			assertEquals(-2.5, link.get("scale").getAsDouble());
			assertEquals(91.0, link.get("offset").getAsDouble());
			assertEquals(10.0, link.get("lower").getAsDouble());
			assertEquals(140.0, link.get("upper").getAsDouble());
			assertEquals(jsonMatrix(new TransformNR(i, 2, 3)), link.get("fiducial_transform"));
		}
		JsonArray limbs = config.getAsJsonArray("limbs");
		assertEquals(4, limbs.size());
		for (int i = 0; i < 4; i++) {
			JsonObject limb = limbs.get(i).getAsJsonObject();
			assertEquals("leg", limb.get("role").getAsString());
			assertEquals("default_dh", limb.get("solver").getAsString());
			assertEquals(new Gson().toJsonTree(new double[]{5, -10, 15}), limb.get("initial_joints"));
			verify(fixture.limbs.get(i), times(1)).getCurrentJointSpaceVector();
			verify(fixture.limbs.get(i), never()).getCurrentJointSpaceTarget();
			JsonObject dh = limb.getAsJsonArray("dh").get(0).getAsJsonObject();
			assertEquals(60.0, dh.get("theta").getAsDouble(), 1e-10);
			assertEquals(-90.0, dh.get("alpha").getAsDouble(), 1e-10);
			assertEquals(12.0, dh.get("d").getAsDouble());
			assertEquals(34.0, dh.get("r").getAsDouble());
			assertEquals(jsonMatrix(new TransformNR(4, 5, 6)), limb.get("base_transform"));
			assertEquals(jsonMatrix(new TransformNR(7, 8, 9)), limb.get("fiducial_to_global"));
		}
		assertEquals(jsonMatrix(new TransformNR(1, 2, 3)), config.get("robot_to_fiducial"));
		assertFalse(config.getAsJsonObject("walking").get("supported").getAsBoolean());
	}

	@Test
	void exportsOperationDirectoryRunnableEntrypointsAndBoardFilteredRobotIdentity() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		List<String> sources = new ArrayList<>();
		FirmwareExporter exporter = new FirmwareExporter((git, path) -> {
			sources.add(git + "/" + path);
			return template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile();
		});
		CaDoodleFile project = project(temporary, "17-robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		assertEquals(temporary.resolve("Firmware"), output);
		assertEquals(Arrays.asList(FirmwareExporter.CARL_GIT + "/Firmware/Controller",
				FirmwareExporter.CARL_GIT + "/Firmware/Robot"), sources);
		assertEquals("controller entry", read(output.resolve("Controller/main.py")));
		for (int board = 0; board < 2; board++) {
			Path directory = output.resolve("Robot " + (board + 1) + " Micro-BIT ElecFreak");
			assertEquals("receiver entry", read(directory.resolve("main.py")));
			assertEquals("runtime", read(directory.resolve("protocol.py")));
			JsonObject receiver = readJson(directory.resolve("receiver_config.json"));
			assertEquals("17-robot", receiver.get("robot").getAsString());
			assertEquals("board-" + board, receiver.get("board").getAsString());
			assertEquals(8, receiver.get("servo_count").getAsInt());
			assertFalse(receiver.getAsJsonArray("links").get(0).getAsJsonObject().has("fiducial_transform"));
			assertEquals(board == 0 ? 8 : 4, receiver.getAsJsonArray("links").size());
			for (com.google.gson.JsonElement link : receiver.getAsJsonArray("links"))
				assertEquals("board-" + board, link.getAsJsonObject().get("board").getAsString());
			assertFalse(Files.exists(directory.resolve("test_protocol.py")));
		}
		assertFalse(Files.exists(output.resolve(".git")));
		assertFalse(Files.exists(output.resolve("__pycache__")));
		try (java.util.stream.Stream<Path> projects = Files.list(output)) {
			List<Path> directories = projects.collect(java.util.stream.Collectors.toList());
			assertEquals(3, directories.size());
			for (Path directory : directories) {
				assertTrue(Files.isDirectory(directory));
				assertTrue(Files.isRegularFile(directory.resolve("main.py")));
				assertTrue(Files.isRegularFile(directory.resolve("protocol.py")));
			}
		}
		assertTrue(Files.isRegularFile(output.resolve("Controller/DHParameterKinematics.py")));
		assertFalse(Files.exists(output.resolve("Robot 1 Micro-BIT ElecFreak/DHParameterKinematics.py")));
	}

	@Test
	void repeatedExportPreservesEditedScriptsButRegeneratesEveryConfiguration() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		CaDoodleFile project = project(temporary, "17-robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		String[] scripts = {"Controller/protocol.py", "Controller/main.py", "Robot 1 Micro-BIT ElecFreak/main.py",
				"Robot 2 Micro-BIT ElecFreak/protocol.py"};
		for (String script : scripts)
			write(output.resolve(script), "user edit " + script);
		String[] configs = {"Controller/controller.json", "Robot 1 Micro-BIT ElecFreak/receiver_config.json",
				"Robot 2 Micro-BIT ElecFreak/receiver_config.json"};
		for (String config : configs)
			write(output.resolve(config), "not json");
		when(fixture.links.get(0).getStaticOffset()).thenReturn(123.0);
		exporter.export(project, fixture.builder);
		for (String script : scripts)
			assertEquals("user edit " + script, read(output.resolve(script)));
		for (String config : configs)
			assertEquals(1, readJson(output.resolve(config)).get("schema_version").getAsInt());
		assertEquals(123.0, readJson(output.resolve("Controller/controller.json")).getAsJsonArray("robots").get(0)
				.getAsJsonObject().getAsJsonArray("links").get(0).getAsJsonObject().get("offset").getAsDouble());
		assertEquals(123.0, readJson(output.resolve("Robot 1 Micro-BIT ElecFreak/receiver_config.json"))
				.getAsJsonArray("links").get(0).getAsJsonObject().get("offset").getAsDouble());
	}

	@Test
	void removingAControllerRejectsReassignedCustomizedFoldersBeforeAnyWrites() throws Exception {
		assertRenumberingRejected(true);
	}

	@Test
	void reversingControllersRejectsReassignedCustomizedFoldersBeforeAnyWrites() throws Exception {
		assertRenumberingRejected(false);
	}

	private void assertRenumberingRejected(boolean remove) throws Exception {
		Fixture fixture = new Fixture();
		fixture.limbs.clear();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		CaDoodleFile project = project(temporary, "robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		for (int number = 1; number <= 2; number++) {
			Path folder = output.resolve("Robot " + number + " Micro-BIT ElecFreak");
			write(folder.resolve("main.py"), "custom script for board-" + (number - 1));
			write(folder.resolve("receiver_config.json"), "not json");
		}
		write(output.resolve("Controller/controller.json"), "not json");
		Map<String, String> before = snapshot(output);
		if (remove)
			fixture.controllers.remove(0);
		else
			java.util.Collections.reverse(fixture.controllers);
		IOException failure = assertThrows(IOException.class, () -> exporter.export(project, fixture.builder));
		assertTrue(failure.getMessage().contains("ownership conflict"));
		assertTrue(failure.getMessage().contains("Rename or move"));
		assertTrue(failure.getMessage().contains("Robot 1 Micro-BIT ElecFreak"));
		assertEquals(before, snapshot(output));
	}

	@Test
	void legacyFoldersAreAdoptedAndSharedOwnershipDoesNotDependOnFirstBoard() throws Exception {
		Fixture fixture = new Fixture();
		fixture.limbs.clear();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		Path legacy = Files.createDirectories(temporary.resolve("Firmware/Robot 1 Micro-BIT ElecFreak"));
		write(legacy.resolve("main.py"), "legacy custom script");
		CaDoodleFile project = project(temporary, "robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		assertEquals("legacy custom script", read(legacy.resolve("main.py")));
		JsonObject owner = readJson(legacy.resolve(".cad-firmware-owner.json"));
		assertEquals("CONTROLLER", owner.get("scope").getAsString());
		assertEquals("robot", owner.get("robot").getAsString());
		assertEquals("board-0", owner.get("board").getAsString());
		String sharedOwner = read(output.resolve("Controller/.cad-firmware-owner.json"));
		assertEquals("SHARED",
				readJson(output.resolve("Controller/.cad-firmware-owner.json")).get("scope").getAsString());
		fixture.controllers.remove(0);
		Files.move(legacy, output.resolve("saved-board-0"));
		Files.move(output.resolve("Robot 2 Micro-BIT ElecFreak"), legacy);
		exporter.export(project, fixture.builder);
		assertEquals(sharedOwner, read(output.resolve("Controller/.cad-firmware-owner.json")));
		assertEquals("board-1", readJson(legacy.resolve("receiver_config.json")).get("board").getAsString());
	}

	@Test
	void ownershipChecksBothScopeAndRobotIdentityBeforeWritingEarlierProjects() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		CaDoodleFile project = project(temporary, "robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		Path marker = output.resolve("Robot 2 Micro-BIT ElecFreak/.cad-firmware-owner.json");
		write(output.resolve("Controller/controller.json"), "not json");
		for (String conflicting : Arrays.asList("{\"scope\":\"SHARED\"}",
				"{\"scope\":\"CONTROLLER\",\"robot\":\"other-robot\",\"board\":\"board-1\"}")) {
			write(marker, conflicting);
			Map<String, String> before = snapshot(output);
			IOException failure = assertThrows(IOException.class, () -> exporter.export(project, fixture.builder));
			assertTrue(failure.getMessage().contains("ownership conflict"));
			assertEquals(before, snapshot(output));
		}
	}

	@Test
	void malformedOwnershipMarkersFailBeforeAnyExportWrites() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		CaDoodleFile project = project(temporary, "robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		Path marker = output.resolve("Robot 2 Micro-BIT ElecFreak/.cad-firmware-owner.json");
		write(output.resolve("Controller/controller.json"), "not json");
		for (String malformed : Arrays.asList("not json", "null", "{}", "[]", "{\"scope\":true}",
				"{\"scope\":\"CONTROLLER\",\"robot\":\"robot\"}", "{\"scope\":\"SHARED\",\"scope\":\"SHARED\"}",
				"{scope:'SHARED'}")) {
			write(marker, malformed);
			Map<String, String> before = snapshot(output);
			IOException failure = assertThrows(IOException.class, () -> exporter.export(project, fixture.builder));
			assertTrue(failure.getMessage().contains("Malformed ownership marker"));
			assertEquals(before, snapshot(output));
		}
		Files.delete(marker);
		Files.createDirectory(marker);
		Map<String, String> before = snapshot(output);
		assertThrows(IOException.class, () -> exporter.export(project, fixture.builder));
		assertEquals(before, snapshot(output));
	}

	@Test
	void symbolicLinkOwnershipMarkersFailBeforeAnyExportWrites() throws Exception {
		org.junit.jupiter.api.Assumptions.assumeFalse(System.getProperty("os.name").startsWith("Windows"));
		Fixture fixture = new Fixture();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		CaDoodleFile project = project(temporary, "robot", fixture.builder);
		Path output = exporter.export(project, fixture.builder).toPath();
		Path marker = output.resolve("Robot 2 Micro-BIT ElecFreak/.cad-firmware-owner.json");
		Files.delete(marker);
		Path external = temporary.resolve("external-owner.json");
		write(external, "{\"scope\":\"CONTROLLER\",\"robot\":\"robot\",\"board\":\"board-1\"}");
		Files.createSymbolicLink(marker, external);
		Map<String, String> before = snapshot(output);
		assertThrows(IOException.class, () -> exporter.export(project, fixture.builder));
		assertEquals(before, snapshot(output));
		assertTrue(Files.isSymbolicLink(marker));
	}

	private static Map<String, String> snapshot(Path directory) throws IOException {
		Map<String, String> files = new HashMap<>();
		try (java.util.stream.Stream<Path> paths = Files.walk(directory)) {
			for (Path path : paths.collect(java.util.stream.Collectors.toList()))
				files.put(directory.relativize(path).toString(),
						Files.isSymbolicLink(path)
								? "symlink:" + Files.readSymbolicLink(path)
								: Files.isDirectory(path) ? "directory" : "file:" + read(path));
		}
		return files;
	}

	@Test
	void radiosAreDistinctSortedAndStableAcrossSelectedRobotAndInsertionOrder() throws Exception {
		Fixture z = new Fixture();
		Fixture a = new Fixture();
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		CaDoodleFile project = project(temporary, "90-zebra", z.builder);
		project.getRobots().put("10-ant", a.builder);
		Path zOutput = exporter.export(project, z.builder).toPath();
		JsonArray robots = readJson(zOutput.resolve("Controller/controller.json")).getAsJsonArray("robots");
		assertEquals("10-ant", robots.get(0).getAsJsonObject().get("id").getAsString());
		assertEquals("90-zebra", robots.get(1).getAsJsonObject().get("id").getAsString());
		for (int i = 0; i < 2; i++)
			assertEquals(i, robots.get(i).getAsJsonObject().getAsJsonObject("radio").get("channel").getAsInt());
		project.getRobots().clear();
		project.getRobots().put("10-ant", a.builder);
		project.getRobots().put("90-zebra", z.builder);
		Path aOutput = exporter.export(project, a.builder).toPath();
		assertEquals(zOutput, aOutput);
		try (java.util.stream.Stream<Path> projects = Files.list(aOutput)) {
			assertEquals(5, projects.count());
		}
		assertEquals(robots, readJson(aOutput.resolve("Controller/controller.json")).getAsJsonArray("robots"));
		for (int number = 1; number <= 4; number++) {
			JsonObject receiver = readJson(
					aOutput.resolve("Robot " + number + " Micro-BIT ElecFreak/receiver_config.json"));
			assertEquals(number <= 2 ? "10-ant" : "90-zebra", receiver.get("robot").getAsString());
			assertEquals("board-" + ((number - 1) % 2), receiver.get("board").getAsString());
		}
		assertEquals(1, readJson(zOutput.resolve("Robot 3 Micro-BIT ElecFreak/receiver_config.json"))
				.getAsJsonObject("radio").get("channel").getAsInt());
		assertEquals(0, readJson(aOutput.resolve("Robot 1 Micro-BIT ElecFreak/receiver_config.json"))
				.getAsJsonObject("radio").get("channel").getAsInt());
	}

	@Test
	void explicitMetadataOverridesFallbackAndUnknownControllersNeverGuessSources() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		List<String> sources = new ArrayList<>();
		FirmwareExporter exporter = new FirmwareExporter((git, path) -> {
			sources.add(git + "/" + path);
			return template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile();
		});
		ControllerOption option = fixture.controllers.get(0).getController();
		for (AddRobotController controller : fixture.controllers) {
			when(controller.getController().getFirmwareGit()).thenReturn("https://example.invalid/firmware.git");
			when(controller.getController().getFirmwareFile()).thenReturn("custom");
		}
		exporter.export(project(temporary, "17-robot", fixture.builder), fixture.builder);
		assertEquals(Arrays.asList("https://example.invalid/firmware.git/custom/Controller",
				"https://example.invalid/firmware.git/custom/Robot"), sources);
		when(option.getFirmwareGit()).thenReturn(null);
		assertThrows(IllegalArgumentException.class,
				() -> exporter.export(project(temporary, "17-robot", fixture.builder), fixture.builder));
		when(option.getFirmwareFile()).thenReturn(null);
		when(option.getType()).thenReturn("Unrecognized board");
		fixture.links.clear();
		when(fixture.base.getAllDHChains()).thenReturn(new ArrayList<>());
		sources.clear();
		assertThrows(IOException.class,
				() -> exporter.export(project(temporary, "17-robot", fixture.builder), fixture.builder));
		assertTrue(sources.isEmpty());
	}

	@Test
	void explicitDirectoryListUsesCustomNamesAndExactRepositoryPaths() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		List<FirmwareDirectory> directories = Arrays.asList(
				new FirmwareDirectory("Console", "https://example.invalid/shared.git", "tools/console", Scope.SHARED),
				new FirmwareDirectory("Servo", "https://example.invalid/device.git", "devices/servo",
						Scope.CONTROLLER));
		for (AddRobotController controller : fixture.controllers) {
			ControllerOption option = controller.getController();
			doReturn(directories).when(option).getFirmwareDirectories();
		}
		List<String> sources = new ArrayList<>();
		FirmwareExporter exporter = new FirmwareExporter((git, path) -> {
			sources.add(git + "/" + path);
			if (path.equals("tools/console"))
				return template.resolve("Controller").toFile();
			assertEquals("devices/servo", path);
			return template.resolve("Robot").toFile();
		});
		Path output = exporter.export(project(temporary, "robot", fixture.builder), fixture.builder).toPath();
		assertEquals(Arrays.asList("https://example.invalid/shared.git/tools/console",
				"https://example.invalid/device.git/devices/servo"), sources);
		assertEquals("controller entry", read(output.resolve("Console/main.py")));
		for (int board = 0; board < 2; board++) {
			Path directory = output.resolve("Servo " + (board + 1) + " Micro-BIT ElecFreak");
			assertEquals("receiver entry", read(directory.resolve("main.py")));
			assertEquals("board-" + board,
					readJson(directory.resolve("receiver_config.json")).get("board").getAsString());
		}
		assertFalse(Files.exists(output.resolve("Controller")));
	}

	@Test
	void explicitEmptyDirectoryListDoesNotFallBackToLegacyTemplates() throws Exception {
		Fixture fixture = new Fixture();
		for (AddRobotController controller : fixture.controllers) {
			ControllerOption option = controller.getController();
			doReturn(java.util.Collections.emptyList()).when(option).getFirmwareDirectories();
		}
		Path output = exporter().export(project(temporary, "robot", fixture.builder), fixture.builder).toPath();
		assertTrue(Files.isDirectory(output));
		try (java.util.stream.Stream<Path> projects = Files.list(output)) {
			assertEquals(0, projects.count());
		}
	}

	@Test
	void sharedProjectsWithSameNameButDifferentSourcesAreRejected() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		for (int index = 0; index < fixture.controllers.size(); index++) {
			ControllerOption option = fixture.controllers.get(index).getController();
			doReturn(Arrays.asList(new FirmwareDirectory("Console", "https://example.invalid/source-" + index + ".git",
					"tools/console", Scope.SHARED))).when(option).getFirmwareDirectories();
		}
		FirmwareExporter exporter = new FirmwareExporter((git, path) -> template.resolve("Controller").toFile());
		assertThrows(IOException.class,
				() -> exporter.export(project(temporary, "robot", fixture.builder), fixture.builder));
		assertFalse(Files.exists(temporary.resolve("Firmware")));
	}

	@Test
	void sharedAndControllerProjectsCannotPublishToTheSameFolder() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		ControllerOption first = fixture.controllers.get(0).getController();
		ControllerOption second = fixture.controllers.get(1).getController();
		doReturn(Arrays.asList(
				new FirmwareDirectory("Robot 1 Micro-BIT ElecFreak", FirmwareExporter.CARL_GIT, "Firmware/Controller",
						Scope.SHARED),
				new FirmwareDirectory("Robot", FirmwareExporter.CARL_GIT, "Firmware/Robot", Scope.CONTROLLER)))
				.when(first).getFirmwareDirectories();
		doReturn(java.util.Collections.emptyList()).when(second).getFirmwareDirectories();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		assertThrows(IOException.class,
				() -> exporter.export(project(temporary, "robot", fixture.builder), fixture.builder));
		assertFalse(Files.exists(temporary.resolve("Firmware")));
	}

	@Test
	void controllerNumbersFollowBoardOrderInsteadOfBoardNames() throws Exception {
		Fixture fixture = new Fixture();
		java.util.Collections.reverse(fixture.controllers);
		Path template = template();
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		Path output = exporter.export(project(temporary, "robot", fixture.builder), fixture.builder).toPath();
		assertEquals("board-1", readJson(output.resolve("Robot 1 Micro-BIT ElecFreak/receiver_config.json"))
				.get("board").getAsString());
		assertEquals("board-0", readJson(output.resolve("Robot 2 Micro-BIT ElecFreak/receiver_config.json"))
				.get("board").getAsString());
	}

	@Test
	void rejectsInvalidRobotAndBoardFilenameComponentsAndRadioBounds() {
		for (String name : Arrays.asList("", " ", ".", "..", "../escape", "a/b", "a\\b", "C:drive", "a\0b")) {
			Fixture fixture = new Fixture();
			assertThrows(IllegalArgumentException.class, () -> exporter().configuration(fixture.builder, name, 0),
					name);
			when(fixture.controllers.get(0).getName()).thenReturn(name);
			assertThrows(IllegalArgumentException.class, () -> exporter().configuration(fixture.builder, "robot", 0),
					name);
		}
		Fixture fixture = new Fixture();
		assertThrows(IllegalArgumentException.class, () -> exporter().configuration(fixture.builder, "robot", -1));
		assertThrows(IllegalArgumentException.class, () -> exporter().configuration(fixture.builder, "robot", 84));
		assertDoesNotThrow(() -> exporter().configuration(fixture.builder, "robot", 83));
	}

	@Test
	void rejectsUnknownBoardsOutOfBoundsAndDuplicateChannelsBoardsAndLimbs() {
		Fixture fixture = new Fixture();
		LinkConfiguration link = fixture.links.get(0);
		when(link.getDeviceScriptingName()).thenReturn("missing");
		assertInvalid(fixture);
		when(link.getDeviceScriptingName()).thenReturn("board-0");
		for (int channel : new int[]{-1, 8}) {
			when(link.getHardwareIndex()).thenReturn(channel);
			assertInvalid(fixture);
		}
		when(link.getHardwareIndex()).thenReturn(1);
		assertInvalid(fixture);
		when(link.getHardwareIndex()).thenReturn(0);
		fixture.controllers.add(fixture.controllers.get(0));
		assertInvalid(fixture);
		fixture.controllers.remove(2);
		fixture.limbs.add(fixture.limbs.get(0));
		assertInvalid(fixture);
	}

	@Test
	void rejectsNonfiniteAndInvalidCalibration() {
		for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			Fixture fixture = new Fixture();
			LinkConfiguration link = fixture.links.get(0);
			when(link.getScale()).thenReturn(invalid);
			assertInvalid(fixture);
			when(link.getScale()).thenReturn(-2.5);
			when(link.getStaticOffset()).thenReturn(invalid);
			assertInvalid(fixture);
			when(link.getStaticOffset()).thenReturn(91.0);
			when(link.getLowerLimit()).thenReturn(invalid);
			assertInvalid(fixture);
			when(link.getLowerLimit()).thenReturn(10.0);
			when(link.getUpperLimit()).thenReturn(invalid);
			assertInvalid(fixture);
		}
		Fixture fixture = new Fixture();
		when(fixture.links.get(0).getScale()).thenReturn(0.0);
		assertInvalid(fixture);
		when(fixture.links.get(0).getScale()).thenReturn(1.0);
		when(fixture.links.get(0).getLowerLimit()).thenReturn(141.0);
		assertInvalid(fixture);
	}

	@Test
	void rejectsCalibrationBeyondWukongHardwareInsteadOfPublishingUnbootableConfiguration() {
		Fixture fixture = new Fixture();
		LinkConfiguration link = fixture.links.get(0);
		when(link.getLowerLimit()).thenReturn(-0.1);
		assertInvalid(fixture);
		when(link.getLowerLimit()).thenReturn(0.0);
		when(link.getUpperLimit()).thenReturn(180.1);
		assertInvalid(fixture);
		when(link.getUpperLimit()).thenReturn(100.0);
		when(link.isTool()).thenReturn(true);
		when(link.getLowerLimit()).thenReturn(-100.1);
		assertInvalid(fixture);
		when(link.getLowerLimit()).thenReturn(-100.0);
		assertDoesNotThrow(() -> exporter().configuration(fixture.builder, "robot", 0));
		when(link.getUpperLimit()).thenReturn(100.1);
		assertInvalid(fixture);
	}

	@Test
	void rejectsNonfiniteGeometryAndUnsupportedMechanisms() {
		Fixture fixture = new Fixture();
		DHLink step = fixture.limbs.get(0).getChain().getLinks().get(0);
		when(step.getR()).thenReturn(Double.NaN);
		assertInvalid(fixture);
		when(step.getR()).thenReturn(34.0);
		when(fixture.limbs.get(0).getFollowerMobileBase(0)).thenReturn(mock(MobileBase.class));
		assertInvalid(fixture);
		when(fixture.limbs.get(0).getFollowerMobileBase(0)).thenReturn(null);
		when(fixture.base.getParallelGroupNames()).thenReturn(java.util.Collections.singleton("closed-chain"));
		assertInvalid(fixture);
	}

	@Test
	void actualExampleEnablesWalkingAndPreservesTheSplitLegAcrossBoards() throws Exception {
		Path fixturePath = java.nio.file.Paths.get(
				"BowlerStudio/libraries/bowler-script-kernel/test/resources/physics/prolific-gyrocopter/project/Fantastical_Moonwalker_cD5IeeuF52-mobilbase.xml");
		MobileBase base;
		try (java.io.InputStream input = Files.newInputStream(fixturePath)) {
			base = new MobileBase(input);
		}
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		when(builder.getMobileBase()).thenReturn(base);
		ArrayList<AddRobotController> controllers = new ArrayList<>();
		for (String id : Arrays.asList("Majestic_Leprechaun_0XBNRROkT6", "Splendid_Jet_HRidXhvrWr")) {
			AddRobotController controller = mock(AddRobotController.class);
			ControllerOption option = mock(ControllerOption.class);
			when(controller.getName()).thenReturn(id);
			when(controller.getController()).thenReturn(option);
			when(option.getType()).thenReturn("Micro:BIT ElecFreak");
			when(option.getFirmwareDirectories()).thenCallRealMethod();
			controllers.add(controller);
		}
		when(builder.getControllers()).thenReturn(controllers);
		JsonObject config = json(exporter().configuration(builder, "Fantastical_Moonwalker_cD5IeeuF52", 0));
		assertEquals("carl_dynamic_walking", config.getAsJsonObject("drive").get("type").getAsString());
		assertEquals(12, config.getAsJsonArray("links").size());
		JsonArray links = config.getAsJsonArray("links");
		assertEquals(6, links.get(6).getAsJsonObject().get("channel").getAsInt());
		assertEquals(7, links.get(7).getAsJsonObject().get("channel").getAsInt());
		assertEquals(0, links.get(8).getAsJsonObject().get("channel").getAsInt());
		assertNotEquals(links.get(7).getAsJsonObject().get("board"), links.get(8).getAsJsonObject().get("board"));
	}

	@Test
	void missingDeviceEntrypointFailsBeforePublishingDirectories() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		Files.delete(template.resolve("Robot/main.py"));
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		assertThrows(IOException.class,
				() -> exporter.export(project(temporary, "robot", fixture.builder), fixture.builder));
		assertFalse(Files.exists(temporary.resolve("Firmware")));
	}

	@Test
	void rejectsIncompleteOrInvalidCurrentPoseInsteadOfSubstitutingZero() {
		Fixture fixture = new Fixture();
		DHParameterKinematics limb = fixture.limbs.get(0);
		for (double[] invalid : new double[][]{new double[]{1, 2}, new double[]{0, Double.NaN, 0},
				new double[]{0, Double.POSITIVE_INFINITY, 0}, new double[]{1000, 0, 0}}) {
			when(limb.getCurrentJointSpaceVector()).thenReturn(invalid);
			assertInvalid(fixture);
		}
		when(limb.getCurrentJointSpaceVector()).thenReturn(null);
		assertInvalid(fixture);
	}

	@Test
	void refusesToSilentlyDropPassiveAndSlaveActuators() {
		Fixture fixture = new Fixture();
		LinkConfiguration link = fixture.links.get(0);
		when(link.isPassive()).thenReturn(true);
		assertInvalid(fixture);
		when(link.isPassive()).thenReturn(false);
		link.getSlaveLinks().add(mock(LinkConfiguration.class));
		assertInvalid(fixture);
	}

	@Test
	void knownPreviousTemplatesAreUpgradedWithoutOverwritingUserEdits() throws Exception {
		Fixture fixture = new Fixture();
		Path template = template();
		Map<String, List<String>> history = new HashMap<>();
		history.put("Controller/main.py", Arrays.asList(sha256("previous entry")));
		history.put("Controller/protocol.py", Arrays.asList(sha256("previous protocol")));
		write(template.resolve("template-history.json"), new Gson().toJson(history));
		Path target = Files.createDirectories(temporary.resolve("Firmware/Controller"));
		write(target.resolve("main.py"), "previous entry");
		write(target.resolve("protocol.py"), "user edited protocol");
		write(target.resolve("controller_config.json"), "previous configuration");
		FirmwareExporter exporter = new FirmwareExporter(
				(git, path) -> template.resolve(java.nio.file.Paths.get(path).getFileName()).toFile());
		exporter.export(project(temporary, "robot", fixture.builder), fixture.builder);
		assertEquals("controller entry", read(target.resolve("main.py")));
		assertEquals("user edited protocol", read(target.resolve("protocol.py")));
		assertTrue(Files.isRegularFile(target.resolve("controller.json")));
		assertEquals("previous configuration", read(target.resolve("controller_config.json")));
		assertFalse(Files.exists(target.resolve("template-history.json")));
	}

	private static String sha256(String text) throws Exception {
		byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
				.digest(text.getBytes(StandardCharsets.UTF_8));
		return String.format(java.util.Locale.ROOT, "%064x", new java.math.BigInteger(1, digest));
	}

	private void assertInvalid(Fixture fixture) {
		assertThrows(IllegalArgumentException.class, () -> exporter().configuration(fixture.builder, "robot", 0));
	}

	private FirmwareExporter exporter() {
		return new FirmwareExporter((git, path) -> {
			throw new AssertionError("Configuration must not resolve templates");
		});
	}

	private Path template() throws IOException {
		Path path = Files.createDirectory(temporary.resolve("templates"));
		Path controller = Files.createDirectory(path.resolve("Controller"));
		Path robot = Files.createDirectory(path.resolve("Robot"));
		write(controller.resolve("main.py"), "controller entry");
		write(robot.resolve("main.py"), "receiver entry");
		write(controller.resolve("DHParameterKinematics.py"), "kinematics");
		for (Path project : Arrays.asList(controller, robot)) {
			write(project.resolve("protocol.py"), "runtime");
			write(project.resolve("test_protocol.py"), "test only");
			Files.createDirectory(project.resolve(".git"));
			write(project.resolve(".git/config"), "not firmware");
			Files.createDirectory(project.resolve("__pycache__"));
			write(project.resolve("__pycache__/cached.pyc"), "not firmware");
		}
		return path;
	}

	static CaDoodleFile project(Path directory, String name, MobileBaseBuilder builder) {
		CaDoodleFile project = mock(CaDoodleFile.class);
		when(project.getSelf()).thenReturn(directory.resolve("project.doodle").toFile());
		HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		robots.put(name, builder);
		when(project.getRobots()).thenReturn(robots);
		return project;
	}

	private static JsonObject json(Map<String, Object> value) {
		return new Gson().toJsonTree(value).getAsJsonObject();
	}

	private static com.google.gson.JsonElement jsonMatrix(TransformNR value) {
		return new Gson().toJsonTree(value.getMatrixTransform().getArrayCopy());
	}

	private static JsonObject readJson(Path path) throws IOException {
		return new Gson().fromJson(read(path), JsonObject.class);
	}

	private static String read(Path path) throws IOException {
		return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
	}

	private static void write(Path path, String text) throws IOException {
		Files.write(path, text.getBytes(StandardCharsets.UTF_8));
	}

	static class Fixture {
		final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		final MobileBase base = mock(MobileBase.class);
		final ArrayList<AddRobotController> controllers = new ArrayList<>();
		final ArrayList<DHParameterKinematics> limbs = new ArrayList<>();
		final List<LinkConfiguration> links = new ArrayList<>();

		Fixture() {
            when(builder.getMobileBase()).thenReturn(base);
            when(builder.getControllers()).thenReturn(controllers);
            when(base.getAllDHChains()).thenReturn(limbs);
            when(base.getLegs()).thenReturn(limbs);
            when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR(1, 2, 3));
            when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
            when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
            for (int board = 0; board < 2; board++) {
                AddRobotController controller = mock(AddRobotController.class);
                ControllerOption option = mock(ControllerOption.class);
                when(controller.getName()).thenReturn("board-" + board);
                when(controller.getController()).thenReturn(option);
                when(option.getType()).thenReturn("Micro:BIT ElecFreak");
                when(option.getFirmwareDirectories()).thenCallRealMethod();
                controllers.add(controller);
            }
            for (int leg = 0; leg < 4; leg++) {
                DHParameterKinematics limb = mock(DHParameterKinematics.class);
                DHChain chain = mock(DHChain.class);
                ArrayList<DHLink> steps = new ArrayList<>();
                when(limb.getScriptingName()).thenReturn("leg-" + leg);
                when(limb.getNumberOfLinks()).thenReturn(3);
                when(limb.getCurrentJointSpaceVector()).thenReturn(new double[] {5, -10, 15});
                when(limb.getCurrentJointSpaceTarget()).thenReturn(new double[] {25, 30, 35});
                when(limb.getChain()).thenReturn(chain);
                when(chain.getLinks()).thenReturn(steps);
                when(limb.getGitDhEngine()).thenReturn(new String[] {FirmwareExporter.CARL_GIT, "DefaultDhSolver.groovy"});
                when(limb.getRobotToFiducialTransform()).thenReturn(new TransformNR(4, 5, 6));
                when(limb.getFiducialToGlobalTransform()).thenReturn(new TransformNR(7, 8, 9));
                for (int joint = 0; joint < 3; joint++) {
                    int index = leg * 3 + joint;
                    LinkConfiguration link = mock(LinkConfiguration.class);
                    when(link.getName()).thenReturn("servo-" + index);
                    when(link.getSlaveLinks()).thenReturn(new ArrayList<>());
                    when(link.getLinkFiducialTransform()).thenReturn(new TransformNR(index, 2, 3));
                    when(link.getDeviceScriptingName()).thenReturn("board-" + (index / 8));
                    when(link.getHardwareIndex()).thenReturn(index % 8);
                    when(link.getScale()).thenReturn(-2.5);
                    when(link.getStaticOffset()).thenReturn(91.0);
                    when(link.getLowerLimit()).thenReturn(10.0);
                    when(link.getUpperLimit()).thenReturn(140.0);
                    when(limb.getLinkConfiguration(joint)).thenReturn(link);
                    DHLink step = mock(DHLink.class);
                    when(step.getTheta()).thenReturn(Math.PI / 3);
                    when(step.getAlpha()).thenReturn(-Math.PI / 2);
                    when(step.getD()).thenReturn(12.0);
                    when(step.getR()).thenReturn(34.0);
                    steps.add(step);
                    links.add(link);
                }
                limbs.add(limb);
            }
        }
	}
}
