package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import javafx.application.Platform;

class PhysicsRestorationLifecycleTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void onlyEndedSessionsRestoreTheirOwnDocumentAndOperationCancellationWins() throws Exception {
		FutureTask<Void> test = new FutureTask<>(() -> {
			ActiveProject project = mock(ActiveProject.class);
			SelectionSession selection = mock(SelectionSession.class);
			List<CaDoodleFile> restored = new ArrayList<>();
			RobotPhysicsPanel panel = new RobotPhysicsPanel(project, selection, restored::add);
			CaDoodleFile first = mock(CaDoodleFile.class);
			CaDoodleFile second = mock(CaDoodleFile.class);
			Object firstToken = new Object();
			Object secondToken = new Object();
			try {
				activity(panel, firstToken, first, false);
				assertTrue(restored.isEmpty());
				activity(panel, firstToken, first, true);
				activity(panel, firstToken, first, false);
				activity(panel, firstToken, first, false);
				assertEquals(Arrays.asList(first), restored);
				activity(panel, secondToken, second, true);
				panel.onOperationStart(null);
				activity(panel, secondToken, second, false);
				assertEquals(Arrays.asList(first), restored);
				activity(panel, secondToken, second, true);
				activity(panel, secondToken, second, false);
				assertEquals(Arrays.asList(first, second), restored);
			} finally {
				panel.close();
			}
			return null;
		});
		Platform.runLater(test);
		test.get(10, TimeUnit.SECONDS);
	}

	private static void activity(RobotPhysicsPanel panel, Object token, CaDoodleFile file, boolean active)
			throws Exception {
		Method method = RobotPhysicsPanel.class.getDeclaredMethod("sessionActivity", Object.class, CaDoodleFile.class,
				boolean.class);
		method.setAccessible(true);
		method.invoke(panel, token, file, active);
	}
}
