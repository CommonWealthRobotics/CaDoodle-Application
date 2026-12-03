package com.commonwealthrobotics.controls;

import javax.vecmath.Matrix4d;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Transform;

/** Pure validation of signed physical dimensions and dimensionless resize transforms. */
public final class ResizeValidation {
	public static final double MIN_DIMENSION = 0.001;

	private ResizeValidation() {
	}

	public static boolean isValidDimension(double value) {
		return Double.isFinite(value) && Math.abs(value) >= MIN_DIMENSION;
	}

	public static void requireDimensions(double x, double y, double z) {
		requireDimension("x", x);
		requireDimension("y", y);
		requireDimension("z", z);
	}

	private static void requireDimension(String axis, double value) {
		if (!isValidDimension(value)) {
			throw new IllegalArgumentException(
					axis + " dimension must be finite with magnitude at least " + MIN_DIMENSION + "; got " + value);
		}
	}

	public static void requireBounds(Bounds bounds) {
		requireSourceBounds(bounds);
		requireSpan(bounds.getMinX(), bounds.getMaxX());
		requireSpan(bounds.getMinY(), bounds.getMaxY());
		requireSpan(bounds.getMinZ(), bounds.getMaxZ());
	}

	public static void requireSourceBounds(Bounds bounds) {
		if (bounds == null) {
			throw new IllegalArgumentException("Resize bounds must be provided");
		}
		if (!Double.isFinite(bounds.getMinX()) || !Double.isFinite(bounds.getMinY())
				|| !Double.isFinite(bounds.getMinZ()) || !Double.isFinite(bounds.getMaxX())
				|| !Double.isFinite(bounds.getMaxY()) || !Double.isFinite(bounds.getMaxZ())) {
			throw new IllegalArgumentException("Resize bounds coordinates must be finite");
		}
		requireScale(bounds.getTotalX());
		requireScale(bounds.getTotalY());
		requireScale(bounds.getTotalZ());
	}

	public static void requireCoordinates(double... coordinates) {
		for (double coordinate : coordinates)
			if (!Double.isFinite(coordinate))
				throw new IllegalArgumentException("Resize coordinates must be finite; got " + coordinate);
	}

	public static double requireSpan(double start, double end) {
		requireCoordinates(start, end);
		double span = end - start;
		// Calculated geometry uses the kernel tolerance; entered dimensions stay strict
		double roundoff = Math.max(Plane.getEPSILON(), (Math.ulp(start) + Math.ulp(end)) / 2);
		if (!Double.isFinite(span) || span == 0 || MIN_DIMENSION - Math.abs(span) > roundoff)
			throw new IllegalArgumentException(
					"Resize span must have magnitude at least " + MIN_DIMENSION + "; got " + span);
		return span;
	}

	public static void requireScale(double scale) {
		if (!Double.isFinite(scale) || scale == 0.0) {
			throw new IllegalArgumentException("Resize scale must be finite and nonzero; got " + scale);
		}
	}

	public static void requireScaledDimensions(Bounds bounds, double sx, double sy, double sz) {
		requireSourceBounds(bounds);
		requireScale(sx);
		requireScale(sy);
		requireScale(sz);
		requireSpan(0, (bounds.getMaxX() - bounds.getMinX()) * sx);
		requireSpan(0, (bounds.getMaxY() - bounds.getMinY()) * sy);
		requireSpan(0, (bounds.getMaxZ() - bounds.getMinZ()) * sz);
	}

	public static void requireTransform(Transform transform) {
		if (transform == null) {
			throw new IllegalArgumentException("Resize transform must be provided");
		}
		Matrix4d m = transform.getInternalMatrix();
		if (!Double.isFinite(m.m00) || !Double.isFinite(m.m01) || !Double.isFinite(m.m02) || !Double.isFinite(m.m03)
				|| !Double.isFinite(m.m10) || !Double.isFinite(m.m11) || !Double.isFinite(m.m12)
				|| !Double.isFinite(m.m13) || !Double.isFinite(m.m20) || !Double.isFinite(m.m21)
				|| !Double.isFinite(m.m22) || !Double.isFinite(m.m23) || !Double.isFinite(m.m30)
				|| !Double.isFinite(m.m31) || !Double.isFinite(m.m32) || !Double.isFinite(m.m33)) {
			throw new IllegalArgumentException("Resize transform matrix entries must be finite");
		}
		if (m.m30 != 0.0 || m.m31 != 0.0 || m.m32 != 0.0 || m.m33 != 1.0) {
			throw new IllegalArgumentException("Resize transform must be affine");
		}
		double determinant = m.m00 * (m.m11 * m.m22 - m.m12 * m.m21) - m.m01 * (m.m10 * m.m22 - m.m12 * m.m20)
				+ m.m02 * (m.m10 * m.m21 - m.m11 * m.m20);
		if (!Double.isFinite(determinant) || determinant == 0.0) {
			throw new IllegalArgumentException(
					"Resize transform determinant must be finite and nonzero; got " + determinant);
		}
	}
}
