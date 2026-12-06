package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;

class BezierControlHandleHoverTest {
	@BeforeAll
	static void startFx() throws Exception {
		new javafx.embed.swing.JFXPanel();
	}

	@Test
	void discTurnsRedOnEnterAndBlackOnExit() throws Exception {
		AtomicReference<BezierControlHandle> reference = new AtomicReference<>();
		fx(() -> reference.set(new BezierControlHandle(mock(ActiveProject.class), engine(), point -> {
		}, () -> {
		})));
		BezierControlHandle handle = reference.get();
		Node disc = handle.meshes().get(0);
		try {
			assertColor(disc, Color.BLACK);
			fire(disc, MouseEvent.MOUSE_ENTERED);
			assertColor(disc, Color.RED);
			fire(disc, MouseEvent.MOUSE_EXITED);
			assertColor(disc, Color.BLACK);
		} finally {
			fx(() -> handle.dispose());
		}
	}

	private static BowlerStudio3dEngine engine() {
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(camera.getCamerFrame()).thenReturn(new TransformNR());
		return engine;
	}

	private static Color color(Node node) {
		return ((PhongMaterial) ((MeshView) node).getMaterial()).getDiffuseColor();
	}

	private static void assertColor(Node node, Color expected) throws Exception {
		fx(() -> assertEquals(expected, color(node)));
	}

	private static void fire(Node node, EventType<MouseEvent> type) throws Exception {
		fx(() -> Event.fireEvent(node, new MouseEvent(type, 0, 0, 0, 0, MouseButton.NONE, 0, false, false, false, false,
				false, false, false, false, false, false, new PickResult(node, Point3D.ZERO, 1))));
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
