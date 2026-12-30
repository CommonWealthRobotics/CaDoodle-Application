package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.FailedToApplyOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;

import javafx.application.Platform;
import javafx.scene.control.Button;

class RobotCalibrationStandActionTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void visibilityRequiresRobotAndBusyOrPhysicsDisablesAction() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			assertFalse(f.button.isVisible());
			assertFalse(f.button.isManaged());
			f.selected.set(Optional.of("robot"));
			f.action.refresh();
			assertTrue(f.button.isVisible());
			assertTrue(f.button.isManaged());
			assertFalse(f.button.isDisabled());
			when(f.file.isOperationRunning()).thenReturn(true);
			f.action.refresh();
			assertTrue(f.button.isDisabled());
			f.action.run();
			assertTrue(f.queued.isEmpty());
			when(f.file.isOperationRunning()).thenReturn(false);
			when(f.session.isPhysicsActive()).thenReturn(true);
			f.action.refresh();
			assertTrue(f.button.isDisabled());
			f.action.run();
			assertTrue(f.queued.isEmpty());
			when(f.project.isOpen()).thenReturn(false);
			f.action.refresh();
			assertFalse(f.button.isVisible());
		});
	}

	@Test
	void submissionCapturesRobotAndSelectsNewOutputs() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.selected.set(Optional.of("robot"));
			f.action.refresh();
			eu.mihosoft.vrl.v3d.CSG output = mock(eu.mihosoft.vrl.v3d.CSG.class);
			when(output.getName()).thenReturn("stand-output");
			when(f.file.getCurrentState()).thenReturn(java.util.Collections.singletonList(output));
			when(f.session.addOp(any(CalibrationStand.class))).thenAnswer(call -> {
				CalibrationStand operation = (CalibrationStand) call.getArguments()[0];
				assertEquals("robot", operation.getRobotName());
				operation.addNameInThisOperation("stand-output");
				return new Thread(() -> {
				});
			});
			f.button.fire();
			verify(f.prepare).run();
			f.selected.set(Optional.of("another"));
			assertEquals(1, f.queued.size());
			f.queued.remove().run();
			verify(f.session).addOp(any(CalibrationStand.class));
			verify(f.session).selectAll(java.util.Collections.singletonList("stand-output"));
		});
	}

	@Test
	void repeatedPressesRegenerateTheSameAppliedStandWithoutAddingAnOperation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.selected.set(Optional.of("robot"));
			CalibrationStand existing = new CalibrationStand().setRobotName("robot");
			f.timeline.add(new CalibrationStand().setRobotName("different-robot"));
			f.timeline.add(existing);
			f.timeline.add(new CalibrationStand().setRobotName("robot"));
			when(f.project.regenerateFrom(f.file, existing)).thenReturn(new Thread(() -> {
			}));
			for (int press = 0; press < 2; press++) {
				f.action.run();
				f.queued.remove().run();
			}
			verify(f.project, times(2)).regenerateFrom(f.file, existing);
			verify(f.project, times(2)).save();
			verify(f.session, never()).addOp(any(CalibrationStand.class));
			assertEquals(3, f.timeline.size());
		});
	}

	@Test
	void undoneStandIsNotReusedAndAnotherRobotsStandDoesNotBlockCreation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.selected.set(Optional.of("robot"));
			f.timeline.add(new CalibrationStand().setRobotName("different-robot"));
			f.timeline.add(new CalibrationStand().setRobotName("robot"));
			when(f.file.getCurrentIndex()).thenReturn(1);
			f.action.run();
			f.queued.remove().run();
			verify(f.session).addOp(any(CalibrationStand.class));
			verify(f.project, never()).regenerateFrom(any(CaDoodleFile.class), any(CaDoodleOperation.class));
		});
	}

	@Test
	void queuedPressRechecksForAnExistingStandAndDoesNotDuplicateOnRegenerationFailure() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.selected.set(Optional.of("robot"));
			f.action.run();
			CalibrationStand existing = new CalibrationStand().setRobotName("robot");
			f.timeline.add(existing);
			when(f.project.regenerateFrom(f.file, existing)).thenThrow(new FailedToApplyOperation("Test failure"));
			f.queued.remove().run();
			verify(f.project).regenerateFrom(f.file, existing);
			verify(f.session, never()).addOp(any(CalibrationStand.class));
			verify(f.project, never()).save();
		});
	}

	@Test
	void failedGenerationLeavesTheRobotSelectionAlone() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.selected.set(Optional.of("robot"));
			when(f.session.addOp(any(CalibrationStand.class))).thenReturn(new Thread(() -> {
			}));
			f.action.run();
			f.queued.remove().run();
			verify(f.session, never()).selectAll(anyList());
		});
	}

	@Test
	void queuedSubmissionRejectsReplacedProjectRemovedRobotAndPhysics() throws Exception {
		onFx(() -> {
			for (String invalidation : new String[]{"project", "robot", "physics", "busy"}) {
				Fixture f = new Fixture();
				f.selected.set(Optional.of("robot"));
				f.action.run();
				if (invalidation.equals("project"))
					when(f.project.get()).thenReturn(mock(CaDoodleFile.class));
				else if (invalidation.equals("robot"))
					f.robots.clear();
				else if (invalidation.equals("physics"))
					when(f.session.isPhysicsActive()).thenReturn(true);
				else
					when(f.file.isOperationRunning()).thenReturn(true);
				f.queued.remove().run();
				verify(f.session, never()).addOp(any(CalibrationStand.class));
			}
		});
	}

	private static class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		final ArrayList<CaDoodleOperation> timeline = new ArrayList<>();
		final AtomicReference<Optional<String>> selected = new AtomicReference<>(Optional.empty());
		final Queue<Runnable> queued = new ArrayDeque<>();
		final Button button = new Button();
		final Runnable prepare = mock(Runnable.class);
		final RobotCalibrationStandAction action;

		Fixture() {
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			robots.put("robot", mock(MobileBaseBuilder.class));
			when(file.getRobots()).thenReturn(robots);
			when(file.getOperations()).thenReturn(timeline);
			when(file.getCurrentIndex()).thenAnswer(call -> timeline.size());
			doAnswer(call -> {
				queued.add((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
			action = new RobotCalibrationStandAction(session, project, selected::get, button, prepare);
		}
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
		task.get(20, TimeUnit.SECONDS);
	}
}
