package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.scene.transform.Affine;

/** Pending affine writes coalesce; the latest pose survives each FX queue drain. */
class ManipulationCoalesceTest {
//
//	@BeforeAll
//	static void startFX() throws Exception {
//		CountDownLatch started = new CountDownLatch(1);
//		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
//		assertTrue(started.await(15, TimeUnit.SECONDS));
//	}

	private static void runOnFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static void submitPausedBurst(Manipulation manipulation, int first, int last) throws Exception {
		CountDownLatch paused = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		FutureTask<Void> blocker = new FutureTask<>(() -> {
			paused.countDown();
			assertTrue(release.await(15, TimeUnit.SECONDS), "The producer must release the FX queue");
			return null;
		});
		Platform.runLater(blocker);
		try {
			assertTrue(paused.await(15, TimeUnit.SECONDS));
			for (int i = first; i <= last; i++)
				manipulation.setGlobal(new TransformNR(i, i, i));
		} finally {
			release.countDown();
		}
		blocker.get(15, TimeUnit.SECONDS);
	}

	private static void assertPose(Affine matrix, double expected) {
		assertEquals(expected, matrix.getTx(), 1e-6);
		assertEquals(expected, matrix.getTy(), 1e-6);
		assertEquals(expected, matrix.getTz(), 1e-6);
	}

	@Test
	@Timeout(30)
	void offThreadStormAppliesLatestPose() throws Exception {
		Affine matrix = new Affine();
		Manipulation manipulation = new Manipulation(matrix, new Vector3d(1, 1, 0), new TransformNR());
		submitPausedBurst(manipulation, 1, 100);
		runOnFx(() -> {
			assertPose(matrix, 100);
			assertEquals(1, manipulation.affineWritesForTest, "A pending burst must use one affine write");
		});
	}

	@Test
	@Timeout(30)
	void queuedWriteCountIsBoundedByBurst() throws Exception {
		Affine matrix = new Affine();
		Manipulation manipulation = new Manipulation(matrix, new Vector3d(1, 1, 0), new TransformNR());
		submitPausedBurst(manipulation, 1, 50);
		runOnFx(() -> {
			assertPose(matrix, 50);
			assertEquals(1, manipulation.affineWritesForTest);
		});
		submitPausedBurst(manipulation, 51, 100);
		runOnFx(() -> {
			assertPose(matrix, 100);
			assertEquals(2, manipulation.affineWritesForTest, "A drained burst must allow another pending write");
		});
	}

	@Test
	@Timeout(30)
	void interleavedProductionAndFxDrainsApplyLatestPose() throws Exception {
		Affine matrix = new Affine();
		Manipulation manipulation = new Manipulation(matrix, new Vector3d(1, 1, 0), new TransformNR());
		for (int batch = 0; batch < 10; batch++) {
			final int latest = (batch + 1) * 10;
			for (int i = batch * 10 + 1; i <= latest; i++)
				manipulation.setGlobal(new TransformNR(i, i, i));
			// An active FX consumer can drain several writes; only pending writes coalesce;
			runOnFx(() -> assertPose(matrix, latest));
		}
	}
}
