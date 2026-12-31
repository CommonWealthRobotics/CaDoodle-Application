package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.RulerManager;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Sphere;

class LimbElbowColorTest extends JavaFxTest {
	@Test
	void hoverUsesLightBlueAndExitOrHideRestoresOrangeWithoutChangingTheOutline() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(3)) {
			FutureTask<Void> task = new FutureTask<>(() -> {
				BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
				when(engine.screenToSceneMMscale(any(Point3D.class))).thenReturn(1.0);
				LimbElbowControl control = new LimbElbowControl(engine, mock(RulerManager.class), () -> true, () -> {
				}, () -> {
				}, point -> () -> {
				}, () -> {
				});
				control.update(f.limb, 1000, 800, -400, new TransformNR(), 60, false);
				Sphere grip = (Sphere) control.nodes().stream()
						.filter(node -> node instanceof Sphere && !node.isMouseTransparent()).findFirst().get();
				PhongMaterial color = (PhongMaterial) grip.getMaterial();
				assertEquals(Color.ORANGE, color.getDiffuseColor());
				hover(grip, MouseEvent.MOUSE_ENTERED);
				assertEquals(Color.LIGHTBLUE, color.getDiffuseColor());
				assertTrue(control.beginDrag());
				assertEquals(Color.LIGHTBLUE, color.getDiffuseColor());
				control.cancelDrag();
				assertEquals(Color.LIGHTBLUE, color.getDiffuseColor());
				hover(grip, MouseEvent.MOUSE_EXITED);
				assertEquals(Color.ORANGE, color.getDiffuseColor());
				hover(grip, MouseEvent.MOUSE_ENTERED);
				control.hide();
				assertEquals(Color.ORANGE, color.getDiffuseColor());
				assertEquals(Color.BLACK,
						((PhongMaterial) ((Sphere) control.outline()).getMaterial()).getDiffuseColor());
				return null;
			});
			Platform.runLater(task);
			task.get(30, TimeUnit.SECONDS);
		}
	}

	private static void hover(Node node, EventType<MouseEvent> type) {
		Event.fireEvent(node, new MouseEvent(type, 0, 0, 0, 0, MouseButton.NONE, 0, false, false, false, false, false,
				false, false, false, false, true, null));
	}
}
