package com.commonwealthrobotics.robot;

import java.util.Objects;

import javafx.geometry.Point3D;

/** Exact critically damped position response; each advance holds its target constant. */
final class DampedCameraPosition {
	static final double HORIZONTAL_SMOOTH_TIME_SECONDS = 0.35;
	static final double VERTICAL_SMOOTH_TIME_SECONDS = 0.55;
	private final Axis x;
	private final Axis y;
	private final Axis z;
	private Point3D position;

	DampedCameraPosition(Point3D initial) {
		position = Objects.requireNonNull(initial, "initial");
		x = new Axis(initial.getX(), HORIZONTAL_SMOOTH_TIME_SECONDS);
		y = new Axis(initial.getY(), HORIZONTAL_SMOOTH_TIME_SECONDS);
		z = new Axis(initial.getZ(), VERTICAL_SMOOTH_TIME_SECONDS);
	}

	Point3D advance(Point3D target, double seconds) {
		Objects.requireNonNull(target, "target");
		if (!Double.isFinite(seconds) || seconds < 0)
			throw new IllegalArgumentException("Elapsed seconds must be finite and nonnegative");
		if (seconds == 0)
			return position;
		position = new Point3D(x.advance(target.getX(), seconds), y.advance(target.getY(), seconds),
				z.advance(target.getZ(), seconds));
		return position;
	}

	private static final class Axis {
		private final double omega;
		private double position;
		private double velocity;

		Axis(double position, double smoothTime) {
			this.position = position;
			omega = 2 / smoothTime;
		}

		double advance(double target, double seconds) {
			double decay = Math.exp(-omega * seconds);
			if (decay == 0) {
				// The exponential has underflowed; avoid infinity times zero in the polynomial.
				position = target;
				velocity = 0;
			} else {
				double offset = position - target;
				double c = (velocity + omega * offset) * seconds;
				position = target + (offset + c) * decay;
				velocity = (velocity - omega * c) * decay;
			}
			return position;
		}
	}
}
