package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;

class RobotFirmwareCatalogTest {
	@TempDir
	Path directory;

	@Test
	void requestsOneWholeProjectExportAndDisplaysTheSharedFirmwareFolder() throws Exception {
		CaDoodleFile project = mock(CaDoodleFile.class);
		MobileBaseBuilder first = mock(MobileBaseBuilder.class);
		MobileBaseBuilder second = mock(MobileBaseBuilder.class);
		HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		robots.put("second", second);
		robots.put("first", first);
		when(project.getRobots()).thenReturn(robots);
		when(first.getFirmware(project)).thenReturn(directory.resolve("Firmware").toFile());
		assertEquals(Optional.of(directory.resolve("Firmware").toFile()), RobotFirmwareCatalog.export(project));
		verify(first).getFirmware(project);
		verify(second, never()).getFirmware(project);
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

	@Test
	void numberedLabelsUseFrontTabControllerOrderInsteadOfFolderAlphabeticalOrder() {
		CaDoodleFile project = mock(CaDoodleFile.class);
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		robots.put("robot-operation", builder);
		when(project.getRobots()).thenReturn(robots);
		AddRobotController first = controller("zebra-device-id");
		AddRobotController second = controller("alpha-device-id");
		when(builder.getControllers()).thenReturn(new ArrayList<>(Arrays.asList(first, second)));
		Map<String, String> labels = RobotFirmwareCatalog.labels(project);
		assertEquals(RobotText.text("robot.type.controller"), labels.get("Controller"));
		String type = RobotText.controllerType(first.getController().getType());
		assertEquals(RobotText.text("robot.firmware.robot", 1, type),
				labels.get("robot-operation-zebra-device-id-Robot"));
		assertEquals(RobotText.text("robot.firmware.robot", 2, type),
				labels.get("robot-operation-alpha-device-id-Robot"));
		assertEquals(3, labels.size());
	}

	private static AddRobotController controller(String name) {
		AddRobotController controller = mock(AddRobotController.class);
		ControllerOption option = mock(ControllerOption.class);
		when(controller.getName()).thenReturn(name);
		when(controller.getController()).thenReturn(option);
		when(option.getType()).thenReturn("Micro:BIT ElecFreak");
		return controller;
	}
}
