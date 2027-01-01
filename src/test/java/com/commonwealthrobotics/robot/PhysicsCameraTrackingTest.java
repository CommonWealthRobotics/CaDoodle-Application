package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Transform;

class PhysicsCameraTrackingTest {
	private static final double HALF_RESPONSE_SECONDS = Math.log(2) / 8;

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void startsAtIdentityAndSnapshotsInitialAndTargetPoses() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				TransformNR initial = new TransformNR(12, -35, 67, new RotationNR(23, -42, 71));
				TransformNR original = initial.copy();
				Affine affine = f.start(initial);
				assertPose(new TransformNR(), affine);
				initial.setX(900);
				initial.setRotation(new RotationNR());
				f.tracking.advance(0.1);
				assertPose(new TransformNR(), affine);
				TransformNR target = new TransformNR(32, 5, 47, original.getRotation());
				f.tracking.update(f.base, target);
				target.setX(-900);
				target.setRotation(new RotationNR());
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				assertPose(new TransformNR(10, 20, -10), affine);
			}
		});
	}

	@Test
	void smoothsTranslationExponentiallyRatherThanJumping() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine affine = f.start(new TransformNR());
				f.tracking.update(f.base, new TransformNR(100, -40, 20));
				assertPose(new TransformNR(), affine);
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				assertPose(new TransformNR(50, -20, 10), affine);
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				assertPose(new TransformNR(75, -30, 15), affine);
			}
		});
	}

	@Test
	void smoothsFullOrientationAroundAllAxesAndUsesWorldDeltaOrder() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				TransformNR initial = new TransformNR(30, -10, 20, new RotationNR(25, -33, 17));
				Affine affine = f.start(initial);
				TransformNR relative = rotation(120, 1, 2, 3);
				f.tracking.update(f.base, initial.times(relative));
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				assertPose(initial.times(rotation(60, 1, 2, 3)).times(initial.inverse()), affine);
			}
		});
	}

	@Test
	void crossesAngleWrapAlongShortestArc() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine affine = f.start(rotation(179, 0, 0, 1));
				f.tracking.update(f.base, rotation(-179, 0, 0, 1));
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				assertPose(rotation(1, 0, 0, 1), affine);
			}
		});
	}

	@Test
	void handlesCoincidentTinyAndHalfTurnOrientations() throws Exception {
		onFx(() -> {
			for (double angle : new double[]{0, 0.000001, 0.01, 179.999, 180}) {
				try (Fixture f = new Fixture()) {
					Affine affine = f.start(new TransformNR());
					f.tracking.update(f.base, rotation(angle, 1, 2, 3));
					f.tracking.advance(HALF_RESPONSE_SECONDS);
					assertPose(rotation(angle / 2, 1, 2, 3), affine);
				}
			}
		});
	}

	@Test
	void responseIsIndependentOfFrameRateForTranslationAndRotation() throws Exception {
		onFx(() -> {
			for (double angle : new double[]{0.000001, 0.01, 137, 179.999}) {
				try (Fixture one = new Fixture(); Fixture many = new Fixture()) {
					TransformNR initial = new TransformNR(20, -17, 31, new RotationNR(13, 42, -27));
					Affine single = one.start(initial);
					Affine multiple = many.start(initial);
					TransformNR target = initial.times(rotation(angle, 1, 2, 3));
					target.setX(150);
					target.setY(-75);
					one.tracking.update(one.base, target);
					many.tracking.update(many.base, target);
					one.tracking.advance(0.25);
					for (int frame = 0; frame < 60; frame++)
						many.tracking.advance(0.25 / 60);
					assertPose(TransformFactory.affineToNr(single), multiple);
				}
			}
		});
	}

	@Test
	void ignoresOtherBasesAndStopDetachesAndRestartResetsEverything() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine old = f.start(new TransformNR());
				f.tracking.update(new MobileBase(), new TransformNR(500, 0, 0));
				f.tracking.advance(1);
				assertPose(new TransformNR(), old);
				f.tracking.update(f.base, new TransformNR(100, 0, 0));
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				f.tracking.stop();
				f.tracking.stop();
				verify(f.engine, times(1)).clearCameraTrackingTransform();
				f.tracking.update(f.base, new TransformNR(900, 0, 0));
				f.tracking.advance(1);
				assertPose(new TransformNR(50, 0, 0), old);
				Affine restarted = f.start(new TransformNR(35, 0, 0));
				assertNotSame(old, restarted);
				assertPose(new TransformNR(), restarted);
				f.tracking.advance(1);
				assertPose(new TransformNR(), restarted);
				f.tracking.update(f.base, new TransformNR(55, 0, 0));
				f.tracking.advance(HALF_RESPONSE_SECONDS);
				assertPose(new TransformNR(10, 0, 0), restarted);
				Affine replacement = f.start(rotation(33, 1, 0, 0));
				assertPose(new TransformNR(), replacement);
				verify(f.engine, times(2)).clearCameraTrackingTransform();
			}
		});
	}

	@Test
	void zeroTimeDoesNotMoveAndInvalidElapsedTimeIsRejected() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine affine = f.start(new TransformNR());
				f.tracking.update(f.base, new TransformNR(100, 0, 0));
				f.tracking.advance(0);
				assertPose(new TransformNR(), affine);
				for (double seconds : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY})
					assertThrows(IllegalArgumentException.class, () -> f.tracking.advance(seconds));
			}
		});
	}

	private static TransformNR rotation(double degrees, double x, double y, double z) {
		double halfAngle = Math.toRadians(degrees) / 2;
		double scale = Math.sin(halfAngle) / Math.sqrt(x * x + y * y + z * z);
		return new TransformNR(0, 0, 0, new RotationNR(Math.cos(halfAngle), x * scale, y * scale, z * scale));
	}

	private static void assertPose(TransformNR expected, Affine actual) {
		assertEquals(0,
				expected.getMatrixTransform().minus(TransformFactory.affineToNr(actual).getMatrixTransform()).normF(),
				1e-8);
	}

	private static final class Fixture implements AutoCloseable {
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final PhysicsCameraTracking tracking = new PhysicsCameraTracking(engine);
		final MobileBase base = new MobileBase();

		Affine start(TransformNR initial) {
			tracking.start(base, initial);
			ArgumentCaptor<Transform> transform = ArgumentCaptor.forClass(Transform.class);
			verify(engine, atLeastOnce()).setCameraTrackingTransform(transform.capture());
			return (Affine) transform.getValue();
		}

		@Override
		public void close() {
			tracking.stop();
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(20, TimeUnit.SECONDS);
	}
}
