package com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Transform;

class CalibrationStandConeStretchTest {
	@Test
	void stretchesOnlyZAndKeepsTheTruncatedBlankOnTheGround() {
		CSG truncated = new Cylinder(5.5, 3.2, 3, 48).toCSG().movez(17);
		CSG stretched = CalibrationStandGeometry.stretchTruncatedCone(truncated, 5);
		assertEquals(0, stretched.getMinZ(), 1e-8);
		assertEquals(5, stretched.getMaxZ(), 1e-8);
		assertEquals(truncated.getMinX(), stretched.getMinX(), 1e-8);
		assertEquals(truncated.getMaxX(), stretched.getMaxX(), 1e-8);
		assertEquals(truncated.getMinY(), stretched.getMinY(), 1e-8);
		assertEquals(truncated.getMaxY(), stretched.getMaxY(), 1e-8);
		assertEquals(3.2, radiusAtHeight(stretched, 5), 1e-8);
		assertEquals(17, truncated.getMinZ(), 1e-8);
		assertEquals(20, truncated.getMaxZ(), 1e-8);
	}

	@Test
	void restoresOriginalHeightForDifferentTipCutsWithoutChangingEitherDiameter() {
		for (double pinRadius : Arrays.asList(1.0, 2.5, 3.2, 5.0)) {
			CSG pin = new Cylinder(pinRadius, pinRadius, 15.2, 48).toCSG();
			CSG cone = CalibrationStandGeometry.cone(pin);
			assertEquals(0, cone.getMinZ(), 1e-6);
			assertEquals(8, cone.getMaxZ(), 1e-6);
			assertEquals(11, cone.getTotalX(), 1e-6);
			assertEquals(11, cone.getTotalY(), 1e-6);
			assertEquals(5.5, radiusAtHeight(cone, 0), 1e-6);
			assertEquals(pinRadius, radiusAtHeight(cone, 8), 1e-6);
		}
	}

	@Test
	void anchorsTheStretchedTopBeforeApplyingTheFiducialPose() {
		CSG truncated = new Cylinder(5.5, 3.2, 3, 48).toCSG();
		Transform fiducial = new Transform().translate(20, 30, 40).rotX(90);
		CSG placed = CalibrationStandGeometry.stretchTruncatedCone(truncated, 5).toZMax().transformed(fiducial);
		assertEquals(25, placed.getMinY(), 1e-8);
		assertEquals(30, placed.getMaxY(), 1e-8);
		assertEquals(14.5, placed.getMinX(), 1e-8);
		assertEquals(25.5, placed.getMaxX(), 1e-8);
	}

	@Test
	void rejectsHeightsThatCannotBeStretched() {
		CSG truncated = new Cylinder(5.5, 3.2, 3, 48).toCSG();
		for (double height : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY})
			assertThrows(IllegalArgumentException.class,
					() -> CalibrationStandGeometry.stretchTruncatedCone(truncated, height));
		CSG empty = mock(CSG.class);
		when(empty.getTotalZ()).thenReturn(0d);
		assertThrows(IllegalArgumentException.class, () -> CalibrationStandGeometry.stretchTruncatedCone(empty, 5));
	}

	private static double radiusAtHeight(CSG shape, double height) {
		double radius = 0;
		boolean found = false;
		double[] vertices = shape.getVertices();
		for (int i = 0; i < vertices.length; i += 3) {
			if (Math.abs(vertices[i + 2] - height) <= 1e-6) {
				found = true;
				radius = Math.max(radius, Math.hypot(vertices[i], vertices[i + 1]));
			}
		}
		assertTrue(found, "Expected a planar end at the requested height");
		return radius;
	}
}
