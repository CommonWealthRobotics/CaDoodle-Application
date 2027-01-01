package com.commonwealthrobotics.robot;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

import javax.vecmath.Quat4d;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.scene.transform.Affine;

/** FX-thread camera tracking; preserves the user's view relative to the initial body pose. */
public final class PhysicsCameraTracking {
	// 125 ms time constant; the same exponential response applies to position and orientation.
	private static final double RESPONSE_PER_SECOND = 8.0;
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
		if (active.isPresent() && active.get().base == base)
			active.get().target = Objects.requireNonNull(pose, "pose").copy();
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
		double amount = -Math.expm1(-RESPONSE_PER_SECOND * seconds);
		TransformNR from = tracking.smoothed;
		TransformNR to = tracking.target;
		Quat4d rotation = slerp(quaternion(from), quaternion(to), amount);
		tracking.smoothed = new TransformNR(from.getX() + amount * (to.getX() - from.getX()),
				from.getY() + amount * (to.getY() - from.getY()), from.getZ() + amount * (to.getZ() - from.getZ()),
				new RotationNR(rotation.w, rotation.x, rotation.y, rotation.z));
		TransformFactory.nrToAffine(tracking.smoothed.times(tracking.initialInverse), tracking.affine);
	}

	private static Quat4d quaternion(TransformNR pose) {
		RotationNR rotation = pose.getRotation();
		return new Quat4d(rotation.getRotationMatrix2QuaturnionX(), rotation.getRotationMatrix2QuaturnionY(),
				rotation.getRotationMatrix2QuaturnionZ(), rotation.getRotationMatrix2QuaturnionW());
	}

	private static Quat4d slerp(Quat4d from, Quat4d to, double amount) {
		double dot = from.x * to.x + from.y * to.y + from.z * to.z + from.w * to.w;
		if (dot < 0) {
			to.negate();
			dot = -dot;
		}
		double angle = Math.acos(Math.min(1.0, dot));
		double sine = Math.sin(angle);
		// Coincident quaternions have no defined spherical interpolation axis.
		double left = sine > 1e-12 ? Math.sin((1 - amount) * angle) / sine : 1 - amount;
		double right = sine > 1e-12 ? Math.sin(amount * angle) / sine : amount;
		return new Quat4d(left * from.x + right * to.x, left * from.y + right * to.y, left * from.z + right * to.z,
				left * from.w + right * to.w);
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
		TransformNR smoothed;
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
			initialInverse = initial.inverse();
			target = initial;
			smoothed = initial;
		}
	}
}
