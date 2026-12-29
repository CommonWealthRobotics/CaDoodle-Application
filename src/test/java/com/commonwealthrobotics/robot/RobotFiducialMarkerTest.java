package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;

class RobotFiducialMarkerTest {
	@Test
	void threePinsHaveEightMillimeterOffsetsAndStraddleTheSurfaceAtTheirMidpoints() {
		CSG source = new Cube(2, 4, 12).toCSG().movex(11).movey(-4).movez(9);
		double originalX = source.getMinX();
		double originalY = source.getMinY();
		double originalZ = source.getMinZ();
		List<CSG> pins = RobotFiducialMarker.arrange(source);
		assertEquals(3, pins.size());
		double[][] centers = {{0, 0}, {8, 0}, {0, 8}};
		for (int i = 0; i < pins.size(); i++) {
			CSG pin = pins.get(i);
			assertEquals(centers[i][0], (pin.getMinX() + pin.getMaxX()) / 2, 1e-8);
			assertEquals(centers[i][1], (pin.getMinY() + pin.getMaxY()) / 2, 1e-8);
			assertEquals(-6, pin.getMinZ(), 1e-8);
			assertEquals(6, pin.getMaxZ(), 1e-8);
		}
		assertEquals(originalX, source.getMinX(), 1e-8);
		assertEquals(originalY, source.getMinY(), 1e-8);
		assertEquals(originalZ, source.getMinZ(), 1e-8);
	}
}
