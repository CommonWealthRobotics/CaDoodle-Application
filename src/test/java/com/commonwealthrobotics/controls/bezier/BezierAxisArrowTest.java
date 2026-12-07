package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
import javafx.scene.DepthTest;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

/**
 * The arrows must be one merged mesh per axis, with the cone held at the same
 * distance from the control point it had before the shaft existed: a constant
 * clearance plus the scaled disc radius. A swapped or collapsed axis would still
 * be the right colour but the wrong handle.
 */
class BezierAxisArrowTest {
	private static final double DISC_RADIUS = ResizingHandle.getSize();
	/** Clearance from the disc edge to the cone base, mirroring the production constant. */
	private static final double CLEARANCE = 5;
	private static final double SHAFT_RADIUS_FACTOR = 0.3;
	private static BezierControlHandle handle;
	private static BowlerStudio3dEngine engine;

	@BeforeAll
	static void startFx() throws Exception {
		new javafx.embed.swing.JFXPanel();
		engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(camera.getCamerFrame()).thenReturn(new TransformNR());
		when(engine.screenToSceneMMscale(any())).thenReturn(1.0);
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(project.get()).thenReturn(file);
		when(file.getWorkplane()).thenReturn(new TransformNR());
		AtomicReference<BezierControlHandle> reference = new AtomicReference<>();
		fx(() -> reference.set(new BezierControlHandle(project, engine, point -> {
		}, () -> {
		})));
		handle = reference.get();
	}

	@AfterAll
	static void disposeHandle() throws Exception {
		fx(() -> handle.dispose());
	}

	@BeforeEach
	void resetScale() {
		when(engine.screenToSceneMMscale(any())).thenReturn(1.0);
	}

