package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.ResizingHandle;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.sun.javafx.geom.PickRay;
import com.sun.javafx.geom.Vec3d;
import com.sun.javafx.scene.NodeHelper;
import com.sun.javafx.scene.input.PickResultChooser;

import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.DepthTest;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.PerspectiveCamera;
import javafx.scene.Scene;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape3D;
import javafx.scene.shape.Sphere;

class RobotHandleOutlineTest extends JavaFxTest {
	@Test
	void allThreeOutlinesAreRegisteredBehindTheirColoredGripsAndDoNotInterceptPicking() throws Exception {
		try (ElbowTestFixture limb = new ElbowTestFixture(3)) {
			onFx(() -> {
				Fixture f = new Fixture();
				for (ArmPointManipulator arm : new ArmPointManipulator[]{f.manager.baseManipulator,
						f.manager.tipManipulator}) {
					arm.threeDTarget(1000, 800, -400, new TransformNR(), new TransformNR(), false);
					Node grip = arm.tip.getMesh(), outline = arm.tip.getOutline();
					assertPair(f, grip, outline);
					assertTrue(outline.getBoundsInParent().getWidth() > grip.getBoundsInParent().getWidth());
					assertPicking(grip, outline);
					arm.hide();
					assertFalse(grip.isVisible());
					assertFalse(outline.isVisible());
					arm.show();
					assertTrue(grip.isVisible());
					assertTrue(outline.isVisible());
				}
				LimbElbowControl elbow = f.manager.elbowControl;
				elbow.update(limb.limb, 1000, 800, -400, new TransformNR(), 60, false);
				Node grip = elbow.nodes().stream().filter(n -> n instanceof Sphere && !n.isMouseTransparent())
						.findFirst().get();
				assertPair(f, grip, elbow.outline());
				assertPicking(grip, elbow.outline());
				elbow.hide();
				assertFalse(grip.isVisible());
				assertFalse(elbow.outline().isVisible());
				return null;
			});
		}
	}

	@Test
	void elbowOutlineTracksCameraDirectionZoomAndLimbPosition() throws Exception {
		try (ElbowTestFixture limb = new ElbowTestFixture(3)) {
			onFx(() -> {
				Fixture f = new Fixture();
				LimbElbowControl elbow = f.manager.elbowControl;
				Node grip = elbow.nodes().stream().filter(n -> n instanceof Sphere && !n.isMouseTransparent())
						.findFirst().get();
				Node outline = elbow.outline();
				for (double zoom : new double[]{0.25, 1, 3}) {
					when(f.engine.screenToSceneMMscale(any(Point3D.class))).thenReturn(zoom);
					for (RotationNR rotation : new RotationNR[]{new RotationNR(), new RotationNR(35, -20, 75)}) {
						limb.limb.setRobotToFiducialTransform(new TransformNR(zoom * 20, 15, -7));
						elbow.update(limb.limb, 1000, 800, -400, new TransformNR(rotation), 60, false);
						Point3D delta = outline.localToParent(Point3D.ZERO).subtract(grip.localToParent(Point3D.ZERO));
						double[][] matrix = rotation.getRotationMatrix();
						Point3D forward = new Point3D(matrix[0][2], matrix[1][2], matrix[2][2]);
						assertEquals(ResizingHandle.OUTLINE_OFFSET * grip.getScaleX(), delta.dotProduct(forward), 1e-8);
						assertEquals(0, delta.crossProduct(forward).magnitude(), 1e-8);
						Point3D width = outline.getLocalToParentTransform().deltaTransform(new Point3D(1, 0, 0));
						assertEquals(ResizingHandle.OUTLINE_SCALE * grip.getScaleX(), width.magnitude(), 1e-8);
						assertTrue(outline.isVisible());
					}
				}
				elbow.update(limb.limb, 1000, 800, -400, new TransformNR(), 60, true);
				assertFalse(grip.isVisible());
				assertFalse(outline.isVisible());
				return null;
			});
		}
	}

	private static void assertPair(Fixture f, Node grip, Node outline) {
		assertTrue(f.userNodes.contains(grip));
		assertTrue(f.userNodes.contains(outline));
		assertTrue(f.manager.handles.contains(outline));
		assertTrue(outline.isMouseTransparent());
		assertTrue(grip.getViewOrder() < outline.getViewOrder());
		assertTrue(outline.getViewOrder() < 0);
		assertEquals(Color.BLACK, ((PhongMaterial) ((Shape3D) outline).getMaterial()).getDiffuseColor());
		assertEquals(DepthTest.DISABLE, outline.getDepthTest());
	}

	private static void assertPicking(Node grip, Node outline) {
		Point3D center = grip.localToParent(Point3D.ZERO);
		Group pair = new Group(grip, outline);
		pair.setTranslateX(-center.getX());
		pair.setTranslateY(-center.getY());
		pair.setTranslateZ(-center.getZ());
		Rectangle underneath = new Rectangle(-50, -50, 100, 100);
		underneath.setTranslateZ(30);
		Group root = new Group(underneath, pair);
		new Scene(root, 100, 100, true);
		assertSame(grip, pick(root, 0));
		double radius = grip.getBoundsInParent().getWidth() / 2;
		assertSame(underneath, pick(root, radius * 1.2), "The black outline must not enlarge the clickable grip");
		pair.getChildren().clear();
	}

	private static Node pick(Group root, double x) {
		PickResultChooser result = new PickResultChooser();
		NodeHelper.pickNode(root, new PickRay(new Vec3d(x, 0, -100), new Vec3d(0, 0, 1), 0, Double.POSITIVE_INFINITY),
				result);
		assertNotNull(result.toPickResult());
		return result.toPickResult().getIntersectedNode();
	}

	private static <T> T onFx(Callable<T> action) throws Exception {
		FutureTask<T> task = new FutureTask<>(action);
		Platform.runLater(task);
		return task.get(30, TimeUnit.SECONDS);
	}

	private static final class Fixture {
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final List<Node> userNodes = new ArrayList<>();
		final LimbControlManager manager;

		Fixture() {
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(camera.getCamera()).thenReturn(new PerspectiveCamera());
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getOverlayPane()).thenReturn(new Pane());
			when(engine.screenToSceneMMscale(any(Point3D.class))).thenReturn(1.0);
			doAnswer(call -> {
				userNodes.add((Node) call.getArguments()[0]);
				return null;
			}).when(engine).addUserNode(any(Node.class));
			manager = new LimbControlManager(engine, mock(SelectionSession.class), mock(ActiveProject.class),
					mock(RulerManager.class), mock(WorkplaneManager.class), mock(ControlSprites.class));
		}
	}
}
