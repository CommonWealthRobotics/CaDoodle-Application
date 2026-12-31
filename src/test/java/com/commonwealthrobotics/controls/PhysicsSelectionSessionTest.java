package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.bezier.BezierHandleControllers;
import com.commonwealthrobotics.controls.bezier.BezierHandleController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.commonwealthrobotics.robot.LimbControlManager;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.MeshView;

class PhysicsSelectionSessionTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void activeUpdatesReturnBeforeCameraBoundsWorkplaneOrControlsAccess() throws Exception {
		Fixture f = new Fixture();
		set(f.session, "physicsActive", true);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		f.session.updateControls();
		f.session.onCameraChange(camera);
		f.session.onCameraChange(800, 600, -400, 0, 0, 0, 0, 0, 60);
		f.session.updateControlsDisplayOfSelected();
		f.session.updateHandleOrientations(null);
		f.session.onWorkplaneChange(null);
		f.session.finishLimbMove();
		Method queued = SelectionSession.class.getDeclaredMethod("UpdateUIControls", java.util.List.class);
		queued.setAccessible(true);
		queued.invoke(f.session, Collections.emptyList());
		verifyZeroInteractions(camera, f.engine, f.project, f.controls, f.limbs, f.handle);
		verify(f.session, never()).getControls();
		verify(f.session, never()).getCurrentState();
		verify(f.session, never()).getSellectedBounds();
	}

	@Test
	void selectionEntrypointsAndMeshClicksPreservePriorSelection() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			set(f.session, "physicsActive", true);
			f.session.clearSelection();
			f.session.selectAll();
			f.session.selectAll(Collections.singletonList("other"));
			f.session.selectAllFromCurrentState(Collections.singletonList("other"));
			f.session.setSelected(new LinkedHashSet<CSG>());
			MeshView mesh = new MeshView();
			Method attach = SelectionSession.class.getDeclaredMethod("setUpControls", MeshView.class, CSG.class);
			attach.setAccessible(true);
			attach.invoke(f.session, mesh, mock(CSG.class));
			Event.fireEvent(mesh, new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false,
					false, false, false, true, false, false, false, false, false, null));
			assertEquals(Collections.singleton(f.part), f.session.getSelected());
			assertTrue(f.session.getSelectable().isEmpty());
			verifyZeroInteractions(f.project, f.engine, f.controls);
			verify(f.session, never()).submit(any(Runnable.class));
		});
	}

	@Test
	void existingSelectionRemainsReadableWhenNoNewObjectsAreSelectable() throws Exception {
		Fixture f = new Fixture();
		when(f.part.getName()).thenReturn("selected-robot");
		set(f.session, "physicsActive", true);
		assertTrue(f.session.getSelectable().isEmpty());
		assertEquals(Collections.singletonList(f.part),
				f.session.getSelectedCSG(Collections.singletonList("selected-robot")));
		assertEquals(Collections.singleton(f.part), f.session.getSelected());
	}

	@Test
	void activeModeHidesAndJoystickReleaseCannotRevealControls() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.setPhysicsActive(true);
			assertTrue(f.session.isPhysicsActive());
			assertTrue(f.session.isEditingControlsSuppressed());
			verify(f.controls).hideEditingControls();
			verify(f.limbs).hideEditingControls();
			verify(f.handle).hideEditingControls();
			verify(f.handle, never()).setSelected(anyBoolean());
			verify(f.handle, never()).updateControls();
			f.session.setEditingControlsSuppressed(true);
			f.session.setEditingControlsSuppressed(false);
			assertTrue(f.session.isEditingControlsSuppressed());
			verify(f.controls, never()).refreshDisplayMode();
			assertEquals(Collections.singleton(f.part), f.session.getSelected());
			f.session.setPhysicsActive(false);
			assertFalse(f.session.isPhysicsActive());
			assertFalse(f.session.isEditingControlsSuppressed());
			assertEquals(Collections.singleton(f.part), f.session.getSelected());
		});
	}

	@Test
	void activationPublishesBeforeFxCanProcessVisibility() throws Exception {
		Fixture f = new Fixture();
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Platform.runLater(() -> {
			entered.countDown();
			try {
				release.await();
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});
		assertTrue(entered.await(10, TimeUnit.SECONDS));
		try {
			f.session.setPhysicsActive(true);
			assertTrue(f.session.isPhysicsActive());
			f.session.updateControls();
			verifyZeroInteractions(f.engine, f.controls);
		} finally {
			release.countDown();
		}
		onFx(() -> verify(f.controls).hideEditingControls());
	}

	@Test
	void physicsHidesHalosAndFreezesTheSameSelectionWithoutDeselecting() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			LinkedHashSet<CSG> original = f.session.getSelected();
			MeshView halo = new MeshView();
			halo.setVisible(true);
			SelectionSession.MeshHolder holder = f.session.new MeshHolder(new MeshView(), halo,
					new Cube(1).toCSG().getBounds());
			f.session.getMeshes().put(f.part, holder);
			f.session.setPhysicsActive(true);
			assertFalse(halo.isVisible());
			f.session.showHalos();
			f.session.setHalosEnabled(true);
			f.session.clearSelection();
			f.session.selectAll();
			f.session.setSelected(new LinkedHashSet<CSG>());
			assertFalse(halo.isVisible());
			assertSame(original, f.session.getSelected());
			assertEquals(Collections.singleton(f.part), original);
			verify(f.handle, never()).setSelected(anyBoolean());
			f.session.setPhysicsActive(false);
			assertSame(original, f.session.getSelected());
			assertEquals(Collections.singleton(f.part), original);
		});
	}

	@Test
	void sessionActivityRestoresExcludedObjectsAfterEditingControlsRefresh() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			for (boolean initiallyVisible : new boolean[]{true, false}) {
				CSG excluded = new Cube(1).toCSG();
				excluded.getStorage().set("no-physics", false);
				SelectionSession.MeshHolder holder = f.session.new MeshHolder(new MeshView(), new MeshView(),
						excluded.getBounds());
				holder.getDisplay().setVisible(initiallyVisible);
				holder.getHalo().setVisible(initiallyVisible);
				holder.edges.setVisible(initiallyVisible);
				f.session.getMeshes().put(excluded, holder);
				f.session.setPhysicsActive(true);
				assertFalse(holder.getDisplay().isVisible());
				assertFalse(holder.getHalo().isVisible());
				assertFalse(holder.edges.isVisible());
				f.session.setPhysicsActive(false);
				assertEquals(initiallyVisible, holder.getDisplay().isVisible());
				assertEquals(initiallyVisible, holder.getHalo().isVisible());
				assertEquals(initiallyVisible, holder.edges.isVisible());
				assertFalse(excluded.isHide());
			}
		});
	}

	private static class Fixture {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final ActiveProject project = mock(ActiveProject.class);
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final ControlSprites controls = mock(ControlSprites.class);
		final LimbControlManager limbs = mock(LimbControlManager.class);
		final BezierHandleControllers bezier = new BezierHandleControllers();
		final BezierHandleController handle = mock(BezierHandleController.class);
		final CSG part = mock(CSG.class);

		Fixture() throws Exception {
			when(part.getStorage()).thenReturn(new Cube(1).toCSG().getStorage());
			bezier.register(mock(BezierLoftOperation.class), () -> handle);
			set(session, "ap", project);
			set(session, "engine", engine);
			set(session, "controls", controls);
			set(session, "limbs", limbs);
			set(session, "bezierHandleControllers", bezier);
			set(session, "editingControlsVisibility", new EditingControlsVisibility());
			set(session, "physicsObjectVisibility", new PhysicsObjectVisibility());
			set(session, "physicsModeListeners", new ArrayList<Runnable>());
			set(session, "meshes", new HashMap<CSG, SelectionSession.MeshHolder>());
			set(session, "selected", new LinkedHashSet<>(Collections.singleton(part)));
		}
	}

	private static void set(Object target, String name, Object value) throws Exception {
		Field field = SelectionSession.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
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