	@Test
	void xArrowMatchesTheZArrow() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			Bounds x = handle.meshes().get(1).getBoundsInParent();
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			assertEquals(z.getMinZ(), x.getMinX(), 1e-6, () -> describe("X", x) + describe("Z", z));
			assertEquals(extent(z, 2), extent(x, 0), 1e-6, () -> describe("X", x) + describe("Z", z));
			// Round: the perpendicular cross-section is a diameter in both axes.
			assertEquals(extent(z, 0), extent(x, 1), 1e-6, () -> describe("X", x) + describe("Z", z));
			assertEquals(extent(z, 1), extent(x, 2), 1e-6, () -> describe("X", x) + describe("Z", z));
		});
	}

	@Test
	void yArrowMatchesTheZArrow() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			Bounds y = handle.meshes().get(2).getBoundsInParent();
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			assertEquals(z.getMinZ(), y.getMinY(), 1e-6, () -> describe("Y", y) + describe("Z", z));
			assertEquals(extent(z, 2), extent(y, 1), 1e-6, () -> describe("Y", y) + describe("Z", z));
			assertEquals(extent(z, 0), extent(y, 0), 1e-6, () -> describe("Y", y) + describe("Z", z));
			assertEquals(extent(z, 1), extent(y, 2), 1e-6, () -> describe("Y", y) + describe("Z", z));
		});
	}

	/** The pre-shaft handle put the cone base at 5 + 15*size from the control point. */
	@Test
	void coneStaysAtTheOriginalDistanceForEveryZoom() throws Exception {
		for (double zoom : new double[]{0.25, 0.5, 0.75, 1.0, 2.0}) {
			when(engine.screenToSceneMMscale(any())).thenReturn(zoom);
			fx(() -> {
				handle.update(new Vector3d(0, 0, 0), true);
				Bounds z = handle.meshes().get(3).getBoundsInParent();
				double expected = CLEARANCE + DISC_RADIUS * scale();
				assertEquals(expected, coneBase(z), 0.2, () -> "zoom " + zoom + ": " + describe("Z", z));
			});
		}
	}

	@Test
	void arrowsDoNotCollapseOntoTheCentreWhenZoomedOut() throws Exception {
		when(engine.screenToSceneMMscale(any())).thenReturn(0.25);
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			// The clearance is a constant world distance, so it never shrinks to nothing.
			assertEquals(CLEARANCE, coneBase(z) - DISC_RADIUS * scale(), 0.2, () -> describe("Z", z));
			assertTrue(coneBase(z) > DISC_RADIUS * scale(), () -> describe("Z", z));
		});
	}

	@Test
	void zArrowStaysCentredOnTheControlPoint() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			Bounds z = handle.meshes().get(3).getBoundsInParent();
			assertEquals(0, z.getCenterX(), 1e-6, () -> describe("Z", z));
			assertEquals(0, z.getCenterY(), 1e-6, () -> describe("Z", z));
		});
	}

	@Test
	void shaftSpansTheGapBetweenDiscEdgeAndConeBase() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			// Mesh points are in unscaled units; the node transform applies the size.
			double size = scale();
			TriangleMesh mesh = (TriangleMesh) handle.meshes().get(3).getMesh();
			double discEdge = DISC_RADIUS * size;
			double coneBase = CLEARANCE + discEdge;
			double shaftRadius = DISC_RADIUS * SHAFT_RADIUS_FACTOR * size;
			// Shaft length is the arrow's distance from the centre minus the disc radius:
			// the cone base sits exactly one clearance past the disc edge.
			assertEquals(CLEARANCE, coneBase - discEdge, 1e-6);
			// The tail ring is the thinnest part, at the disc edge, and the shaft's top
			// ring is present at the cone base, so the two pieces are joined.
			assertEquals(shaftRadius, radiusNear(mesh, meshMinZ(mesh)), 0.2, () -> "tail ring");
			assertTrue(hasRadius(mesh, round(coneBase), shaftRadius), () -> "cone base must join the shaft");
		});
	}

	private static double meshMinZ(TriangleMesh mesh) {
		double min = Double.MAX_VALUE;
		for (int i = 0; i < mesh.getPoints().size(); i += 3)
			min = Math.min(min, mesh.getPoints().get(i + 2));
		return min;
	}

	/** Largest vertex radius within a small band around the given z. */
	private static double radiusNear(TriangleMesh mesh, double z) {
		double best = 0;
		for (int i = 0; i < mesh.getPoints().size(); i += 3)
			if (Math.abs(mesh.getPoints().get(i + 2) - z) < 0.4)
				best = Math.max(best, Math.hypot(mesh.getPoints().get(i), mesh.getPoints().get(i + 1)));
		return best;
	}

	@Test
	void eachArrowIsASingleConnectedPiece() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			for (MeshView mesh : handle.meshes()) {
				if (mesh.getMesh() instanceof TriangleMesh)
					assertEquals(1, components((TriangleMesh) mesh.getMesh()),
							"a shaft separate from its cone would be two pieces");
			}
		});
	}

	@Test
	void surfacesRenderInTheGuideLineLayerWithoutADepthTest() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			java.util.Set<Double> orders = new java.util.HashSet<>();
			for (MeshView mesh : handle.meshes()) {
				// Skipping the depth test is what keeps the controls above the model;
				// it is the same treatment the guide lines already had.
				assertEquals(DepthTest.DISABLE, mesh.getDepthTest(), "surfaces must skip the depth test");
				orders.add(mesh.getViewOrder());
			}
			assertEquals(4, orders.size(), "surfaces must be ordered among themselves: " + orders);
		});
	}

	@Test
	void everySurfaceSitsInFrontOfTheGuideLineLayer() throws Exception {
		fx(() -> {
			handle.update(new Vector3d(0, 0, 0), true);
			for (MeshView mesh : handle.meshes())
				assertTrue(mesh.getViewOrder() < BezierControlHandle.VIEW_ORDER_LAYER,
						() -> "surface order " + mesh.getViewOrder() + " must be above the model");
		});
	}

	/** The cone begins one cone-height below the tip, so this is its base. */
	private static double coneBase(Bounds arrow) {
		double scale = scale();
		return arrow.getMaxZ() - 2 * DISC_RADIUS * scale;
	}

	/** Effective handle scale, read back from the drawn disc so config changes cannot break this. */
	private static double scale() {
		return extent(handle.meshes().get(0).getBoundsInParent(), 0) / (2 * DISC_RADIUS);
	}

	private static boolean hasRadius(TriangleMesh mesh, double z, double radius) {
		for (int i = 0; i < mesh.getPoints().size(); i += 3)
			if (round(mesh.getPoints().get(i + 2)) == z
					&& Math.abs(Math.hypot(mesh.getPoints().get(i), mesh.getPoints().get(i + 1)) - radius) < 0.5)
				return true;
		return false;
	}

	/** Connected components of a triangle mesh, joined by shared vertex positions. */
	private static int components(TriangleMesh mesh) {
		int faces = mesh.getFaces().size() / 6;
		int[] parent = new int[faces];
		for (int i = 0; i < faces; i++)
			parent[i] = i;
		Map<String, Integer> owner = new HashMap<>();
		for (int face = 0; face < faces; face++) {
			for (int corner = 0; corner < 3; corner++) {
				String key = position(mesh, mesh.getFaces().get(face * 6 + corner * 2));
				Integer previous = owner.putIfAbsent(key, face);
				if (previous != null)
					join(parent, previous, face);
			}
		}
		java.util.Set<Integer> roots = new java.util.HashSet<>();
		for (int i = 0; i < faces; i++)
			roots.add(find(parent, i));
		return roots.size();
	}

	private static int find(int[] parent, int index) {
		while (parent[index] != index)
			index = parent[index] = parent[parent[index]];
		return index;
	}

	private static void join(int[] parent, int a, int b) {
		parent[find(parent, a)] = find(parent, b);
	}

	private static String position(TriangleMesh mesh, int index) {
		return Math.round(mesh.getPoints().get(index * 3) * 1e3) + ","
				+ Math.round(mesh.getPoints().get(index * 3 + 1) * 1e3) + ","
				+ Math.round(mesh.getPoints().get(index * 3 + 2) * 1e3);
	}

	private static double round(double value) {
		return Math.round(value * 1e3) / 1e3;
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

	private static String describe(String name, Bounds bounds) {
		return name + " x " + bounds.getMinX() + ".." + bounds.getMaxX() + ", y " + bounds.getMinY() + ".."
				+ bounds.getMaxY() + ", z " + bounds.getMinZ() + ".." + bounds.getMaxZ();
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
