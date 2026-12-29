package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.scene.paint.Color;

class RobotFiducialGeometryTest {
	@Test
	void preservesExactPreviewCoordinatesAndOffsetsTriangleIndicesAcrossJson() {
		CSG pin = new Cube(2, 2, 6).toCSG().movex(0.000000123);
		CSG second = pin.movex(8), third = pin.movey(8);
		RobotFiducialGeometry geometry = RobotFiducialGeometry.capture(Arrays.asList(pin, second, third));
		Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
		CSG hole = gson.fromJson(gson.toJson(geometry), RobotFiducialGeometry.class).createHole("marker", "robot");
		int coordinates = pin.getVertices().length;
		assertEquals(coordinates * 3, hole.getVertices().length);
		assertArrayEquals(pin.getVertices(), Arrays.copyOfRange(hole.getVertices(), 0, coordinates), 0);
		assertArrayEquals(second.getVertices(), Arrays.copyOfRange(hole.getVertices(), coordinates, coordinates * 2),
				0);
		assertArrayEquals(third.getVertices(), Arrays.copyOfRange(hole.getVertices(), coordinates * 2, coordinates * 3),
				0);
		for (int part = 0; part < 3; part++)
			for (int triangle = 0; triangle < pin.getTriangles().length; triangle++)
				assertEquals(pin.getTriangles()[triangle] + part * coordinates / 3,
						hole.getTriangles()[part * pin.getTriangles().length + triangle]);
		pin.getVertices()[0] = 12345;
		hole.getVertices()[1] = 67890;
		CSG fresh = geometry.createHole("marker", "robot");
		assertNotEquals(12345, fresh.getVertices()[0]);
		assertNotEquals(67890, fresh.getVertices()[1]);
	}

	@Test
	void rejectsMissingEmptyNonfiniteAndInvalidIndexedGeometry() {
		assertThrows(NullPointerException.class, () -> RobotFiducialGeometry.capture(null));
		assertThrows(IllegalArgumentException.class, () -> RobotFiducialGeometry.capture(Collections.emptyList()));
		assertThrows(NullPointerException.class, () -> RobotFiducialGeometry.capture(Collections.singletonList(null)));
		assertThrows(IllegalArgumentException.class, () -> RobotFiducialGeometry
				.capture(Collections.singletonList(new CSG(new double[0], new long[0], Color.GRAY))));
		CSG invalid = new Cube(2).toCSG();
		invalid.getVertices()[0] = Double.NaN;
		assertThrows(IllegalArgumentException.class,
				() -> RobotFiducialGeometry.capture(Collections.singletonList(invalid)));
		CSG badIndex = new Cube(2).toCSG();
		badIndex.getTriangles()[0] = -1;
		assertThrows(IllegalArgumentException.class,
				() -> RobotFiducialGeometry.capture(Collections.singletonList(badIndex)));
	}

	@Test
	void ownershipUsesMetadataRatherThanTheObjectName() {
		CSG ordinary = new Cube(2).toCSG().setName("RobotFiducial-robot");
		assertFalse(RobotFiducialGeometry.belongsTo(ordinary, "robot"));
		CSG marker = RobotFiducialGeometry.capture(Collections.singletonList(ordinary)).createHole("arbitrary",
				"robot");
		assertTrue(RobotFiducialGeometry.belongsTo(marker, "robot"));
		assertFalse(RobotFiducialGeometry.belongsTo(marker, "other"));
	}
}
