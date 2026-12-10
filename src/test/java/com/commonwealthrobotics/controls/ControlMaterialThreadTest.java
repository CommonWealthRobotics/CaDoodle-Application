package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;

class ControlMaterialThreadTest {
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

	@Test
	void workerResetAppliesArrowMaterialOnFx() throws Exception {
		AtomicReference<MoveUpArrow> arrow = new AtomicReference<>();
		AtomicBoolean changedOnFx = new AtomicBoolean();
		CountDownLatch changed = new CountDownLatch(1);
		onFx(() -> {
			Manipulation manipulation = new Manipulation(new Affine(), new Vector3d(0, 0, 1), new TransformNR());
			MoveUpArrow control = new MoveUpArrow(new Affine(), new Affine(), new Affine(), new Scale(), manipulation,
					() -> {
					}, () -> {
					});
			arrow.set(control);
			PhongMaterial material = (PhongMaterial) control.getMesh().getMaterial();
			material.setDiffuseColor(Color.RED);
			material.diffuseColorProperty().addListener((observable, oldValue, newValue) -> {
				changedOnFx.set(Platform.isFxApplicationThread());
				changed.countDown();
			});
		});
		arrow.get().resetSelected();
		assertTrue(changed.await(15, TimeUnit.SECONDS));
		assertTrue(changedOnFx.get());
		onFx(() -> assertEquals(new Color(0.2, 0.2, 0.2, 1),
				((PhongMaterial) arrow.get().getMesh().getMaterial()).getDiffuseColor()));
	}
}
