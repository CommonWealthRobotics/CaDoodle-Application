package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.controls.SelectionPhysicsDisplay;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.robot.RobotLab;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Translate;

class PhysicsFocusNavigationTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void clickingAMovingFreeBodyRecordsItsDisplayedPointWithoutSelectingIt() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			Affine pose = new Affine();
			new SelectionPhysicsDisplay(f.session).bind(f.part, pose);
			TransformFactory.nrToAffine(new TransformNR(10, 20, 30, RotationNR.getRotationZ(90)), pose);
			Group userGroup = new Group(f.display);
			Group world = new Group(userGroup);
			world.getTransforms().add(new Translate(1000, 2000, 3000));
			f.click(MouseButton.PRIMARY, f.display, new Point3D(.125, 2.75, 3.5));
			assertPoint(f.session.getFocusCenter(), 7.25, 20.125, 33.5);
			assertTrue(f.selection.isEmpty());
			assertFalse(f.part.hasManipulator());
			assertTrue(f.cached.getTransforms().isEmpty());
			verifyZeroInteractions(f.workplane, f.project);
			verify(f.session, never()).updateControlsDisplayOfSelected();
			verify(f.session, never()).getSellectedBounds();
			verify(f.session, never()).submit(any(Runnable.class));
			verify(f.session).setKeyBindingFocus();
		});
	}

	@Test
	void robotManipulatorIsAppliedOnceAndExistingSelectionDoesNotChange() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			CSG originallySelected = new Cube(1).toCSG().setName("selected");
			f.selection.add(originallySelected);
			f.click(MouseButton.PRIMARY, f.display, new Point3D(1, 2, 3));
			assertPoint(f.session.getFocusCenter(), 8, 21, 33);
			assertEquals(Collections.singleton(originallySelected), f.session.getSelected());
			verifyZeroInteractions(f.workplane, f.project);
		});
	}

	@Test
	void unsupportedClicksPreserveTheLastValidPoint() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			f.click(MouseButton.PRIMARY, f.display, new Point3D(4, 5, 6));
			f.click(MouseButton.SECONDARY, f.display, new Point3D(90, 90, 90));
			f.click(MouseButton.PRIMARY, new MeshView(), new Point3D(90, 90, 90));
			f.click(MouseButton.PRIMARY, f.display, null);
			f.click(MouseButton.PRIMARY, f.display, new Point3D(Double.NaN, 0, 0));
			f.click(MouseButton.PRIMARY, f.display, new Point3D(0, Double.POSITIVE_INFINITY, 0));
			f.display.getTransforms().add(new Translate(Double.POSITIVE_INFINITY, 0, 0));
			f.click(MouseButton.PRIMARY, f.display, new Point3D(1, 2, 3));
			f.display.getTransforms().clear();
			f.meshes.put(f.part, f.session.new MeshHolder(f.part.newMesh(), null, f.part.getBounds()));
			f.click(MouseButton.PRIMARY, f.display, new Point3D(90, 90, 90));
			assertPoint(f.session.getFocusCenter(), 4, 5, 6);
			assertTrue(f.selection.isEmpty());
		});
	}

	@Test
	void unmodifiedFFocusesTheRecordedPointDuringLockoutWithoutChangingZoom() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			doReturn(new TransformNR(4, 5, 6)).when(f.session).getFocusCenter();
			for (String key : new String[]{"f", "F"}) {
				KeyEvent event = typed(key, false, false, false);
				f.controller.handleEditorKeyTyped(event);
				assertTrue(event.isConsumed());
			}
			verify(f.engine, times(2)).worldFocusToUserFrame(new Point3D(4, 5, 6));
			ArgumentCaptor<TransformNR> focus = ArgumentCaptor.forClass(TransformNR.class);
			verify(f.engine, times(2)).focusOrientation(eq((TransformNR) null), focus.capture(), eq(-432d));
			for (TransformNR point : focus.getAllValues())
				assertPoint(point, 14, 25, 36);
			verify(f.session, never()).clearSelection();
			verify(f.session, never()).updateControls();
		});
	}

	@Test
	void fitViewDispatchesCameraFrameAccessFromSessionWorkerToFx() throws Exception {
		Fixture[] fixture = new Fixture[1];
		ArgumentCaptor<Runnable> submitted = ArgumentCaptor.forClass(Runnable.class);
		onFx(() -> {
			Fixture f = new Fixture(false);
			fixture[0] = f;
			doReturn(new TransformNR(4, 5, 6)).when(f.session).getFocusCenter();
			doNothing().when(f.session).submit(any(Runnable.class));
			f.controller.onFitView(null);
			verify(f.session).submit(submitted.capture());
			verify(f.engine, never()).worldFocusToUserFrame(any(Point3D.class));
		});
		submitted.getValue().run();
		onFx(() -> {
			verify(fixture[0].engine).worldFocusToUserFrame(new Point3D(4, 5, 6));
			verify(fixture[0].engine).focusOrientation(eq((TransformNR) null), any(TransformNR.class), eq(-432d));
		});
	}

	@Test
	void textEntryAndModifiedShortcutsDoNotTriggerCameraFocus() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			for (KeyEvent event : new KeyEvent[]{typed("f", true, false, false), typed("f", false, true, false),
					typed("f", false, false, true), typed("a", false, false, false)}) {
				f.controller.handleEditorKeyTyped(event);
				assertFalse(event.isConsumed());
			}
			doReturn(true).when(f.session).isFocused();
			f.controller.handleEditorKeyTyped(typed("f", false, false, false));
			doReturn(false).when(f.session).isFocused();
			when(f.robotLab.isFocused()).thenReturn(true);
			f.controller.handleEditorKeyTyped(typed("f", false, false, false));
			verify(f.session, never()).submit(any(Runnable.class));
			verify(f.session, never()).getFocusCenter();
		});
	}

	private static KeyEvent typed(String key, boolean control, boolean alt, boolean meta) {
		return new KeyEvent(KeyEvent.KEY_TYPED, key, "", KeyCode.UNDEFINED, "F".equals(key), control, alt, meta);
	}

	private static void assertPoint(TransformNR actual, double x, double y, double z) {
		assertEquals(x, actual.getX(), 1e-8);
		assertEquals(y, actual.getY(), 1e-8);
		assertEquals(z, actual.getZ(), 1e-8);
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final MainController controller = mock(MainController.class, CALLS_REAL_METHODS);
		final RobotLab robotLab = mock(RobotLab.class);
		final ActiveProject project = mock(ActiveProject.class);
		final WorkplaneManager workplane = mock(WorkplaneManager.class);
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final LinkedHashSet<CSG> selection = new LinkedHashSet<>();
		final HashMap<CSG, SelectionSession.MeshHolder> meshes = new HashMap<>();
		final CSG part = new Cube(10).toCSG();
		final MeshView cached;
		final MeshView display;

		Fixture(boolean robot) throws Exception {
			if (robot)
				part.setManipulator(
						TransformFactory.nrToAffine(new TransformNR(10, 20, 30, RotationNR.getRotationZ(90))));
			cached = part.getMesh();
			display = part.newMesh();
			meshes.put(part, session.new MeshHolder(display, null, part.getBounds()));
			set(session, SelectionSession.class, "selected", selection);
			set(session, SelectionSession.class, "meshes", meshes);
			set(session, SelectionSession.class, "physicsActive", true);
			set(session, SelectionSession.class, "ap", project);
			set(session, SelectionSession.class, "engine", engine);
			session.workplane = workplane;
			doReturn(false).when(session).isFocused();
			doReturn(true).when(session).setKeyBindingFocus();
			doAnswer(call -> {
				((Runnable) call.getArguments()[0]).run();
				return null;
			}).when(session).submit(any(Runnable.class));
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(camera.getZoomDepth()).thenReturn(-432d);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.worldFocusToUserFrame(any(Point3D.class))).thenAnswer(call -> {
				assertTrue(Platform.isFxApplicationThread());
				return new TransformNR(14, 25, 36);
			});
			set(controller, MainController.class, "session", session);
			set(controller, MainController.class, "robotLab", robotLab);
			set(controller, MainController.class, "engine", engine);
			Method attach = SelectionSession.class.getDeclaredMethod("setUpControls", MeshView.class, CSG.class);
			attach.setAccessible(true);
			attach.invoke(session, display, part);
		}

		void click(MouseButton button, MeshView picked, Point3D point) {
			PickResult pick = new PickResult(picked, point, 1);
			MouseEvent event = new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, button, 1, false, false, false,
					false, button == MouseButton.PRIMARY, false, button == MouseButton.SECONDARY, false, false, false,
					pick);
			Event.fireEvent(display, event);
		}
	}

	private static void set(Object target, Class<?> type, String name, Object value) throws Exception {
		Field field = type.getDeclaredField(name);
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
		task.get(20, TimeUnit.SECONDS);
	}
}
