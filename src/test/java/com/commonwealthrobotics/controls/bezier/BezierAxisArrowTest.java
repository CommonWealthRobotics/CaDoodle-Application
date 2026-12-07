package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.Mockito.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.shape.MeshView;

/** Guards against swapping the coloured cones, which would move the wrong axis. */
class BezierAxisArrowTest {
	private static BezierControlHandle handle;

	@BeforeAll
	static void startFx() throws Exception {
		new javafx.embed.swing.JFXPanel();
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(camera.getCamerFrame()).thenReturn(new TransformNR());
		AtomicReference<BezierControlHandle> reference = new AtomicReference<>();
		fx(() -> reference.set(new BezierControlHandle(mock(ActiveProject.class), engine, point -> {
		}, () -> {
		})));
		handle = reference.get();
	}

	@AfterAll
	static void disposeHandle() throws Exception {
		fx(() -> handle.dispose());
	}

	@Test
	void xConeExtendsBeyondTheDiscAlongXOnly() throws Exception {
		fx(() -> {
			Bounds bounds = handle.meshes().get(1).getBoundsInLocal();
			assertTrue(bounds.getMinX() > DISC_RADIUS, () -> describe(bounds));
			assertEquals(0, bounds.getCenterY(), 1);
			assertEquals(0, bounds.getCenterZ(), 1);
		});
	}

	@Test
	void yConeExtendsBeyondTheDiscAlongYOnly() throws Exception {
		fx(() -> {
			Bounds bounds = handle.meshes().get(2).getBoundsInLocal();
			assertTrue(bounds.getMinY() > DISC_RADIUS, () -> describe(bounds));
			assertEquals(0, bounds.getCenterX(), 1);
			assertEquals(0, bounds.getCenterZ(), 1);
		});
	}

	@Test
	void zConeStaysCentredOnTheControlPoint() throws Exception {
		fx(() -> {
			MeshView cone = handle.meshes().get(3);
			assertEquals(0, cone.getBoundsInLocal().getCenterX(), 1);
			assertEquals(0, cone.getBoundsInLocal().getCenterY(), 1);
		});
	}

	private static final double DISC_RADIUS = 15;

	private static String describe(Bounds bounds) {
		return "bounds " + bounds.getMinX() + ".." + bounds.getMaxX() + ", " + bounds.getMinY() + ".."
				+ bounds.getMaxY() + ", " + bounds.getMinZ() + ".." + bounds.getMaxZ();
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
