package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Matchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.scene.PerspectiveCamera;
import javafx.scene.transform.Affine;
import javafx.scene.transform.MatrixType;

class ControlCameraRefreshTest extends JavaFxTest {
	@Test
	void workerRefreshAppliesCurrentWorkplaneBeforeOrientingHandlesOnFx() throws Exception {
		ControlSprites controls = mock(ControlSprites.class, CALLS_REAL_METHODS);
		ResizeSessionManager resize = mock(ResizeSessionManager.class, CALLS_REAL_METHODS);
		ResizingHandle handle = mock(ResizingHandle.class, CALLS_REAL_METHODS);
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile file = mock(CaDoodleFile.class);
		Affine workplaneOffset = new Affine();
		Affine handleOrientation = new Affine();
		TransformNR workplane = new TransformNR(17, -23, 11, new RotationNR(25, -35, 70));
		TransformNR cameraFrame = new TransformNR(100, 200, 300, new RotationNR(-15, 40, 60));
		when(project.get()).thenReturn(file);
		when(file.getWorkplane()).thenReturn(workplane);
		put(controls, ControlSprites.class, "ap", project);
		put(controls, ControlSprites.class, "workplaneOffset", workplaneOffset);
		put(controls, ControlSprites.class, "scaleSession", resize);
		put(resize, ResizeSessionManager.class, "controls", Collections.singletonList(handle));
		put(handle, ResizingHandle.class, "workplaneOffset", workplaneOffset);
		put(handle, ResizingHandle.class, "cameraOrient", handleOrientation);

		AtomicInteger orientationCalls = new AtomicInteger();
		CompletableFuture<Boolean> orientationOnFx = new CompletableFuture<>();
		CompletableFuture<double[]> workplaneAtOrientation = new CompletableFuture<>();
		doAnswer(invocation -> {
			orientationCalls.incrementAndGet();
			orientationOnFx.complete(Platform.isFxApplicationThread());
			workplaneAtOrientation.complete(workplaneOffset.toArray(MatrixType.MT_3D_3x4));
			return invocation.callRealMethod();
		}).when(resize).updateOrientation(cameraFrame);

		CountDownLatch fxHeld = new CountDownLatch(1);
		CountDownLatch releaseFx = new CountDownLatch(1);
		FutureTask<Void> blocker = new FutureTask<>(() -> {
			fxHeld.countDown();
			assertTrue(releaseFx.await(15, TimeUnit.SECONDS), "FX hold was not released");
			return null;
		});
		Platform.runLater(blocker);
		int callsWhileFxHeld;
		try {
			assertTrue(fxHeld.await(15, TimeUnit.SECONDS), "FX queue did not reach the hold");
			assertFalse(Platform.isFxApplicationThread());
			controls.updateHandleOrientations(cameraFrame);
			callsWhileFxHeld = orientationCalls.get();
		} finally {
			releaseFx.countDown();
		}
		blocker.get(15, TimeUnit.SECONDS);
		onFx(() -> {
			Affine expectedWorkplane = new Affine();
			Affine expectedCamera = new Affine();
			TransformFactory.nrToAffine(workplane, expectedWorkplane);
			TransformFactory.nrToAffine(new TransformNR(cameraFrame.getRotation()), expectedCamera);
			Affine worldOrientation = new Affine(workplaneOffset);
			worldOrientation.append(handleOrientation);
			worldOrientation.setTx(0);
			worldOrientation.setTy(0);
			worldOrientation.setTz(0);
			assertAll(
					() -> assertEquals(0, callsWhileFxHeld, "Resize orientation must wait for the FX workplane update"),
					() -> assertTrue(orientationOnFx.get(15, TimeUnit.SECONDS), "Resize orientation must run on FX"),
					() -> assertArrayEquals(expectedWorkplane.toArray(MatrixType.MT_3D_3x4),
							workplaneAtOrientation.get(15, TimeUnit.SECONDS), 1e-8),
					() -> assertArrayEquals(expectedCamera.toArray(MatrixType.MT_3D_3x4),
							worldOrientation.toArray(MatrixType.MT_3D_3x4), 1e-8,
							"Workplane times handle orientation must face the camera"));
		});
	}

