package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.commonwealthrobotics.robot.RobotText;
import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsManager;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import javafx.application.Platform;

class CaDoodlePhysicsCacheDirectoryTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@ParameterizedTest
	@CsvSource({"My Robot,My Robot", "Robot/Arm,Robot_Arm", "Robot:Arm,Robot_Arm", "Robot\\Arm,Robot_Arm",
			"Robot*?\"<>|,Robot______", "../Robot,.._Robot", "ロボット,ロボット"})
	void sessionsUseProjectNamesAndUniqueIdsBelowTheWorkspacePhysicsDirectory(String name, String prefix)
			throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			File parent = new File(ScriptingEngine.getWorkspace(), "MuJoCo_Physics");
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(file.getMyProjectName()).thenReturn(name);
			try (CaDoodlePhysicsControls first = new CaDoodlePhysicsControls(file, RobotText.bundle());
					CaDoodlePhysicsControls second = new CaDoodlePhysicsControls(file, RobotText.bundle())) {
				File firstDirectory = directory(first);
				File secondDirectory = directory(second);
				assertEquals(parent, firstDirectory.getParentFile());
				assertEquals(parent, secondDirectory.getParentFile());
				assertNotEquals(firstDirectory, secondDirectory);
				for (File directory : new File[]{firstDirectory, secondDirectory}) {
					assertTrue(directory.getName().startsWith(prefix + "-"));
					String suffix = directory.getName().substring(prefix.length() + 1);
					assertEquals(suffix, UUID.fromString(suffix).toString());
				}
			}
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static File directory(CaDoodlePhysicsControls controls) throws Exception {
		Field manager = CaDoodlePhysicsControls.class.getDeclaredField("manager");
		manager.setAccessible(true);
		Field directory = CaDoodlePhysicsManager.class.getDeclaredField("workingDirectory");
		directory.setAccessible(true);
		return (File) directory.get(manager.get(controls));
	}
}
