package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.vecmath.Matrix4d;

import org.junit.jupiter.api.Test;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

class ResizeValidationTest {
	@Test
	void signedDimensionBoundaryIsInclusive() {
		for (double sign : new double[]{-1, 1}) {
			double boundary = sign * ResizeValidation.MIN_DIMENSION;
			assertTrue(ResizeValidation.isValidDimension(boundary));
			assertTrue(ResizeValidation.isValidDimension(Math.nextAfter(boundary, sign * Double.POSITIVE_INFINITY)));
			assertFalse(ResizeValidation.isValidDimension(Math.nextAfter(boundary, 0)));
			assertDoesNotThrow(() -> ResizeValidation.requireDimensions(boundary, boundary, boundary));
		}
		assertDoesNotThrow(() -> ResizeValidation.requireDimensions(-10, 20, -30));
	}

	@Test
	void coordinateRoundoffDoesNotRejectBoundaryDimensions() {
		for (double start : new double[]{-10000, -40, 0, 40, 10000}) {
			for (double sign : new double[]{-1, 1}) {
				assertDoesNotThrow(() -> ResizeValidation.requireSpan(start, start + sign * 0.001));
				assertThrows(IllegalArgumentException.class,
						() -> ResizeValidation.requireSpan(start, start + sign * 0.0005));
			}
		}
		assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireSpan(1e20, 1e20));
		assertDoesNotThrow(() -> ResizeValidation.requireSpan(0, Math.nextDown(0.001)));
		assertFalse(ResizeValidation.isValidDimension(Math.nextDown(0.001)));
		double original = 20;
		double transformed = original + (original * (0.001 / 40) - original);
		assertDoesNotThrow(() -> ResizeValidation.requireSpan(-transformed, transformed));
	}

	@Test
	void invalidDimensionsAreRejectedOnEveryAxis() {
		for (double value : new double[]{0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE, 0.0009, -0.0009, Double.NaN,
				Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			assertFalse(ResizeValidation.isValidDimension(value));
			IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
					() -> ResizeValidation.requireDimensions(value, 1, 1));
			assertTrue(failure.getMessage().contains("x"));
			assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireDimensions(1, value, 1));
			assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireDimensions(1, 1, value));
		}
	}

	@Test
	void crossedBoundsAndMirroringRemainValidWithoutMutation() {
		Bounds bounds = bounds(-2, 3, -4);
		assertDoesNotThrow(() -> ResizeValidation.requireBounds(bounds));
		assertDoesNotThrow(() -> ResizeValidation.requireScaledDimensions(bounds, -2, -3, -4));
		assertEquals(-2, bounds.getMaxX());
		assertEquals(-4, bounds.getMaxZ());
	}

	@Test
	void invalidSourceBoundsCannotBeRescuedByScaling() {
		for (double value : new double[]{0, Double.NaN, Double.POSITIVE_INFINITY}) {
			assertThrows(IllegalArgumentException.class,
					() -> ResizeValidation.requireScaledDimensions(bounds(value, 1, 1), 100, 1, 1));
		}
		Bounds overflowingSpan = new Bounds(new Vector3d(-Double.MAX_VALUE, 0, 0),
				new Vector3d(Double.MAX_VALUE, 1, 1));
		assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireBounds(overflowingSpan));
		assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireBounds(null));
		assertDoesNotThrow(() -> ResizeValidation.requireScaledDimensions(bounds(0.0005, 1, 1), 2, 1, 1));
	}

	@Test
	void scaleFactorsAreDimensionlessAndPhysicalResultsSetTheLimit() {
		for (double scale : new double[]{Double.MIN_VALUE, -Double.MIN_VALUE, 0.00001, -0.00001, Double.MAX_VALUE}) {
			assertDoesNotThrow(() -> ResizeValidation.requireScale(scale));
		}
		assertDoesNotThrow(
				() -> ResizeValidation.requireScaledDimensions(bounds(1000, 1000, 1000), 0.00001, -0.00001, 0.00001));
		assertDoesNotThrow(() -> ResizeValidation.requireScaledDimensions(bounds(1, 1, 1), 0.001, -0.001, 1));
		assertThrows(IllegalArgumentException.class,
				() -> ResizeValidation.requireScaledDimensions(bounds(1, 1, 1), 0.00001, 1, 1));
		for (double scale : new double[]{0, -0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireScale(scale));
			assertThrows(IllegalArgumentException.class,
					() -> ResizeValidation.requireScaledDimensions(bounds(1, 1, 1), 1, scale, 1));
		}
	}

	@Test
	void derivedDimensionsRejectOverflowAndUnderflowWithoutArbitraryMaximum() {
		assertDoesNotThrow(() -> ResizeValidation.requireScaledDimensions(bounds(Double.MAX_VALUE, 1, 1), 1, 1, 1));
		assertThrows(IllegalArgumentException.class,
				() -> ResizeValidation.requireScaledDimensions(bounds(Double.MAX_VALUE, 1, 1), 2, 1, 1));
		assertThrows(IllegalArgumentException.class,
				() -> ResizeValidation.requireScaledDimensions(bounds(0.001, 1, 1), Double.MIN_VALUE, 1, 1));
	}

	@Test
	void affineScaleAndTranslationAroundPivotAreAcceptedWithoutMutation() {
		Transform transform = new Transform().translate(10, -20, 30).scale(-0.00001, 2, 3).translate(-10, 20, -30);
		Matrix4d before = new Matrix4d(transform.getInternalMatrix());
		assertDoesNotThrow(() -> ResizeValidation.requireTransform(transform));
		assertEquals(before, transform.getInternalMatrix());
		assertDoesNotThrow(() -> ResizeValidation.requireTransform(new Transform()));
	}

	@Test
	void everyNonfiniteMatrixEntryIsRejected() {
		for (int row = 0; row < 4; row++) {
			for (int column = 0; column < 4; column++) {
				for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
					Transform transform = new Transform();
					transform.getInternalMatrix().setElement(row, column, value);
					assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireTransform(transform));
				}
			}
		}
	}

	@Test
	void singularNonAffineAndUnrepresentableDeterminantsAreRejected() {
		for (double diagonal : new double[]{0, 1e200, 1e-200}) {
			Transform transform = new Transform();
			Matrix4d m = transform.getInternalMatrix();
			m.m00 = diagonal;
			m.m11 = diagonal;
			m.m22 = diagonal;
			assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireTransform(transform));
		}
		Transform dependentRows = new Transform();
		dependentRows.getInternalMatrix().m10 = 1;
		dependentRows.getInternalMatrix().m11 = 0;
		assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireTransform(dependentRows));
		for (int column = 0; column < 4; column++) {
			Transform transform = new Transform();
			transform.getInternalMatrix().setElement(3, column, 2);
			assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireTransform(transform));
		}
		assertThrows(IllegalArgumentException.class, () -> ResizeValidation.requireTransform(null));
	}

	private static Bounds bounds(double x, double y, double z) {
		return new Bounds(new Vector3d(0, 0, 0), new Vector3d(x, y, z));
	}
}
