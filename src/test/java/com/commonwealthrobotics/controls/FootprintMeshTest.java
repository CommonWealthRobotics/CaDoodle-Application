package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.BowlerStudio;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Point3D;
import javafx.scene.DepthTest;
import javafx.scene.effect.BlendMode;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Transform;
import javafx.scene.transform.Translate;

class FootprintMeshTest {
//	@BeforeAll
//	static void startFx() throws Exception {
//		CountDownLatch started = new CountDownLatch(1);
//		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
//		assertTrue(started.await(15, TimeUnit.SECONDS));
//	}

	private static void onFx(CheckedRunnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	@Test
	void unitPlaneKeepsColorTransparencyAndInteractionProperties() throws Exception {
		onFx(() -> {
			FootprintMesh footprint = new FootprintMesh();
			TriangleMesh mesh = (TriangleMesh) footprint.getMesh();
			assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0},
					mesh.getPoints().toArray(new float[mesh.getPoints().size()]));
			assertArrayEquals(new int[]{0, 0, 1, 0, 2, 0, 0, 0, 2, 0, 3, 0},
					mesh.getFaces().toArray(new int[mesh.getFaces().size()]));
			assertEquals(0, footprint.getBoundsInLocal().getDepth());
			PhongMaterial material = (PhongMaterial) footprint.getMaterial();
			assertEquals(new Color(0, 0, 1, 0.25), material.getDiffuseColor());
			assertEquals(Color.BLACK, material.getSpecularColor());
			assertEquals(1, footprint.getOpacity(), "Apply the alpha once, in the material");
			assertEquals(CullFace.NONE, footprint.getCullFace());
			assertEquals(BlendMode.SRC_OVER, footprint.getBlendMode());
			assertEquals(DepthTest.DISABLE, footprint.getDepthTest());
			assertTrue(footprint.isMouseTransparent());
			assertPoint(new Point3D(0, 0, 0), footprint.localToParent(0, 0, 0));
			assertPoint(new Point3D(100, 100, 0), footprint.localToParent(1, 1, 0));
		});
	}

	@Test
	void resizingStretchesOneMeshFromItsMinimumCorner() throws Exception {
		onFx(() -> {
			FootprintMesh footprint = new FootprintMesh();
			TriangleMesh mesh = (TriangleMesh) footprint.getMesh();
			float[] points = mesh.getPoints().toArray(new float[mesh.getPoints().size()]);
			for (double[] extent : new double[][]{{10, 20, 40, 60}, {-12.5, -30, 4.25, -2}, {40, 60, 10, 20},
					{-5, 2, -5, 30}, {2, 4, 9, 4}, {0, 0, 0, 0}, {-100000, -200000, 300000, 400000}}) {
				footprint.setFootprint(extent[0], extent[1], extent[2], extent[3]);
				assertPoint(new Point3D(Math.min(extent[0], extent[2]), Math.min(extent[1], extent[3]), 0),
						footprint.localToParent(0, 0, 0));
				assertPoint(new Point3D(Math.max(extent[0], extent[2]), Math.max(extent[1], extent[3]), 0),
						footprint.localToParent(1, 1, 0));
				assertSame(mesh, footprint.getMesh());
				assertArrayEquals(points, mesh.getPoints().toArray(new float[mesh.getPoints().size()]));
			}
		});
	}

	@Test
	void workplaneSelectionAndZCancellationMatchRectanglePlacement() throws Exception {
		onFx(() -> {
			Affine zCancellation = new Affine();
			Affine selection = new Affine();
			Affine workplane = new Affine();
			FootprintMesh footprint = new FootprintMesh(zCancellation, selection, workplane);
			Rectangle reference = new Rectangle(-7, 11, 32, 19);
			reference.getTransforms().addAll(zCancellation, selection, workplane);
			footprint.setFootprint(-7, 11, 25, 30);
			for (double angle : new double[]{0, 35, 90, 180}) {
				workplane.setToIdentity();
				workplane.appendTranslation(15, -23, 40);
				workplane.append(new Rotate(angle, Rotate.X_AXIS));
				workplane.append(new Rotate(17, Rotate.Z_AXIS));
				selection.setTx(3);
				selection.setTy(-8);
				selection.setTz(9);
				zCancellation.setTz(-9 + 0.01);
				assertPoint(reference.localToParent(-7, 11, 0), footprint.localToParent(0, 0, 0));
				assertPoint(reference.localToParent(25, 30, 0), footprint.localToParent(1, 1, 0));
				assertPoint(reference.localToParent(25, 11, 0), footprint.localToParent(1, 0, 0));
				assertPoint(reference.localToParent(-7, 30, 0), footprint.localToParent(0, 1, 0));
			}
			zCancellation.setToIdentity();
			assertPoint(reference.localToParent(-7, 11, 0), footprint.localToParent(0, 0, 0));
		});
	}

	@Test
	void workerUpdatesOnlyMutateTransformsOnFx() throws Exception {
		AtomicReference<FootprintMesh> footprint = new AtomicReference<>();
		AtomicBoolean offThread = new AtomicBoolean();
		onFx(() -> {
			footprint.set(new FootprintMesh());
			ChangeListener<Number> checkThread = (obs, oldValue, newValue) -> {
				if (!Platform.isFxApplicationThread())
					offThread.set(true);
			};
			for (Transform transform : footprint.get().getTransforms()) {
				if (transform instanceof Scale) {
					Scale scale = (Scale) transform;
					scale.xProperty().addListener(checkThread);
					scale.yProperty().addListener(checkThread);
				} else if (transform instanceof Translate) {
					Translate corner = (Translate) transform;
					corner.xProperty().addListener(checkThread);
					corner.yProperty().addListener(checkThread);
				}
			}
		});
		footprint.get().setFootprint(-7, 11, 25, 30);
		onFx(() -> assertPoint(new Point3D(25, 30, 0), footprint.get().localToParent(1, 1, 0)));
		assertFalse(offThread.get());
	}

	private static void assertPoint(Point3D expected, Point3D actual) {
		assertEquals(expected.getX(), actual.getX(), 1e-8);
		assertEquals(expected.getY(), actual.getY(), 1e-8);
		assertEquals(expected.getZ(), actual.getZ(), 1e-8);
	}

	private interface CheckedRunnable {
		void run() throws Exception;
	}
}
