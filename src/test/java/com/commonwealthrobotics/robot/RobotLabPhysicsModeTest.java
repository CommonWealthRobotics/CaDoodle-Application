package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;

import javafx.application.Platform;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;

class RobotLabPhysicsModeTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void activeEditorUpdatesAndCancellationExitBeforeSchedulingOrQueryingSelection() throws Exception {
		SelectionSession session = mock(SelectionSession.class);
		when(session.isPhysicsActive()).thenReturn(true);
		RobotLab lab = mock(RobotLab.class, CALLS_REAL_METHODS);
		set(lab, "session", session);
		lab.updateDisplay();
		lab.onCancel();
		lab.makeRobot();
		for (String method : new String[]{"setupMainPanel", "setupTabs", "setupLimbsPanel", "setupControllersPanel",
				"refreshOptions"})
			invoke(lab, method);
		verify(session, never()).submit(any(Runnable.class));
		verify(session, never()).selectedSnapshot();
		verify(session, never()).getSelectedCSG(any());
	}

	@Test
	void physicsKeepsControlTabUsableAndRestoresEditorTabAvailability() throws Exception {
		onFx(() -> {
			SelectionSession session = mock(SelectionSession.class);
			RobotLab lab = mock(RobotLab.class, CALLS_REAL_METHODS);
			set(lab, "restoration", new RobotRestorationCoordinator(
					mock(java.util.concurrent.ScheduledExecutorService.class), System::nanoTime));
			LimbControlManager limbs = mock(LimbControlManager.class);
			Tab body = new Tab();
			Tab head = new Tab();
			head.setDisable(true);
			Tab physics = new Tab();
			TabPane tabs = new TabPane(body, head, physics);
			set(lab, "session", session);
			com.commonwealthrobotics.ActiveProject project = mock(com.commonwealthrobotics.ActiveProject.class);
			com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile file = mock(
					com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile.class);
			when(project.get()).thenReturn(file);
			when(file.getRobots()).thenReturn(new java.util.HashMap<>());
			when(file.getMobileBases()).thenReturn(new java.util.ArrayList<>());
			set(lab, "ap", project);
			set(lab, "cameraTracking",
					new PhysicsCameraTracking(mock(com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.class)));
			set(lab, "cameraInput", new com.commonwealthrobotics.robot.gamecontroller.PhysicsCameraInput(value -> {
			}, value -> {
			}));
			set(lab, "jogController", new com.commonwealthrobotics.robot.gamecontroller.FxmlJogWidget((name, value) -> {
			}));
			set(lab, "fiducialPlacement",
					new RobotFiducialPlacement(session, mock(com.commonwealthrobotics.ActiveProject.class),
							mock(com.commonwealthrobotics.WorkplaneManager.class), () -> {
							}));
			set(lab, "calibrationStand",
					new RobotCalibrationStandAction(session, mock(com.commonwealthrobotics.ActiveProject.class),
							java.util.Optional::empty, new javafx.scene.control.Button(), () -> {
							}));
			set(lab, "manager", limbs);
			set(lab, "bodyTab", body);
			set(lab, "headTab", head);
			set(lab, "advancedTab", physics);
			set(lab, "robotLabTabPane", tabs);
			when(session.isPhysicsActive()).thenReturn(true);
			invoke(lab, "updatePhysicsMode");
			assertTrue(body.isDisable());
			assertTrue(head.isDisable());
			assertFalse(physics.isDisable());
			assertFalse(tabs.isDisabled());
			assertSame(physics, tabs.getSelectionModel().getSelectedItem());
			verify(limbs).hideEditingControls();
			verify(session, never()).submit(any(Runnable.class));
			when(session.isPhysicsActive()).thenReturn(false);
			invoke(lab, "updatePhysicsMode");
			assertFalse(body.isDisable());
			assertTrue(head.isDisable());
			verify(session).submit(any(Runnable.class));
		});
	}

	private static void set(RobotLab lab, String name, Object value) throws Exception {
		Field field = RobotLab.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(lab, value);
	}

	private static void invoke(RobotLab lab, String name) throws Exception {
		Method method = RobotLab.class.getDeclaredMethod(name);
		method.setAccessible(true);
		method.invoke(lab);
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