	@Test
	void cameraChangeRefreshesOrientationBeforeControlLayout() throws Exception {
		CameraFixture fixture = new CameraFixture();
		fixture.session.onCameraChange(800, 600, -900, 20, 30, 1, 2, 3, 45);
		fixture.assertRefresh();
	}

	@Test
	void explicitControlRefreshAlsoRefreshesOrientationBeforeLayout() throws Exception {
		CameraFixture fixture = new CameraFixture();
		fixture.session.updateControls();
		fixture.assertRefresh();
	}

	private static final class CameraFixture {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final ControlSprites controls = mock(ControlSprites.class);
		final TransformNR cameraFrame = new TransformNR(1, 2, 3, new RotationNR(20, 30, 40));
		final List<String> selection = Collections.singletonList("selected-shape");
		final Bounds bounds = new Bounds(new Vector3d(0, 0, 0), new Vector3d(20, 30, 40));
		final HashMap<String, Bounds> boundsCache = new HashMap<>();
		final CompletableFuture<Boolean> layoutOnFx = new CompletableFuture<>();

		CameraFixture() throws Exception {
			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			when(file.getWorkplane()).thenReturn(new TransformNR());
			when(file.getBoundsCache()).thenReturn(boundsCache);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getWidth()).thenReturn(800.0);
			when(engine.getHeight()).thenReturn(600.0);
			when(camera.getCamerFrame()).thenReturn(cameraFrame);
			when(camera.getZoomScale()).thenReturn(1.0);
			when(camera.getZoomDepth()).thenReturn(-900.0);
			when(camera.getPanAngle()).thenReturn(20.0);
			when(camera.getTiltAngle()).thenReturn(30.0);
			when(camera.getGlobalX()).thenReturn(1.0);
			when(camera.getGlobalY()).thenReturn(2.0);
			when(camera.getGlobalZ()).thenReturn(3.0);
			onFx(() -> {
				PerspectiveCamera perspective = new PerspectiveCamera();
				perspective.setFieldOfView(45);
				when(camera.getCamera()).thenReturn(perspective);
			});
			put(session, SelectionSession.class, "ap", project);
			put(session, SelectionSession.class, "engine", engine);
			put(session, SelectionSession.class, "controls", controls);
			put(session, SelectionSession.class, "limbBounds", new LimbBoundsLifecycle());
			put(session, SelectionSession.class, "editingControlsVisibility", new EditingControlsVisibility());
			put(session, SelectionSession.class, "robotBodyPreview", new RobotBodyMovePreview());
			doReturn(selection).when(session).selectedSnapshot();
			doReturn(new LinkedHashSet<>(Collections.singletonList(mock(CSG.class)))).when(session).getSelected();
			doReturn(bounds).when(session).getSellectedBounds();
			doAnswer(invocation -> {
				((Runnable) invocation.getArguments()[0]).run();
				return null;
			}).when(session).submit(any(Runnable.class));
			doAnswer(invocation -> {
				layoutOnFx.complete(Platform.isFxApplicationThread());
				return null;
			}).when(controls).updateControls(800, 600, -900, 20, 30, 1, 2, 3, selection, bounds, boundsCache, 45);
		}

		void assertRefresh() throws Exception {
			assertTrue(layoutOnFx.get(15, TimeUnit.SECONDS), "Control layout must run on FX");
			onFx(() -> {
				InOrder order = inOrder(controls);
				order.verify(controls).updateHandleOrientations(cameraFrame);
				order.verify(controls).updateControls(800, 600, -900, 20, 30, 1, 2, 3, selection, bounds, boundsCache,
						45);
			});
		}
	}

	private static void put(Object target, Class<?> owner, String name, Object value) throws Exception {
		Field field = owner.getDeclaredField(name);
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
		task.get(15, TimeUnit.SECONDS);
	}
}
