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
import com.commonwealthrobotics.controls.ResizingHandle;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.shape.MeshView;

/**
 * The X/Y cones must match the Z arrow in size and distance from the control
 * point, and point along their own axis; a swapped cone would move the wrong
 * axis while still being the right colour.
 */
class BezierAxisArrowTest {
	/** Mirrors the production constants the arrow geometry is built from. */
	private static final double SHAFT_RADIUS_FACTOR = 0.3;
	private static final double CONE_BASE = 5 + ResizingHandle.getSize();
	private static BezierControlHandle handle;

	@BeforeAll
	static void startFx() throws Exception {
		new javafx.embed.swing.JFXPanel();
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(camera.getCamerFrame()).thenReturn(new TransformNR());
		when(engine.screenToSceneMMscale(any())).thenReturn(1.0);
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(project.get()).thenReturn(file);
		when(file.getWorkplane()).thenReturn(new TransformNR());
		AtomicReference<BezierControlHandle> reference = new AtomicReference<>();
		fx(() -> {
			BezierControlHandle created = new BezierControlHandle(project, engine, point -> {
			}, () -> {
			});
			created.update(new Vector3d(0, 0, 0), true);
			reference.set(created);
		});
		handle = reference.get();
	}

	@AfterAll
	static void disposeHandle() throws Exception {
		fx(() -> handle.dispose());
	}

	@Test
	void xConeMatchesTheZArrowSizeAndStandoff() throws Exception {
		fx(() -> {
			Bounds x = handle.meshes().get(1).getBoundsInParent();
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			assertEquals(z.getMinZ(), x.getMinX(), 1e-6, () -> describe("X", x) + describe("Z", z));
			assertEquals(extent(z, 2), extent(x, 0), 1e-6, () -> describe("X", x) + describe("Z", z));
			// Round cone: the perpendicular cross-section is a diameter in both axes.
			assertEquals(extent(z, 0), extent(x, 1), 1e-6, () -> describe("X", x) + describe("Z", z));
			assertEquals(extent(z, 1), extent(x, 2), 1e-6, () -> describe("X", x) + describe("Z", z));
		});
	}

	@Test
	void yConeMatchesTheZArrowSizeAndStandoff() throws Exception {
		fx(() -> {
			Bounds y = handle.meshes().get(2).getBoundsInParent();
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			assertEquals(z.getMinZ(), y.getMinY(), 1e-6, () -> describe("Y", y) + describe("Z", z));
			assertEquals(extent(z, 2), extent(y, 1), 1e-6, () -> describe("Y", y) + describe("Z", z));
			assertEquals(extent(z, 0), extent(y, 0), 1e-6, () -> describe("Y", y) + describe("Z", z));
			assertEquals(extent(z, 1), extent(y, 2), 1e-6, () -> describe("Y", y) + describe("Z", z));
		});
	}

	@Test
	void zArrowStaysCentredAndItsShaftReachesPastTheControlPoint() throws Exception {
		fx(() -> {
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			assertEquals(0, z.getCenterX(), 1e-6, () -> describe("Z", z));
			assertEquals(0, z.getCenterY(), 1e-6, () -> describe("Z", z));
			// The shaft must extend through the centre, which sits at z 0.
			assertTrue(z.getMinZ() < 0, () -> "shaft must reach past the centre: " + describe("Z", z));
			assertTrue(z.getMaxZ() > 0, () -> describe("Z", z));
		});
	}

	@Test
	void shaftRunsFromPastTheCentreIntoTheCone() throws Exception {
		fx(() -> {
			MeshView z = handle.meshes().get(3);
			TriangleMesh mesh = (TriangleMesh) z.getMesh();
			double shaftRadius = ResizingHandle.getSize() * SHAFT_RADIUS_FACTOR;
			double shaftTop = -Double.MAX_VALUE;
			double shaftBottom = Double.MAX_VALUE;
			for (int i = 0; i < mesh.getPoints().size(); i += 3) {
				double radius = Math.hypot(mesh.getPoints().get(i), mesh.getPoints().get(i + 1));
				double point = mesh.getPoints().get(i + 2);
				if (Math.abs(radius - shaftRadius) < shaftRadius * 0.05) {
					shaftTop = Math.max(shaftTop, point);
					shaftBottom = Math.min(shaftBottom, point);
				}
			}
			// A shaft that stops short of the cone leaves it floating; the tail must
			// also pass the centre so it reads as an arrow.
			String measured = "shaft spans " + shaftBottom + ".." + shaftTop;
			assertTrue(shaftBottom < 0, () -> "tail must pass the centre, " + measured);
			assertTrue(shaftTop > ResizingHandle.getSize(), () -> "shaft must reach into the cone, " + measured);
		});
	}

	@Test
	void everySurfaceUsesItsOwnPaintOrder() throws Exception {
		fx(() -> {
			java.util.Set<Double> orders = new java.util.HashSet<>();
			for (MeshView mesh : handle.meshes())
				orders.add(mesh.getViewOrder());
			assertEquals(4, orders.size(), "surfaces must be depth sorted among themselves: " + orders);
		});
	}

	private static String describe(String name, Bounds bounds) {
		return name + " x " + bounds.getMinX() + ".." + bounds.getMaxX() + ", y " + bounds.getMinY() + ".."
				+ bounds.getMaxY() + ", z " + bounds.getMinZ() + ".." + bounds.getMaxZ();
	}

	private static double extent(Bounds bounds, int axis) {
		switch (axis) {
			case 0 :
				return bounds.getMaxX() - bounds.getMinX();
			case 1 :
				return bounds.getMaxY() - bounds.getMinY();
			default :
				return bounds.getMaxZ() - bounds.getMinZ();
		}
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
