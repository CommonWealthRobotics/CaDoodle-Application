package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICaDoodleStateUpdate;

import javafx.application.Platform;
import javafx.scene.Node;

class RobotPhysicsPanelTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void waitsForAnOpenInitializedDocument() throws Exception {
		onFx(() -> {
			ActiveProject project = mock(ActiveProject.class);
			RobotPhysicsPanel panel = new RobotPhysicsPanel(project);
			try {
				assertTrue(panel.isDisabled());
				assertTrue(panel.getChildren().isEmpty());
				CaDoodleFile file = mock(CaDoodleFile.class);
				when(file.getMyProjectName()).thenReturn("Physics panel");
				when(project.isOpen()).thenReturn(true);
				when(project.get()).thenReturn(file);
				panel.onUpdate(Collections.emptyList(), null, file);
				assertTrue(panel.isDisabled());
				assertEquals(1, panel.getChildren().size());
				when(file.isInitialized()).thenReturn(true);
				panel.onInitializationDone();
				assertFalse(panel.isDisabled());
				panel.onRegenerateStart(null);
				assertTrue(panel.isDisabled());
				panel.onRegenerateDone();
				assertFalse(panel.isDisabled());
			} finally {
				panel.close();
			}
		});
	}

	@Test
	void reusesControlsForSameFileAndClosesThemWhenProjectChanges() throws Exception {
		CaDoodleFile first = mock(CaDoodleFile.class);
		CaDoodleFile second = mock(CaDoodleFile.class);
		CountDownLatch detached = new CountDownLatch(2);
		for (CaDoodleFile file : new CaDoodleFile[]{first, second}) {
			when(file.getMyProjectName()).thenReturn("Physics panel");
			doAnswer(call -> {
				detached.countDown();
				return file;
			}).when(file).removeListener(any(ICaDoodleStateUpdate.class));
		}
		onFx(() -> {
			ActiveProject project = mock(ActiveProject.class);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(first);
			when(first.isInitialized()).thenReturn(true);
			when(second.isInitialized()).thenReturn(true);
			RobotPhysicsPanel panel = new RobotPhysicsPanel(project);
			try {
				Node original = panel.getChildren().get(0);
				panel.onUpdate(Collections.emptyList(), null, first);
				assertSame(original, panel.getChildren().get(0));
				when(project.get()).thenReturn(second);
				panel.onInitializationDone();
				assertNotSame(original, panel.getChildren().get(0));
				when(project.isOpen()).thenReturn(false);
				panel.onUpdate(Collections.emptyList(), null, second);
				assertTrue(panel.getChildren().isEmpty());
				assertTrue(panel.isDisabled());
			} finally {
				panel.close();
			}
			verify(project).removeListener(panel);
		});
		assertTrue(detached.await(10, TimeUnit.SECONDS), "Closed widgets detach listeners on their background worker");
		verify(first).removeListener(any(ICaDoodleStateUpdate.class));
		verify(second).removeListener(any(ICaDoodleStateUpdate.class));
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(20, TimeUnit.SECONDS);
	}
}
