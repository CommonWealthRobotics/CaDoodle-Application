package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.PerspectiveCamera;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Sphere;
import javafx.scene.transform.Affine;

class LimbHandleSizeTest extends JavaFxTest {
	@Test
	void elbowMatchesTheExistingLimbGripAtDifferentZoomScales() throws Exception {
		try (ElbowTestFixture fixture = new ElbowTestFixture(3)) {
			FutureTask<Void> task = new FutureTask<>(() -> {
				BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
				VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
				when(camera.getCamera()).thenReturn(new PerspectiveCamera());
				when(engine.getFlyingCamera()).thenReturn(camera);
				when(engine.getOverlayPane()).thenReturn(new Pane());
				AtomicReference<Double> zoomScale = new AtomicReference<>(1.0);
				when(engine.screenToSceneMMscale(any(Point3D.class))).thenAnswer(call -> zoomScale.get());
				ArmPointManipulator existing = new ArmPointManipulator(() -> {
				}, event -> {
				}, mock(ActiveProject.class), engine, new Affine(), () -> {
				}, () -> {
				}, mock(WorkplaneManager.class), mock(ControlSprites.class));
				LimbElbowControl elbow = new LimbElbowControl(engine, mock(RulerManager.class), () -> true, () -> {
				}, () -> {
				}, point -> () -> {
				}, () -> {
				});
				Node grip = elbow.nodes().stream().filter(node -> node instanceof Sphere).findFirst().get();
				for (double scale : new double[]{0.2, 1.0, 3.0}) {
					zoomScale.set(scale);
					existing.threeDTarget(1000, 800, -400, new TransformNR(), new TransformNR(), false);
					elbow.update(fixture.limb, 1000, 800, -400, new TransformNR(), 60, false);
					assertEquals(existing.tip.getMesh().getBoundsInParent().getWidth(),
							grip.getBoundsInParent().getWidth(), 1e-6,
							"Limb grips must have the same displayed diameter");
				}
				return null;
			});
			Platform.runLater(task);
			task.get(30, TimeUnit.SECONDS);
		}
	}
}
