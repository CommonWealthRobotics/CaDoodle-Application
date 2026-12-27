package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Affine;

class RobotBodyResizePreviewTest extends JavaFxTest {
	private static final double EPS = 0.0001;

	@Test
	void translatedRobotHeightPreviewKeepsBottomAndBaseRegistration() throws Exception {
		onFx(() -> verifyRobot(new TransformNR(40, -15, 70), new TransformNR(3, 4, 5), new TransformNR()));
	}

	@Test
	void rotatedRobotAndWorkplanePreviewKeepRequestedDimensions() throws Exception {
		onFx(() -> verifyRobot(new TransformNR(40, -15, 70, new RotationNR(10, 35, -15)),
				new TransformNR(3, 4, 5, new RotationNR(-10, 20, 15)),
				new TransformNR(-20, 13, 8, new RotationNR(15, -30, 20))));
	}

	@Test
	void ordinaryPartPreviewKeepsTheSameBottomAnchor() throws Exception {
		onFx(() -> {
			CSG source = sourceInWorkplane();
			verifyPreview(source, new TransformNR(), new TransformNR());
		});
	}

	private static void verifyRobot(TransformNR fiducial, TransformNR registration, TransformNR workplane)
			throws Exception {
		MobileBase base = new MobileBase();
		base.setRobotToFiducialTransform(registration.copy());
		RobotBodyTransforms.setPose(base, fiducial);
		TransformNR worldFromBody = RobotBodyTransforms.worldFromRoot(base);
		CSG source = sourceInWorkplane().transformed(TransformFactory.nrToCSG(worldFromBody.inverse().times(workplane)))
				.setName("robot-body");
		Affine root = RobotBodyTransforms.root(base);
		source.setManipulator(root);
		source.setMobileBaseName("robot");
		verifyPreview(source, worldFromBody, workplane);
		assertSame(root, source.getManipulator());
		assertSame(root, base.getRootListener());
		assertPose(fiducial, base.getFiducialToGlobalTransform());
		assertPose(registration, base.getRobotToFiducialTransform());
		assertPose(worldFromBody, TransformFactory.affineToNr(root));
	}

	private static CSG sourceInWorkplane() {
		return new Cube(10, 14, 12).toCSG().movex(2).movey(11).movez(13).setName("part");
	}

	private static void verifyPreview(CSG source, TransformNR worldFromLocal, TransformNR workplane) throws Exception {
		ResizeSessionManager manager = mock(ResizeSessionManager.class, CALLS_REAL_METHODS);
		SelectionSession session = mock(SelectionSession.class);
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		Bounds initial = sourceInWorkplane().getBounds();
		MeshView original = source.newMesh();
		MeshHolder holder = session.new MeshHolder(original, null, initial);
		Map<CSG, MeshHolder> meshes = new HashMap<>();
		meshes.put(source, holder);
		put(manager, "session", session);
		put(manager, "engine", engine);
		put(manager, "meshes", meshes);
		put(manager, "originalBounds", initial);
		put(manager, "bounds", initial);
		put(manager, "controls", Collections.emptyList());
		put(manager, "controlSprites", mock(ControlSprites.class));
		when(session.getCurrentStateSelected()).thenReturn(Collections.singletonList(source));
		Affine workplaneOffset = TransformFactory.nrToAffine(workplane);
		for (double height : new double[]{24, 18}) {
			Bounds expected = new Bounds(initial.getMin().clone(),
					new Vector3d(initial.getMaxX(), initial.getMaxY(), initial.getMinZ() + height));
			doReturn(expected).when(manager).getBoundsDynamic();
			Transform scale = new Transform().translateZ(initial.getMinZ()).scale(1, 1, height / initial.getTotalZ())
					.translateZ(-initial.getMinZ());
			manager.rescaleMeshes(workplaneOffset, scale);
			assertBounds(expected, meshBounds(holder.getDisplay(), workplane));
			assertEquals(original.getTransforms(), holder.getDisplay().getTransforms());
			CSG unchanged = source.transformed(TransformFactory.nrToCSG(workplane.inverse().times(worldFromLocal)));
			assertBounds(initial, unchanged.getBounds());
		}
	}

	private static Bounds meshBounds(MeshView view, TransformNR workplane) {
		TriangleMesh mesh = (TriangleMesh) view.getMesh();
		Affine toWorkplane = TransformFactory.nrToAffine(workplane.inverse());
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < mesh.getPoints().size(); i += 3) {
			Point3D point = toWorkplane.transform(view.localToParent(mesh.getPoints().get(i),
					mesh.getPoints().get(i + 1), mesh.getPoints().get(i + 2)));
			minX = Math.min(minX, point.getX());
			minY = Math.min(minY, point.getY());
			minZ = Math.min(minZ, point.getZ());
			maxX = Math.max(maxX, point.getX());
			maxY = Math.max(maxY, point.getY());
			maxZ = Math.max(maxZ, point.getZ());
		}
		return new Bounds(new Vector3d(minX, minY, minZ), new Vector3d(maxX, maxY, maxZ));
	}

	private static void assertBounds(Bounds expected, Bounds actual) {
		assertEquals(expected.getMinX(), actual.getMinX(), EPS, "minimum X");
		assertEquals(expected.getMaxX(), actual.getMaxX(), EPS, "maximum X");
		assertEquals(expected.getMinY(), actual.getMinY(), EPS, "minimum Y");
		assertEquals(expected.getMaxY(), actual.getMaxY(), EPS, "maximum Y");
		assertEquals(expected.getMinZ(), actual.getMinZ(), EPS, "bottom must stay fixed");
		assertEquals(expected.getTotalZ(), actual.getTotalZ(), EPS, "requested height");
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), EPS);
	}

	private static void put(Object target, String name, Object value) throws Exception {
		Field field = ResizeSessionManager.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void onFx(CheckedRunnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private interface CheckedRunnable {
		void run() throws Exception;
	}
}
