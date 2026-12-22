package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.robot.LimbControlManager;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.shape.MeshView;

class PhysicsAuxiliaryControlsTest extends JavaFxTest {
	@Test
	void controlUpdatesReturnBeforeCameraGeometryOrSelectionAccess() throws Exception {
		SelectionSession session = activeSession();
		ControlSprites controls = mock(ControlSprites.class, CALLS_REAL_METHODS);
		ActiveProject project = mock(ActiveProject.class);
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		put(controls, "session", session);
		put(controls, "ap", project);
		put(controls, "engine", engine);
		controls.updateControls(0, 0, 0, 0, 0, 0, 0, 0, null, null, null, 0);
		controls.updateHandleOrientations(null);
		controls.updateLines();
		controls.refreshDisplayMode();
		invoke(controls, "updateLimbCamera", new Class<?>[]{double.class, double.class, double.class}, 0.0, 0.0, 0.0);
		onFx(() -> {
		});
		verifyZeroInteractions(project, engine);
		verify(session, never()).getCurrentStateSelected();
		verify(session, never()).getSelected();
		verify(session, never()).hideHalos();
	}

	@Test
	void limbUpdatesReturnBeforeCameraBaseRenderOrSelectionAccess() throws Exception {
		SelectionSession session = activeSession();
		LimbControlManager limbs = mock(LimbControlManager.class, CALLS_REAL_METHODS);
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		put(limbs, "session", session);
		put(limbs, "camera", camera);
		limbs.update(builder);
		limbs.show(null);
		limbs.threeDTarget(0, 0, 0, null, false, 0);
		invoke(limbs, "updateControls", new Class<?>[0]);
		invoke(limbs, "saveChanges", new Class<?>[0]);
		verifyZeroInteractions(camera, builder);
		verify(session, never()).getCurrentStateSelected();
	}

	@Test
	void physicsBlocksWorkplanePicksAndPlacementBeforeReadingEventsOrGeometry() throws Exception {
		WorkplaneManager plane = mock(WorkplaneManager.class, CALLS_REAL_METHODS);
		SelectionSession session = activeSession();
		ActiveProject project = mock(ActiveProject.class);
		Runnable callback = mock(Runnable.class);
		put(plane, "session", session);
		put(plane, "ap", project);
		put(plane, "active", true);
		put(plane, "onCancel", callback);
		TransformNR pose = new TransformNR();
		put(plane, "currentAbsolutePose", pose);
		plane.handle(null);
		plane.doClickEvent(null);
		invoke(plane, "captureObjectPress", new Class<?>[]{javafx.scene.input.MouseEvent.class}, (Object) null);
		assertSame(pose, plane.pickInteractionToPose(null));
		assertFalse(plane.objectNameAt(null).isPresent());
		plane.pickPlane(callback, callback, null);
		plane.pickObjectContact(null, null, callback);
		plane.completeObjectPlacement(true);
		plane.setPin(pose);
		plane.placeWorkplaneVisualization();
		plane.cancel();
		assertTrue(plane.isActive());
		verifyZeroInteractions(project, callback);
		verify(session, never()).getMeshes();
	}

	@Test
	void workplaneVisibilityRestoresEachIndicatorWithoutCancelOrGroundChanges() throws Exception {
		onFx(() -> {
			WorkplaneManager plane = mock(WorkplaneManager.class, CALLS_REAL_METHODS);
			SelectionSession session = activeSession();
			GridHolder grid = mock(GridHolder.class);
			when(grid.isVisible()).thenReturn(true);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			Runnable cancel = mock(Runnable.class);
			MeshView visible = new MeshView();
			MeshView hidden = new MeshView();
			hidden.setVisible(false);
			put(plane, "session", session);
			put(plane, "wpPick", grid);
			put(plane, "engine", engine);
			put(plane, "active", true);
			put(plane, "onCancel", cancel);
			put(plane, "objectPickRevision", new java.util.concurrent.atomic.AtomicLong());
			put(plane, "indicatorMeshs", Arrays.asList(visible, hidden));
			put(plane, "indicatorVisibilityBeforePhysics", new IdentityHashMap<MeshView, Boolean>());
			invoke(plane, "updatePhysicsVisibility", new Class<?>[0]);
			invoke(plane, "updatePhysicsVisibility", new Class<?>[0]);
			assertFalse(visible.isVisible());
			assertFalse(hidden.isVisible());
			when(session.isPhysicsActive()).thenReturn(false);
			invoke(plane, "updatePhysicsVisibility", new Class<?>[0]);
			assertTrue(visible.isVisible());
			assertFalse(hidden.isVisible());
			assertTrue(plane.isActive());
			verify(grid).setVisible(true);
			verifyZeroInteractions(engine, cancel);
		});
	}

	@Test
	void rulerHidesAndRestoresCancelWithoutDisablingRulerOrWritingDocument() throws Exception {
		onFx(() -> {
			for (boolean initiallyVisible : new boolean[]{false, true}) {
				RulerManager ruler = mock(RulerManager.class, CALLS_REAL_METHODS);
				SelectionSession session = activeSession();
				ActiveProject project = mock(ActiveProject.class);
				WorkplaneManager plane = mock(WorkplaneManager.class);
				Button cancel = new Button();
				put(ruler, "session", session);
				put(ruler, "ap", project);
				put(ruler, "workplane", plane);
				put(ruler, "cancel", cancel);
				put(ruler, "buttonLoc", new javafx.scene.transform.Affine());
				put(ruler, "active", true);
				ruler.initialize(new javafx.scene.Group(), new javafx.scene.transform.Affine(),
						new javafx.scene.transform.Affine(), session);
				cancel.setVisible(initiallyVisible);
				cancel.fire();
				verify(session, never()).updateControls();
				verify(session).addPhysicsModeListener(any(Runnable.class));
				invoke(ruler, "updatePhysicsVisibility", new Class<?>[0]);
				invoke(ruler, "updatePhysicsVisibility", new Class<?>[0]);
				assertFalse(cancel.isVisible());
				ruler.disableRulerMode();
				ruler.cancelRulerPick();
				ruler.startPick(() -> fail("Physics must not start a pick"));
				ruler.setWP(null);
				assertTrue(ruler.isActive());
				when(session.isPhysicsActive()).thenReturn(false);
				invoke(ruler, "updatePhysicsVisibility", new Class<?>[0]);
				assertEquals(initiallyVisible, cancel.isVisible());
				verifyZeroInteractions(project, plane);
			}
		});
	}

	private static SelectionSession activeSession() {
		SelectionSession session = mock(SelectionSession.class);
		when(session.isPhysicsActive()).thenReturn(true);
		return session;
	}

	private static Class<?> owner(Object target) {
		if (target instanceof ControlSprites)
			return ControlSprites.class;
		if (target instanceof LimbControlManager)
			return LimbControlManager.class;
		if (target instanceof WorkplaneManager)
			return WorkplaneManager.class;
		return RulerManager.class;
	}

	private static void put(Object target, String name, Object value) throws Exception {
		Field field = owner(target).getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void invoke(Object target, String name, Class<?>[] types, Object... values) throws Exception {
		Method method = owner(target).getDeclaredMethod(name, types);
		method.setAccessible(true);
		method.invoke(target, values);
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
		task.get(15, TimeUnit.SECONDS);
	}
}
