package com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

class CalibrationStandPinPlacementTest {
	@Test
	void centerUsesTheMeasuredPinLengthAndDoesNotMoveTheRegisteredCutter() {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		LinkConfiguration link = new LinkConfiguration();
		TransformNR location = TransformFactory.csgToNR(new Transform().translate(-10.7, 12.6, 0).rotX(-90));
		link.getVitamins().add(new VitaminLocation(false, "linkFiducialPin", "ElecFreakPin", "RoundRound", location));
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getLinkConfiguration(0)).thenReturn(link);
		for (double length : new double[]{12, 15.2, 16}) {
			CSG rawPin = new Cylinder(3.2, 3.2, length, 24).toCSG();
			for (TransformNR tip : Arrays.asList(new TransformNR(40, 0, 60),
					TransformFactory.csgToNR(new Transform().translate(-30, 17, 80).rotX(27).rotY(-43).rotZ(61)))) {
				when(limb.getCurrentTaskSpaceTransform()).thenReturn(tip);
				CalibrationStandPinPlacement placement = CalibrationStandPinPlacement.forLimb(limb, rawPin);
				assertPose(tip.times(location), placement.getRawPinPose());
				assertPose(tip.times(location).times(new TransformNR(0, 0, length / 2)), placement.getCenterPose());
				placement.getCenterPose().setX(999);
				assertPose(tip.times(location).times(new TransformNR(0, 0, length / 2)), placement.getCenterPose());
			}
		}
	}

	@Test
	void flangedPinOuterHalfIsInsideTheBlankAndClearedFromTheFinishedCone() {
		CSG flange = new Cylinder(3.2, 3.2, 0.8, 48).toCSG();
		CSG rawPin = CSG.unionAll(new Cylinder(2.5, 2.5, 15.2, 48).toCSG(), flange, flange.movez(7.2),
				flange.movez(14.4));
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		LinkConfiguration link = new LinkConfiguration();
		TransformNR location = TransformFactory.csgToNR(new Transform().translate(-10.7, 12.6, 0).rotX(-90));
		link.getVitamins().add(new VitaminLocation(false, "linkFiducialPin", "ElecFreakPin", "RoundRound", location));
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getLinkConfiguration(0)).thenReturn(link);
		when(limb.getCurrentTaskSpaceTransform()).thenReturn(
				TransformFactory.csgToNR(new Transform().translate(45, -23, 90).rotX(31).rotY(-47).rotZ(19)));
		CalibrationStandPinPlacement placement = CalibrationStandPinPlacement.forLimb(limb, rawPin);
		CSG pinWorld = rawPin.transformed(TransformFactory.nrToCSG(placement.getRawPinPose()));
		CSG coneWorld = CalibrationStandGeometry.cone(rawPin).toZMax()
				.transformed(TransformFactory.nrToCSG(placement.getCenterPose()));
		CSG coneInPinFrame = coneWorld.transformed(TransformFactory.nrToCSG(placement.getRawPinPose().inverse()));
		assertEquals(-0.4, coneInPinFrame.getMinZ(), 1e-6);
		assertEquals(7.6, coneInPinFrame.getMaxZ(), 1e-6);
		assertEquals(volume(pinWorld) / 2, volume(coneWorld.intersect(pinWorld)), 1e-3);
		CSG socket = coneWorld.difference(pinWorld);
		assertEquals(volume(coneWorld) - volume(pinWorld) / 2, volume(socket), 1e-3);
		assertEquals(0, volume(socket.intersect(pinWorld)), 1e-5);
	}

	@Test
	void anUnregisteredFiducialIsAlreadyACenterPlane() {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		TransformNR center = TransformFactory.csgToNR(new Transform().translate(20, 30, 80).rotY(43));
		when(limb.getCurrentTaskSpaceTransform()).thenReturn(center);
		CSG rawPin = new Cylinder(3.2, 3.2, 15.2, 24).toCSG();
		CalibrationStandPinPlacement placement = CalibrationStandPinPlacement.forLimb(limb, rawPin);
		assertPose(center, placement.getCenterPose());
		assertPose(center.times(new TransformNR(0, 0, -7.6)), placement.getRawPinPose());
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		Transform a = TransformFactory.nrToCSG(expected), b = TransformFactory.nrToCSG(actual);
		for (Vector3d point : Arrays.asList(new Vector3d(0, 0, 0), new Vector3d(1, 0, 0), new Vector3d(0, 1, 0),
				new Vector3d(0, 0, 1)))
			assertEquals(0, point.transformed(a).minus(point.transformed(b)).magnitude(), 1e-8);
	}

	private static double volume(CSG shape) {
		double[] vertices = shape.getVertices();
		long[] triangles = shape.getTriangles();
		double sum = 0;
		for (int i = 0; i < triangles.length; i += 3) {
			int a = (int) triangles[i] * 3, b = (int) triangles[i + 1] * 3, c = (int) triangles[i + 2] * 3;
			sum += vertices[a] * (vertices[b + 1] * vertices[c + 2] - vertices[b + 2] * vertices[c + 1])
					+ vertices[a + 1] * (vertices[b + 2] * vertices[c] - vertices[b] * vertices[c + 2])
					+ vertices[a + 2] * (vertices[b] * vertices[c + 1] - vertices[b + 1] * vertices[c]);
		}
		return Math.abs(sum / 6);
	}
}
