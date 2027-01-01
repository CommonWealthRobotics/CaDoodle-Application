package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class RobotFirmwareCatalogTest {
	@TempDir
	Path directory;

	@Test
	void exportsEveryRobotInStableOrderAndDisplaysTheSharedFirmwareFolder() throws Exception {
		CaDoodleFile project = mock(CaDoodleFile.class);
		MobileBaseBuilder first = mock(MobileBaseBuilder.class);
		MobileBaseBuilder second = mock(MobileBaseBuilder.class);
		HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		robots.put("second", second);
		robots.put("first", first);
		when(project.getRobots()).thenReturn(robots);
		when(project.getSelf()).thenReturn(directory.resolve("example.doodle").toFile());
		assertEquals(Optional.of(directory.resolve("Firmware").toFile()), RobotFirmwareCatalog.export(project));
		InOrder calls = inOrder(first, second);
		calls.verify(first).getFirmware(project);
		calls.verify(second).getFirmware(project);
	}

	@Test
	void emptyProjectHasNoFirmwareFolder() throws Exception {
		CaDoodleFile project = mock(CaDoodleFile.class);
		when(project.getRobots()).thenReturn(new HashMap<>());
		assertEquals(Optional.empty(), RobotFirmwareCatalog.export(project));
		verify(project, never()).getSelf();
	}

	@Test
	void exportErrorsReachTheTabInsteadOfReturningAnIncompleteSuccess() throws Exception {
		CaDoodleFile project = mock(CaDoodleFile.class);
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		robots.put("robot", builder);
		when(project.getRobots()).thenReturn(robots);
		when(builder.getFirmware(project)).thenThrow(new java.io.IOException("Unavailable template"));
		assertThrows(java.io.IOException.class, () -> RobotFirmwareCatalog.export(project));
	}
}
