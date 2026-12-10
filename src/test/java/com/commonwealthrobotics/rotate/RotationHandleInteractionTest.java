package com.commonwealthrobotics.rotate;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.RulerManager;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.sdk.addons.kinematics.math.EulerAxis;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.transform.Affine;

class RotationHandleInteractionTest {
//	@BeforeAll
//	static void startFx() throws Exception {
//		CountDownLatch started = new CountDownLatch(1);
//		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
//		assertTrue(started.await(15, TimeUnit.SECONDS));
//	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static RotationHandle handle(AtomicInteger saves) {
		return new RotationHandle(EulerAxis.azimuth, new Affine(), new Affine(), null, null, null, new Affine(),
				new RulerManager(null), transform -> saves.incrementAndGet());
	}

	private static MouseEvent mouse(EventType<MouseEvent> type, Node picked) {
		return new MouseEvent(type, 50, 0, 50, 0, MouseButton.PRIMARY, 1, false, false, false, false,
				type == MouseEvent.MOUSE_DRAGGED, false, false, false, false, false,
				new PickResult(picked, new Point3D(50, 0, 0), 1));
	}

	@Test
	void hoverPreviewDoesNotCaptureMouseUntilActivated() throws Exception {
		onFx(() -> {
			RotationHandle rotation = handle(new AtomicInteger());
			rotation.handle.fireEvent(mouse(MouseEvent.MOUSE_ENTERED, rotation.handle));
			assertTrue(rotation.controlCircle.isVisible());
			assertTrue(rotation.controlCircle.isMouseTransparent());
			assertTrue(rotation.arc.isMouseTransparent());
			assertFalse(rotation.getImageSet().isPickOnBounds());
			rotation.handle.fireEvent(mouse(MouseEvent.MOUSE_EXITED, rotation.handle));
			assertFalse(rotation.controlCircle.isVisible());
		});
	}

	@Test
	void activationSurvivesLayoutAndCancellationRestoresHandleOnlyInteraction() throws Exception {
		onFx(() -> {
			RotationHandle rotation = handle(new AtomicInteger());
			rotation.setSelected(true);
			assertFalse(rotation.controlCircle.isMouseTransparent());
			rotation.updateControls(800, 600, -500, 0, 0, 0, 0, 0, Collections.emptyList(),
					new Bounds(new Vector3d(0, 0, 0), new Vector3d(20, 20, 20)), new TransformNR(), 45, 1);
			rotation.handle.fireEvent(mouse(MouseEvent.MOUSE_ENTERED, rotation.handle));
			rotation.handle.fireEvent(mouse(MouseEvent.MOUSE_EXITED, rotation.handle));
			assertTrue(rotation.controlCircle.isVisible(), "Activated circle must survive pointer exit and layout");
			rotation.arc.setVisible(true);
			rotation.TDnumber.show();
			rotation.setSelected(false);
			assertFalse(rotation.isSelected());
			assertTrue(rotation.controlCircle.isMouseTransparent());
			assertFalse(rotation.controlCircle.isVisible());
			assertFalse(rotation.arc.isVisible());
			assertFalse(((TextField) rotation.TDnumber.getTextField().get(0)).isVisible());
			rotation.handle.fireEvent(mouse(MouseEvent.MOUSE_ENTERED, rotation.handle));
			assertTrue(rotation.controlCircle.isVisible());
			assertTrue(rotation.controlCircle.isMouseTransparent());
		});
	}

	@Test
	void inactiveCircleIgnoresPressDragAndRelease() throws Exception {
		onFx(() -> {
			AtomicInteger saves = new AtomicInteger();
			RotationHandle rotation = handle(saves);
			rotation.controlCircle.setFitHeight(100);
			rotation.controlCircle.setFitWidth(100);
			rotation.controlCircle.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, rotation.controlCircle));
			rotation.getImageSet().fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, rotation.controlCircle));
			rotation.getImageSet().fireEvent(mouse(MouseEvent.MOUSE_RELEASED, rotation.controlCircle));
			assertEquals(0, saves.get());
			assertFalse(rotation.isSelected());
		});
	}

	@Test
	void sessionResetDiscardsRotationPreviewOnFx() throws Exception {
		final RotationSessionManager[] manager = new RotationSessionManager[1];
		AtomicBoolean changedOnFx = new AtomicBoolean();
		onFx(() -> {
			manager[0] = new RotationSessionManager(new Affine(), null, null, new Affine(), new RulerManager(null),
					transform -> fail("Cancel must not save a rotation"));
			manager[0].getViewRotation().setTx(12);
			manager[0].getViewRotation().txProperty()
					.addListener((obs, oldValue, newValue) -> changedOnFx.set(Platform.isFxApplicationThread()));
		});
		manager[0].resetSelected();
		onFx(() -> assertTrue(manager[0].getViewRotation().isIdentity()));
		assertTrue(changedOnFx.get());
	}
}
