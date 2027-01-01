package com.commonwealthrobotics.robot;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.transform.Affine;

/** FX-thread position and azimuth tracking; preserves the user's roll, pitch, and view offsets. */
public final class PhysicsCameraTracking {
	// Heading response is independent of the position spring.
	private static final double AZIMUTH_RESPONSE_PER_SECOND = 8.0;
	// Unit-vector roundoff can leave a horizontal component at a vertical heading.
	private static final double HEADING_ROUNDOFF = 16 * Math.ulp(1.0);
	private final BowlerStudio3dEngine engine;
	private Optional<Tracking> active = Optional.empty();

	public PhysicsCameraTracking(BowlerStudio3dEngine engine) {
		this.engine = Objects.requireNonNull(engine, "engine");
	}

	public void start(MobileBase base, TransformNR initialPose) {
		requireFxThread();
		Objects.requireNonNull(base, "base");
		Objects.requireNonNull(initialPose, "initialPose");
		stop();
		Tracking tracking = new Tracking(base, initialPose.copy());
		active = Optional.of(tracking);
		engine.setCameraTrackingTransform(tracking.affine);
		tracking.timer.start();
	}

	public void update(MobileBase base, TransformNR pose) {
		requireFxThread();
		if (active.isPresent() && active.get().base == base) {
			Tracking tracking = active.get();
			tracking.target = Objects.requireNonNull(pose, "pose").copy();
			tracking.targetHeading = heading(tracking.target, tracking.targetHeading);
		}
	}

	public void stop() {
		requireFxThread();
		if (active.isPresent()) {
			active.get().timer.stop();
			active = Optional.empty();
			engine.clearCameraTrackingTransform();
		}
	}

	void advance(double seconds) {
		requireFxThread();
		if (!Double.isFinite(seconds) || seconds < 0)
			throw new IllegalArgumentException("Elapsed seconds must be finite and nonnegative");
		if (!active.isPresent() || seconds == 0)
			return;
		Tracking tracking = active.get();
		double amount = -Math.expm1(-AZIMUTH_RESPONSE_PER_SECOND * seconds);
		TransformNR to = tracking.target;
		double difference = tracking.targetHeading - tracking.heading;
		tracking.heading += amount * Math.atan2(Math.sin(difference), Math.cos(difference));
		Point3D position = tracking.position.advance(new Point3D(to.getX(), to.getY(), to.getZ()), seconds);
		TransformNR smoothed = new TransformNR(position.getX(), position.getY(), position.getZ(),
				RotationNR.getRotationZ(Math.toDegrees(tracking.heading)));
		TransformFactory.nrToAffine(smoothed.times(tracking.initialInverse), tracking.affine);
	}

	private static double heading(TransformNR pose, double previousHeading) {
		double[][] rotation = pose.getRotation().getRotationMatrix();
		if (Math.hypot(rotation[0][0], rotation[1][0]) <= HEADING_ROUNDOFF)
			return previousHeading;
		return Math.atan2(rotation[1][0], rotation[0][0]);
	}

	private static void requireFxThread() {
		if (!Platform.isFxApplicationThread())
			throw new IllegalStateException("Camera tracking must run on the FX application thread");
	}

	private final class Tracking {
		final MobileBase base;
		final TransformNR initialInverse;
		final Affine affine = new Affine();
		TransformNR target;
		final DampedCameraPosition position;
		double heading;
		double targetHeading;
		OptionalLong previousPulse = OptionalLong.empty();
		final AnimationTimer timer = new AnimationTimer() {
			@Override
			public void handle(long now) {
				if (previousPulse.isPresent())
					advance((now - previousPulse.getAsLong()) / 1_000_000_000.0);
				previousPulse = OptionalLong.of(now);
			}
		};

		Tracking(MobileBase base, TransformNR initial) {
			this.base = base;
			heading = heading(initial, 0);
			targetHeading = heading;
			position = new DampedCameraPosition(new Point3D(initial.getX(), initial.getY(), initial.getZ()));
			initialInverse = new TransformNR(initial.getX(), initial.getY(), initial.getZ(),
					RotationNR.getRotationZ(Math.toDegrees(heading))).inverse();
			target = initial;
		}
	}
}
