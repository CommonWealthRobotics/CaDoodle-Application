package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import javafx.geometry.Point3D;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Rotate;

class BezierControlHandleCoordinatesTest {
	@Test
	void xyDisplacementRotatesWithoutAddingWorkplaneTranslationAgain() {
		Affine frame = new Affine();
		frame.appendTranslation(100, -200, 300);
		frame.appendRotation(90, Point3D.ZERO, Rotate.Z_AXIS);
		Point3D result = BezierControlHandle.worldPointFromDisplacement(new Point3D(10, 20, 30), frame,
				new Point3D(4, 5, 0));
		assertPoint(new Point3D(5, 24, 30), result);
	}

	@Test
	void zDisplacementFollowsTiltedWorkplaneNormal() {
		Affine frame = new Affine();
		frame.appendTranslation(100, -200, 300);
		frame.appendRotation(90, Point3D.ZERO, Rotate.Y_AXIS);
		Point3D result = BezierControlHandle.worldPointFromDisplacement(new Point3D(10, 20, 30), frame,
				new Point3D(0, 0, 7));
		assertPoint(new Point3D(17, 20, 30), result);
	}

	@Test
	void noMovementKeepsWorldStartUnderTranslatedRotatedWorkplane() {
		Affine frame = new Affine();
		frame.appendTranslation(123, 456, 789);
		frame.appendRotation(37, Point3D.ZERO, new Point3D(1, 2, 3));
		Point3D start = new Point3D(-50, 60, 70);
		assertPoint(start, BezierControlHandle.worldPointFromDisplacement(start, frame, Point3D.ZERO));
	}

	@Test
	void axisHandlesKeepOnlyTheirOwnDisplacementComponent() {
		Point3D displacement = new Point3D(4, 5, 6);
		assertPoint(new Point3D(4, 5, 0),
				BezierControlHandle.constrained(displacement, BezierControlHandle.Axis.PLANE));
		assertPoint(new Point3D(4, 0, 0), BezierControlHandle.constrained(displacement, BezierControlHandle.Axis.X));
		assertPoint(new Point3D(0, 5, 0), BezierControlHandle.constrained(displacement, BezierControlHandle.Axis.Y));
		assertPoint(new Point3D(0, 0, 6), BezierControlHandle.constrained(displacement, BezierControlHandle.Axis.Z));
	}

	@Test
	void xHandleMovesOnlyAlongWorkplaneX() {
		Affine frame = new Affine();
		frame.appendRotation(90, Point3D.ZERO, Rotate.Z_AXIS);
		Point3D start = new Point3D(10, 20, 30);
		Point3D result = BezierControlHandle.worldPointFromDisplacement(start, frame,
				BezierControlHandle.constrained(new Point3D(7, 9, 11), BezierControlHandle.Axis.X));
		assertPoint(new Point3D(10, 27, 30), result);
	}

	private void assertPoint(Point3D expected, Point3D actual) {
		assertEquals(expected.getX(), actual.getX(), 1e-9);
		assertEquals(expected.getY(), actual.getY(), 1e-9);
		assertEquals(expected.getZ(), actual.getZ(), 1e-9);
	}
}
