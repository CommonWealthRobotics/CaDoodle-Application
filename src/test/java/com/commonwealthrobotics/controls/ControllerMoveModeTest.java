package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;

class ControllerMoveModeTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void sourceUsesIdentityAndSelectionChangesAndCancellationResetTheMode() {
		ControllerMoveMode mode = new ControllerMoveMode();
		Object source = new String("source");
		List<String> names = new ArrayList<>(Arrays.asList("a", "b"));
		mode.activate(source, names);
		names.clear();
		assertTrue(mode.isActive(source));
		assertFalse(mode.isActive(new String("source")));
		mode.selectionChanged(Arrays.asList("b", "a"));
		assertTrue(mode.isActive());
		mode.selectionChanged(Collections.singletonList("a"));
		assertFalse(mode.isActive());
		mode.activate(source, Collections.singletonList("a"));
		mode.cancel();
		assertFalse(mode.matches(Collections.singletonList("a")));
		assertThrows(IllegalArgumentException.class, () -> mode.activate(source, Collections.emptyList()));
	}

	@Test
	void sessionSelectsExactlyTogglesOffAndClearsOnOperationStart() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			Object source = new Object();
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			assertTrue(f.session.isControllerMoveModeActive(source));
			assertEquals(Collections.singletonList("controller"), f.session.selectedSnapshot());
			assertFalse(f.preview.hasTargets());
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			assertFalse(f.session.isControllerMoveModeActive(source));
			assertTrue(f.preview.hasTargets());
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			f.session.onOperationStart(new MoveCenter());
			assertFalse(f.session.isControllerMoveModeActive(source));
			assertFalse(f.preview.hasTargets());
		});
	}

	@Test
	void cancellationInitializationAndRegenerationResetTheMode() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			Object source = new Object();
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			f.session.cancelOperationModes();
			assertFalse(f.session.isControllerMoveModeActive(source));
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			f.session.onInitializationStart();
			assertFalse(f.session.isControllerMoveModeActive(source));
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			f.session.onRegenerateStart(new MoveCenter());
			assertFalse(f.session.isControllerMoveModeActive(source));
		});
	}

	@Test
	void missingNamesAndBusyProjectDoNotPartiallyActivateOrQueueActivation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			Object source = new Object();
			f.session.toggleControllerMoveMode(source, Arrays.asList("controller", "missing"));
			assertFalse(f.session.isControllerMoveModeActive(source));
			assertTrue(f.session.selectedSnapshot().isEmpty());
			when(f.file.isOperationRunning()).thenReturn(true);
			f.session.toggleControllerMoveMode(source, Collections.singletonList("controller"));
			when(f.file.isOperationRunning()).thenReturn(false);
			assertFalse(f.session.isControllerMoveModeActive(source));
		});
	}

	@Test
	void commitMovesOnlyTheSelectedControllerInWorldSpaceOnARotatedBody() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.toggleControllerMoveMode(new Object(), Collections.singletonList("controller"));
			TransformNR before = f.base.getFiducialToGlobalTransform().copy();
			TransformNR frame = RobotBodyTransforms.worldFromRoot(f.base);
			TransformNR delta = new TransformNR(7, -3, 11, new RotationNR(15, 35, -20));
			f.session.commitMove(delta, Collections.singletonList("controller"));
			ArgumentCaptor<CaDoodleOperation> captured = ArgumentCaptor.forClass(CaDoodleOperation.class);
			verify(f.project).addOp(captured.capture());
			MoveCenter move = (MoveCenter) captured.getValue();
			move.setCaDoodleFile(f.file);
			List<CSG> result = move.process(f.state);
			assertEquals(3, result.size());
			assertSame(f.state.get(0), CaDoodleFile.getByName(result, "body"));
			assertSame(f.state.get(2), CaDoodleFile.getByName(result, "other-controller"));
			CSG moved = CaDoodleFile.getByName(result, "controller");
			CSG expected = f.state.get(1)
					.transformed(TransformFactory.nrToCSG(frame.inverse().times(delta).times(frame)));
			assertEquals(expected.getMinX(), moved.getMinX(), 1e-8);
			assertEquals(expected.getMinY(), moved.getMinY(), 1e-8);
			assertEquals(expected.getMinZ(), moved.getMinZ(), 1e-8);
			assertEquals(expected.getMaxX(), moved.getMaxX(), 1e-8);
			move.undo();
			move.redo();
			assertEquals(0, before.getMatrixTransform()
					.minus(f.base.getFiducialToGlobalTransform().getMatrixTransform()).normF(), 1e-8);
		});
	}

	@Test
	void pendingCancellationResetsPreviewAndRejectsQueuedRequests() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.toggleControllerMoveMode(new Object(), Collections.singletonList("controller"));
			f.session.moveInCameraFrame(new TransformNR(1, 0, 0));
			ArgumentCaptor<Runnable> queued = ArgumentCaptor.forClass(Runnable.class);
			verify(f.session).submit(queued.capture());
			long pendingGeneration = ((ControllerMoveMode) f.get("controllerMoveMode")).generation();
			Thread discarded = new Thread();
			f.session.timeoutMoveThread = discarded;
			f.set("sessionDeltaX", 12.0);
			f.set("sessionDeltaY", 3.0);
			f.set("sessionDeltaZ", -4.0);
			reset(f.manipulation);
			f.session.cancelControllerMoveMode();
			assertNull(f.session.timeoutMoveThread);
			assertEquals(0.0, f.get("sessionDeltaX"));
			assertEquals(0.0, f.get("sessionDeltaY"));
			assertEquals(0.0, f.get("sessionDeltaZ"));
			verify(f.manipulation).reset();
			reset(f.file);
			queued.getValue().run();
			assertFalse(f.session.commitPendingMove(pendingGeneration, discarded).isPresent());
			verify(f.file, never()).isOperationRunning();
			verify(f.project, never()).addOp(any());
		});
	}

	@Test
	void discardedWorkerCannotClearNewWorkerOrItsApplyingFlag() throws Exception {
		Fixture f = new Fixture();
		Thread discarded = new Thread();
		Thread current = new Thread();
		f.session.timeoutMoveThread = current;
		f.set("applyingMoveOperation", true);
		f.session.finishPendingMove(discarded);
		assertSame(current, f.session.timeoutMoveThread);
		assertEquals(true, f.get("applyingMoveOperation"));
		f.session.finishPendingMove(current);
		assertNull(f.session.timeoutMoveThread);
		assertEquals(false, f.get("applyingMoveOperation"));
	}

	@Test
	void tokensInvalidateQueuedAndDebouncedRequestsAcrossModeTransitions() {
		ControllerMoveMode mode = new ControllerMoveMode();
		long normal = mode.generation();
		mode.cancel();
		assertTrue(mode.isCurrent(normal));
		mode.activate(new Object(), Collections.singletonList("controller"));
		assertFalse(mode.isCurrent(normal));
		long pending = mode.generation();
		assertTrue(mode.isCurrent(pending));
		mode.cancel();
		assertFalse(mode.isCurrent(pending));
		mode.activate(new Object(), Collections.singletonList("controller"));
		assertFalse(mode.isCurrent(pending));
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final MobileBase base = new MobileBase();
		final RobotBodyMovePreview preview = new RobotBodyMovePreview();
		final com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation manipulation = mock(
				com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation.class);
		final List<CSG> state = new ArrayList<>();

		Fixture() throws Exception {
			when(project.get()).thenReturn(file);
			when(project.isOpen()).thenReturn(true);
			when(file.getCurrentState()).thenReturn(state);
			when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			when(builder.getMobileBase()).thenReturn(base);
			HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
			robots.put("robot", builder);
			when(file.getRobots()).thenReturn(robots);
			base.setRobotToFiducialTransform(new TransformNR(2, 3, 4, new RotationNR(10, -15, 5)));
			RobotBodyTransforms.setPose(base, new TransformNR(10, 20, 30, new RotationNR(5, 35, -10)));
			for (String name : Arrays.asList("body", "controller", "other-controller"))
				state.add(RobotBodyTransforms.attach(file, new Cube(2).toCSG().movex(12).setName(name), "robot", base));
			LinkedHashSet<CSG> selected = new LinkedHashSet<>();
			set("selected", selected);
			set("ap", project);
			set("meshes", new HashMap<>());
			set("robotBodyPreview", preview);
			set("controllerMoveMode", new ControllerMoveMode());
			set("moveGate", new Object());
			set("manipulation", manipulation);
			set("bezierLoftPicking", new com.commonwealthrobotics.controls.bezier.BezierLoftPicking());
			set("bezierHandleControllers", new com.commonwealthrobotics.controls.bezier.BezierHandleControllers());
			set("bezierSliceBindings", new com.commonwealthrobotics.controls.bezier.BezierSliceBindings());
			set("bezierSourceChanges", new HashMap<>());
			set("parametrics", new javafx.scene.layout.VBox());
			set("selectionListeners", new ArrayList<Runnable>());
			set("operationStartListeners", new ArrayList<Runnable>());
			set("updateRobotLab", (Runnable) () -> {});
			when(session.getSelected()).thenReturn(selected);
			when(session.getCurrentState()).thenReturn(state);
			when(session.isEditingControlsSuppressed()).thenReturn(true);
			doCallRealMethod().when(session).toggleControllerMoveMode(any(), anyList());
			doCallRealMethod().when(session).cancelControllerMoveMode();
			doCallRealMethod().when(session).cancelOperationModes();
			doCallRealMethod().when(session).onInitializationStart();
			doCallRealMethod().when(session).onRegenerateStart(any());
			doCallRealMethod().when(session).isControllerMoveModeActive(any());
			doCallRealMethod().when(session).selectedSnapshot();
			doCallRealMethod().when(session).selectAllFromCurrentState(any());
			doCallRealMethod().when(session).onOperationStart(any());
			doCallRealMethod().when(session).commitMove(any(), anyList());
			doCallRealMethod().when(session).finishPendingMove(any());
			doCallRealMethod().when(session).commitPendingMove(anyLong(), any());
			doCallRealMethod().when(session).moveInCameraFrame(any());
		}

		Object get(String name) throws Exception {
			Field field = SelectionSession.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(session);
		}

		void set(String name, Object value) throws Exception {
			Field field = SelectionSession.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(session, value);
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
		task.get(30, TimeUnit.SECONDS);
	}
}
