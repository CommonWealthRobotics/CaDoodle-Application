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
import javafx.geometry.Point3D;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Transform;

class PhysicsCameraTrackingTest {
	private static final double HALF_HEADING_RESPONSE_SECONDS = Math.log(2) / 8;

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
				f.tracking.advance(10);
				assertPose(new TransformNR(20, 40, -20), affine);
			}
		});
	}

	@Test
	void translationStartsGentlyAndConvergesWithoutRinging() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine affine = f.start(new TransformNR());
				f.tracking.update(f.base, new TransformNR(100, -40, 20));
				assertPose(new TransformNR(), affine);
				f.tracking.advance(0.0001);
				assertTrue(affine.getTx() > 0 && affine.getTx() < 0.001);
				double previousX = affine.getTx();
				for (int frame = 0; frame < 120; frame++) {
					f.tracking.advance(1.0 / 60);
					assertTrue(affine.getTx() >= previousX && affine.getTx() <= 100);
					assertEquals(-0.4 * affine.getTx(), affine.getTy(), 1e-8);
					assertTrue(affine.getTz() >= 0 && affine.getTz() <= 20);
					previousX = affine.getTx();
				}
				f.tracking.advance(10);
				assertPose(new TransformNR(100, -40, 20), affine);
			}
		});
	}

	@Test
	void filtersGaitWobbleFromThirtyHertzPhysicsSamples() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine affine = f.start(new TransformNR());
				double horizontalEnergy = 0;
				double verticalEnergy = 0;
				int samples = 0;
				for (int frame = 0; frame < 8 * 120; frame++) {
					if (frame % 4 == 0) {
						double wobble = 10 * Math.sin(2 * Math.PI * 3 * frame / 120.0);
						f.tracking.update(f.base, new TransformNR(wobble, 0, wobble));
					}
					f.tracking.advance(1.0 / 120);
					if (frame >= 3 * 120) {
						horizontalEnergy += affine.getTx() * affine.getTx();
						verticalEnergy += affine.getTz() * affine.getTz();
						samples++;
					}
				}
				assertTrue(Math.sqrt(horizontalEnergy / samples) < 1);
				assertTrue(Math.sqrt(verticalEnergy / samples) < 0.5);
				assertTrue(verticalEnergy < horizontalEnergy);
			}
		});
	}

	@Test
	void headingChangesDoNotWobbleTheSmoothedCenterAtANonOriginAnchor() throws Exception {
		onFx(() -> {
			try (Fixture turning = new Fixture(); Fixture straight = new Fixture()) {
				TransformNR initial = new TransformNR(300, -150, 20, yawPitchRoll(30, 12, -20));
				Affine a = turning.start(initial);
				Affine b = straight.start(initial);
				Point3D anchor = new Point3D(300, -150, 20);
				for (int frame = 0; frame < 120; frame++) {
					turning.tracking.update(turning.base,
							new TransformNR(350, -100, 30, yawPitchRoll(30 + frame, 0, 0)));
					straight.tracking.update(straight.base, new TransformNR(350, -100, 30, yawPitchRoll(30, 0, 0)));
					turning.tracking.advance(1.0 / 60);
					straight.tracking.advance(1.0 / 60);
					assertEquals(0, a.transform(anchor).distance(b.transform(anchor)), 1e-8);
				}
			}
		});
	}

	@Test
	void followsOnlyWorldAzimuthAndKeepsRollAndPitchStable() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				TransformNR initial = new TransformNR(30, -10, 20, yawPitchRoll(25, -33, 17));
				Affine affine = f.start(initial);
				f.tracking.update(f.base, new TransformNR(30, -10, 20, yawPitchRoll(145, 42, -70)));
				f.tracking.advance(HALF_HEADING_RESPONSE_SECONDS);
				TransformNR anchor = new TransformNR(30, -10, 20, RotationNR.getRotationZ(25));
				TransformNR halfway = new TransformNR(30, -10, 20, RotationNR.getRotationZ(85));
				assertPose(halfway.times(anchor.inverse()), affine);
				assertEquals(0, affine.getMxz(), 1e-12);
				assertEquals(0, affine.getMyz(), 1e-12);
				assertEquals(1, affine.getMzz(), 1e-12);
			}
		});
	}

	@Test
	void changesInRollAndPitchAloneNeverRotateTheCamera() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				Affine affine = f.start(new TransformNR(20, 30, 40, yawPitchRoll(62, 15, -25)));
				for (double pitch : new double[]{-89.999, -45, 0, 45, 89.999}) {
					for (double roll : new double[]{-180, -95, 0, 110, 180}) {
						f.tracking.update(f.base, new TransformNR(20, 30, 40, yawPitchRoll(62, pitch, roll)));
						f.tracking.advance(0.5);
						assertPose(new TransformNR(), affine);
					}
				}
			}
		});
	}

	@Test
	void verticalForwardAxisRetainsHeadingUntilAzimuthIsDefinedAgain() throws Exception {
		onFx(() -> {
			for (double pitch : new double[]{-90, 90}) {
				try (Fixture f = new Fixture()) {
					Affine affine = f.start(new TransformNR(yawPitchRoll(42, 0, 0)));
					for (double yaw : new double[]{-170, 0, 125}) {
						for (double roll : new double[]{-180, -45, 0, 75, 180}) {
							f.tracking.update(f.base, new TransformNR(yawPitchRoll(yaw, pitch, roll)));
							f.tracking.advance(0.1);
							assertPose(new TransformNR(), affine);
						}
					}
					f.tracking.update(f.base, new TransformNR(yawPitchRoll(62, 0, 0)));
					f.tracking.advance(HALF_HEADING_RESPONSE_SECONDS);
					assertPose(rotation(10, 0, 0, 1), affine);
				}
				try (Fixture f = new Fixture()) {
					Affine affine = f.start(new TransformNR(10, 20, 30, yawPitchRoll(120, pitch, 55)));
					f.tracking.advance(1);
					assertPose(new TransformNR(), affine);
				}
			}
		});
	}

	@Test
	void crossesAngleWrapAlongShortestArc() throws Exception {
		onFx(() -> {
			for (double direction : new double[]{-1, 1}) {
				try (Fixture f = new Fixture()) {
					Affine affine = f.start(rotation(direction * 179, 0, 0, 1));
					f.tracking.update(f.base, rotation(-direction * 179, 0, 0, 1));
					f.tracking.advance(HALF_HEADING_RESPONSE_SECONDS);
					assertPose(rotation(direction, 0, 0, 1), affine);
				}
			}
		});
	}

	@Test
	void handlesCoincidentTinyAndHalfTurnOrientations() throws Exception {
		onFx(() -> {
			for (double angle : new double[]{-180, -179.999, -0.000001, 0, 0.000001, 0.01, 179.999, 180}) {
				try (Fixture f = new Fixture()) {
					Affine affine = f.start(new TransformNR());
					f.tracking.update(f.base, rotation(angle, 0, 0, 1));
					f.tracking.advance(HALF_HEADING_RESPONSE_SECONDS);
					assertPose(rotation(angle / 2, 0, 0, 1), affine);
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
				f.tracking.advance(HALF_HEADING_RESPONSE_SECONDS);
				TransformNR paused = TransformFactory.affineToNr(old);
				f.tracking.stop();
				f.tracking.stop();
				verify(f.engine, times(1)).clearCameraTrackingTransform();
				f.tracking.update(f.base, new TransformNR(900, 0, 0));
				f.tracking.advance(1);
				assertPose(paused, old);
				Affine restarted = f.start(new TransformNR(35, 0, 0));
				assertNotSame(old, restarted);
				assertPose(new TransformNR(), restarted);
				f.tracking.advance(1);
				assertPose(new TransformNR(), restarted);
				f.tracking.update(f.base, new TransformNR(55, 0, 0));
				f.tracking.advance(0.1);
				try (Fixture fresh = new Fixture()) {
					Affine expected = fresh.start(new TransformNR(35, 0, 0));
					fresh.tracking.update(fresh.base, new TransformNR(55, 0, 0));
					fresh.tracking.advance(0.1);
					assertPose(TransformFactory.affineToNr(expected), restarted);
				}
				f.tracking.advance(10);
				assertPose(new TransformNR(20, 0, 0), restarted);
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

	private static RotationNR yawPitchRoll(double yaw, double pitch, double roll) {
		return new TransformNR(RotationNR.getRotationZ(yaw)).times(new TransformNR(RotationNR.getRotationY(pitch)))
				.times(new TransformNR(RotationNR.getRotationX(roll))).getRotation();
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
