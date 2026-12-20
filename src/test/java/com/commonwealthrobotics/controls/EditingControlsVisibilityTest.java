package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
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
import com.commonwealthrobotics.controls.bezier.BezierHandleControllers;
import com.commonwealthrobotics.controls.bezier.BezierHandleController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.commonwealthrobotics.robot.LimbControlManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.scene.PerspectiveCamera;
import javafx.scene.transform.Affine;

class EditingControlsVisibilityTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void repeatedStateIsIdempotentAndBothTransitionsInvalidateOldLayouts() {
		EditingControlsVisibility visibility = new EditingControlsVisibility();
		long before = visibility.revision();
		assertTrue(visibility.accepts(before));
		assertTrue(visibility.setSuppressed(true));
		long moving = visibility.revision();
		assertFalse(visibility.setSuppressed(true));
		assertEquals(moving, visibility.revision());
		assertFalse(visibility.accepts(before));
		assertFalse(visibility.accepts(moving));
		assertTrue(visibility.setSuppressed(false));
		assertFalse(visibility.setSuppressed(false));
		assertFalse(visibility.accepts(before));
		assertFalse(visibility.accepts(moving));
		assertTrue(visibility.accepts(visibility.revision()));
	}

	@Test
	void motionHidesAllOwnersAndRestoresFreshBoundsWithoutChangingSelectionOrMode() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			assertEquals(0, f.session.getSellectedBounds().getCenterX(), 1e-8);
			f.session.updateControls();
			assertEquals(1, f.work.size());
			assertTrue(f.session.setEditingControlsSuppressed(true));
			verify(f.controls).hideEditingControls();
			verify(f.limbs).hideEditingControls();
			verify(f.bezier).updateControls();
			assertFalse(f.session.setEditingControlsSuppressed(true));
			for (int i = 0; i < 10; i++)
				f.session.updateControls();
			assertEquals(1, f.work.size());
			f.pose.setTx(40);
			assertTrue(f.session.setEditingControlsSuppressed(false));
			assertEquals(2, f.work.size());
			f.drain();
			assertEquals(40, f.displayedBounds().getCenterX(), 1e-8);
			verify(f.controls).refreshDisplayMode();
			verify(f.controls, never()).setMode(any(SpriteDisplayMode.class));
			assertEquals(Collections.singletonList("part"), f.session.selectedSnapshot());
			assertFalse(f.session.setEditingControlsSuppressed(false));
			assertTrue(f.work.isEmpty());
		});
	}

	@Test
	void restartingMotionDiscardsThePreviousStopRefresh() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.setEditingControlsSuppressed(true);
			f.pose.setTx(10);
			f.session.setEditingControlsSuppressed(false);
			f.session.setEditingControlsSuppressed(true);
			f.pose.setTx(70);
			f.session.setEditingControlsSuppressed(false);
			f.drain();
			assertEquals(70, f.displayedBounds().getCenterX(), 1e-8);
		});
	}

	@Test
	void joystickMotionDoesNotLeaveAPendingLimbRefreshSuspended() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.beginLimbMove();
			f.session.finishLimbMove();
			assertTrue(f.session.isLimbMoveActive());
			f.session.setEditingControlsSuppressed(true);
			f.drain();
			assertFalse(f.session.isLimbMoveActive());
			f.pose.setTx(25);
			f.session.setEditingControlsSuppressed(false);
			f.drain();
			assertEquals(25, f.displayedBounds().getCenterX(), 1e-8);
		});
	}

	@Test
	void closingTheProjectWhileMovingDoesNotReshowItsControls() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.setEditingControlsSuppressed(true);
			when(f.project.isOpen()).thenReturn(false);
			f.session.setEditingControlsSuppressed(false);
			assertTrue(f.work.isEmpty());
			verify(f.controls, never()).refreshDisplayMode();
			verify(f.bezier).setSelected(false);
		});
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final ControlSprites controls = mock(ControlSprites.class);
		final LimbControlManager limbs = mock(LimbControlManager.class);
		final BezierHandleController bezier = mock(BezierHandleController.class);
		final BezierHandleControllers bezierControllers = new BezierHandleControllers();
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = new CaDoodleFile();
		final Affine pose = new Affine();
		final List<Runnable> work = new ArrayList<>();

		Fixture() throws Exception {
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(camera.getCamera()).thenReturn(new PerspectiveCamera());
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(camera.getZoomScale()).thenReturn(1.0);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			when(engine.getFlyingCamera()).thenReturn(camera);
			set("ap", project);
			set("engine", engine);
			set("controls", controls);
			set("limbs", limbs);
			BezierLoftOperation operation = mock(BezierLoftOperation.class);
			when(bezier.getOperation()).thenReturn(operation);
			bezierControllers.register(operation, () -> bezier);
			set("bezierHandleControllers", bezierControllers);
			set("bezierSourceChanges", new HashMap<>());
			set("meshes", new HashMap<>());
			set("limbBounds", new LimbBoundsLifecycle());
			set("editingControlsVisibility", new EditingControlsVisibility());
			set("robotBodyPreview", new RobotBodyMovePreview());
			CSG part = new Cube(10).toCSG().setName("part");
			part.setManipulator(pose);
			session.setSelected(new LinkedHashSet<>(Collections.singletonList(part)));
			doAnswer(call -> {
				work.add((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
		}

		void set(String name, Object value) throws Exception {
			Field field = SelectionSession.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(session, value);
		}

		void drain() {
			while (!work.isEmpty())
				work.remove(0).run();
		}

		Bounds displayedBounds() {
			ArgumentCaptor<Bounds> bounds = ArgumentCaptor.forClass(Bounds.class);
			verify(controls).updateControls(anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyDouble(),
					anyDouble(), anyDouble(), anyDouble(), anyList(), bounds.capture(), any(), anyDouble());
			return bounds.getValue();
		}
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> work = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(work);
		work.get(30, TimeUnit.SECONDS);
	}
}
