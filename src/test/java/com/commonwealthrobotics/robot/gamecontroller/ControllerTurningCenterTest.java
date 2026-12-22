package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import groovy.lang.GroovyShell;
import groovy.lang.Script;

class ControllerTurningCenterTest {
	@Test
	void driveTurnsAroundPoseCenterWithoutRotatingJoystickAxes() throws Exception {
		for (double direction : new double[]{-1, 1}) {
			for (boolean translate : new boolean[]{false, true}) {
				MobileBase base = mock(MobileBase.class);
				DHParameterKinematics left = mock(DHParameterKinematics.class);
				DHParameterKinematics right = mock(DHParameterKinematics.class);
				when(left.getRobotToFiducialTransform()).thenReturn(new TransformNR(80, 20, 10));
				when(right.getRobotToFiducialTransform()).thenReturn(new TransformNR(40, -60, 30));
				when(base.getAllDHChains()).thenReturn(new ArrayList<>(Arrays.asList(left, right)));
				when(base.getLegs()).thenReturn(new ArrayList<>(Arrays.asList(left)));
				when(left.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR(200, 0, 0));
				TransformNR home = new TransformNR(200, 0, 0);
				when(base.calcHome(left)).thenReturn(home);
				when(base.inverseOffset(home)).thenReturn(home);
				TransformNR body = new TransformNR(35, -15, 50, new RotationNR(0, 30, 0));
				when(base.getRobotToFiducialTransform()).thenReturn(body);
				when(base.getFiducialToGlobalTransform())
						.thenReturn(new TransformNR(300, 120, 70, new RotationNR(0, 65, 0)));
				when(base.getIMUFromCentroid()).thenReturn(new TransformNR(-500, 400, 200, new RotationNR(10, 45, 20)));
				Script script = new GroovyShell()
						.parse(new File("src/test/resources/robot-controller/launch-speed.groovy"));
				Object mapping = script.invokeMethod("createControllerMapping", new Object[]{base});
				IGameControlEvent input = (IGameControlEvent) mapping;
				input.onEvent("y-mode", 1);
				((Runnable) mapping).run();
				ArgumentCaptor<TransformNR> pivot = ArgumentCaptor.forClass(TransformNR.class);
				verify(base).pose(any(TransformNR.class), pivot.capture(), any(HashMap.class));
				TransformNR expectedCenter = body.times(new TransformNR(60, -20, 20));
				assertPosition(expectedCenter, pivot.getValue());
				input.onEvent("x-mode", 1);
				input.onEvent("r-joy-left-right", (float) -direction);
				if (translate) {
					input.onEvent("r-joy-up-down", -.6f);
					input.onEvent("l-joy-left-right", -.8f);
				}
				((Runnable) mapping).run();
				ArgumentCaptor<TransformNR> command = ArgumentCaptor.forClass(TransformNR.class);
				verify(base).DriveArc(command.capture(), eq(.032));
				TransformNR movedCenter = command.getValue()
						.times(new TransformNR(expectedCenter.getX(), expectedCenter.getY(), expectedCenter.getZ()));
				assertEquals(expectedCenter.getX() + (translate ? 1.92 : 0), movedCenter.getX(), 1e-6);
				assertEquals(expectedCenter.getY() + (translate ? 2.56 : 0), movedCenter.getY(), 1e-6);
				assertEquals(expectedCenter.getZ(), movedCenter.getZ(), 1e-9);
				assertEquals(Math.toDegrees(direction * .1 * .032 / .2),
						command.getValue().getRotation().getRotationAzimuthDegrees(), 1e-9);
				assertEquals(0, command.getValue().getRotation().getRotationTiltDegrees(), 1e-9);
				assertEquals(0, command.getValue().getRotation().getRotationElevationDegrees(), 1e-9);
				((AutoCloseable) mapping).close();
			}
		}
	}

	private static void assertPosition(TransformNR expected, TransformNR actual) {
		assertEquals(expected.getX(), actual.getX(), 1e-9);
		assertEquals(expected.getY(), actual.getY(), 1e-9);
		assertEquals(expected.getZ(), actual.getZ(), 1e-9);
	}
}
