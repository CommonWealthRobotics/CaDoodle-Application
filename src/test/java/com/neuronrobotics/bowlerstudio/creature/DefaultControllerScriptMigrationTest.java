package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class DefaultControllerScriptMigrationTest {
	@TempDir
	Path directory;

	@Test
	void existingExactDefaultUpgradesThroughSourceResolverAndThenRemainsStable() throws Exception {
		MobileBaseBuilder builder = builder();
		Path source = directory.resolve("current-default.groovy");
		Files.write(source, fixture("launch-speed.groovy"));
		doReturn(source.toFile()).when(builder).controllerScriptSource();
		Path destination = directory.resolve("robot-launch.groovy");
		Files.write(destination, fixture("launch.groovy"));
		DefaultControllerScriptMigration.upgrade(destination, builder::controllerScriptSource);
		assertArrayEquals(fixture("launch-speed.groovy"), Files.readAllBytes(destination));
		DefaultControllerScriptMigration.upgrade(destination, builder::controllerScriptSource);
		assertArrayEquals(fixture("launch-speed.groovy"), Files.readAllBytes(destination));
		verify(builder, times(1)).controllerScriptSource();
	}

	@Test
	void staleCachedDefaultUpgradesOnlyTheProjectCopy() throws Exception {
		MobileBaseBuilder builder = builder();
		Path cached = directory.resolve("cached.groovy");
		Files.write(cached, fixture("launch.groovy"));
		Path updated = directory.resolve("updated.groovy");
		Files.write(updated, fixture("launch-speed.groovy"));
		doReturn(updated.toFile()).when(builder).controllerScriptSource();
		Path result = directory.resolve("robot-launch.groovy");
		Files.copy(cached, result);
		DefaultControllerScriptMigration.upgrade(result, builder::controllerScriptSource);
		assertArrayEquals(fixture("launch-speed.groovy"), Files.readAllBytes(result));
		assertArrayEquals(fixture("launch.groovy"), Files.readAllBytes(cached));
	}

	@Test
	void unavailableOrUnchangedSourceLeavesLegacyFileIntact() throws Exception {
		MobileBaseBuilder builder = builder();
		Path destination = directory.resolve("robot-launch.groovy");
		byte[] original = fixture("launch.groovy");
		Files.write(destination, original);
		doThrow(new java.io.IOException("Source unavailable")).when(builder).controllerScriptSource();
		assertThrows(java.io.IOException.class,
				() -> DefaultControllerScriptMigration.upgrade(destination, builder::controllerScriptSource));
		assertArrayEquals(original, Files.readAllBytes(destination));
		doReturn(destination.toFile()).when(builder).controllerScriptSource();
		DefaultControllerScriptMigration.upgrade(destination, builder::controllerScriptSource);
		assertArrayEquals(original, Files.readAllBytes(destination));
	}

	@Test
	void editDuringSourceLookupIsPreserved() throws Exception {
		MobileBaseBuilder builder = builder();
		Path destination = directory.resolve("robot-launch.groovy");
		Files.write(destination, fixture("launch.groovy"));
		Path source = directory.resolve("current-default.groovy");
		Files.write(source, fixture("launch-speed.groovy"));
		byte[] custom = "// edited during lookup\n".getBytes(StandardCharsets.UTF_8);
		doAnswer(call -> {
			Files.write(destination, custom);
			return source.toFile();
		}).when(builder).controllerScriptSource();
		DefaultControllerScriptMigration.upgrade(destination, builder::controllerScriptSource);
		assertArrayEquals(custom, Files.readAllBytes(destination));
	}

	@Test
	void allCustomEditsAndLineEndingChangesArePreservedExactly() throws Exception {
		byte[] legacy = fixture("launch.groovy");
		String text = new String(legacy, StandardCharsets.UTF_8);
		for (String custom : new String[]{text + "\n", text.replace("200", "201"), text.replace("\n", "\r\n"),
				"// custom controller\n", ""}) {
			Path script = directory.resolve("robot-launch.groovy");
			byte[] bytes = custom.getBytes(StandardCharsets.UTF_8);
			Files.write(script, bytes);
			MobileBaseBuilder builder = builder();
			DefaultControllerScriptMigration.upgrade(script, builder::controllerScriptSource);
			assertArrayEquals(bytes, Files.readAllBytes(script));
			verify(builder, never()).controllerScriptSource();
		}
	}

	@Test
	void customCachedScriptIsCopiedWithoutChanges() throws Exception {
		MobileBaseBuilder builder = builder();
		Path cached = directory.resolve("cached.groovy");
		byte[] custom = "// customized cached default\n".getBytes(StandardCharsets.UTF_8);
		Files.write(cached, custom);
		doReturn(cached.toFile()).when(builder).controllerScriptSource();
		assertArrayEquals(custom, Files.readAllBytes(builder.getControllerScript(project(builder)).toPath()));
	}

	private MobileBaseBuilder builder() {
		return mock(MobileBaseBuilder.class, CALLS_REAL_METHODS);
	}

	private CaDoodleFile project(MobileBaseBuilder builder) {
		CaDoodleFile project = mock(CaDoodleFile.class);
		HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		robots.put("robot", builder);
		when(project.getRobots()).thenReturn(robots);
		when(project.getSelf()).thenReturn(directory.resolve("project.doodle").toFile());
		return project;
	}

	private byte[] fixture(String name) throws Exception {
		return Files.readAllBytes(Paths.get("src/test/resources/robot-controller", name));
	}
}
