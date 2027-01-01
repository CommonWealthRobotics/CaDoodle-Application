package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.PerspectiveCamera;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Transform;
import javafx.scene.transform.Translate;

class TrackingAwareFitViewTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void identityTrackingRetainsLegacyCoordinateConversion() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			TransformNR actual = f.engine.worldFocusToUserFrame(new Point3D(4, 5, 6));
			assertPoint(new Point3D(4, -5, -6), new Point3D(actual.getX(), actual.getY(), actual.getZ()));
		});
	}

	@Test
	void translatedTrackingCentersTheWorldPointOnce() throws Exception {
		onFx(() -> assertFocus(new Translate(100, -200, 300), new Affine()));
	}

	@Test
	void rotatedTrackingAndOuterFocusAreInvertedInHierarchyOrder() throws Exception {
		onFx(() -> assertFocus(new Translate(100, -200, 300).createConcatenation(new Rotate(67, new Point3D(1, 2, 3))),
				new Translate(-40, 25, 80).createConcatenation(new Rotate(-31, Rotate.Y_AXIS))));
	}

	@Test
	void conversionRequiresFxAndRejectsSingularFrames() throws Exception {
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class, CALLS_REAL_METHODS);
		assertThrows(IllegalStateException.class, () -> engine.worldFocusToUserFrame(Point3D.ZERO));
		onFx(() -> {
			Fixture f = new Fixture();
			f.engine.setCameraTrackingTransform(new Scale(0, 1, 1));
			assertThrows(IllegalStateException.class, () -> f.engine.worldFocusToUserFrame(Point3D.ZERO));
		});
	}

	private static void assertFocus(Transform tracking, Transform outerFocus) throws Exception {
		Fixture f = new Fixture();
		f.engine.setCameraTrackingTransform(tracking);
		f.focus.getTransforms().setAll(outerFocus);
		TransformNR original = new TransformNR(80, 90, 100, new RotationNR(23, -37, 51));
		f.camera.setGlobalToFiducialTransform(original);
		f.camera.setZoomDepth(-432);
		Point3D target = new Point3D(123, -87, 56);
		TransformNR local = f.engine.worldFocusToUserFrame(target);
		set(f.camera, VirtualCameraMobileBase.class, "timeSinceLastUpdate", 0L);
		f.camera.SetPosition(local);
		assertEquals(-432, f.camera.getZoomDepth(), 1e-8);
		assertEquals(0,
				new TransformNR(original.getRotation()).getMatrixTransform().minus(
						new TransformNR(f.camera.getFiducialToGlobalTransform().getRotation()).getMatrixTransform())
						.normF(),
				1e-8);
		Group user = (Group) f.camera.getCameraFrame().getChildren().get(0);
		assertPoint(target, user.localToScene(Point3D.ZERO));
		Point3D expectedCamera = target.add(tracking.createConcatenation(outerFocus)
				.createConcatenation(f.camera.getCameraFrame().getLocalToParentTransform())
				.deltaTransform(TransformFactory.nrToAffine(new TransformNR(original.getRotation())).deltaTransform(0,
						0, -432)));
		assertPoint(expectedCamera, f.perspective.localToScene(Point3D.ZERO));
	}

	private static final class Fixture {
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class, CALLS_REAL_METHODS);
		final PerspectiveCamera perspective = new PerspectiveCamera(true);
		final VirtualCameraMobileBase camera = new VirtualCameraMobileBase(perspective, new Group(), new Scale(),
				changed -> {
				}, "fit-view-test");
		final Group focus = new Group(camera.getCameraFrame());
		final Group tracking = new Group(focus);
		final Group world = new Group(tracking);

		Fixture() throws Exception {
			set(engine, BowlerStudio3dEngine.class, "cameraGroup", focus);
			set(engine, BowlerStudio3dEngine.class, "cameraTrackingGroup", tracking);
			doReturn(camera).when(engine).getFlyingCamera();
			assertEquals(0,
					TransformFactory.nrToAffine(VirtualCameraMobileBase.CameraGlobalOffset)
							.transform(new Point3D(1, 2, 3))
							.distance(camera.getCameraFrame().localToParent(new Point3D(1, 2, 3))),
					1e-8);
		}
	}

	private static void assertPoint(Point3D expected, Point3D actual) {
		assertEquals(0, expected.distance(actual), 1e-8);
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
