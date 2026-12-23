package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import groovy.lang.GroovyObject;
import groovy.lang.GroovyShell;
import groovy.lang.Script;

class DefaultWalkingSpeedProfileTest {
	@Test
	void standaloneFactoryDefaultsToPointOneAndSetterScalesHeldInputImmediately() throws Exception {
		MobileBase base = mock(MobileBase.class);
		when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
		GroovyObject mapping = mapping("launch-speed.groovy", base);
		IGameControlEvent input = (IGameControlEvent) mapping;
		input.onEvent("r-joy-up-down", -1);
		((Runnable) mapping).run();
		mapping.invokeMethod("setWalkingSpeedMetersPerSecond", new Object[]{.25});
		((Runnable) mapping).run();
		ArgumentCaptor<TransformNR> deltas = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(2)).DriveArc(deltas.capture(), eq(.032));
		assertEquals(3.2, deltas.getAllValues().get(0).getX(), 1e-9);
		assertEquals(8, deltas.getAllValues().get(1).getX(), 1e-9);
		for (double invalid : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
			assertThrows(RuntimeException.class,
					() -> mapping.invokeMethod("setWalkingSpeedMetersPerSecond", new Object[]{invalid}));
		}
		input.onEvent("r-joy-up-down", 0);
		((Runnable) mapping).run();
		verify(base).stopDrive();
		((AutoCloseable) mapping).close();
		verify(base, never()).connect();
	}

	@Test
	void independentInstancesHaveIndependentSpeedAndDiagonalAndYawCaps() throws Exception {
		MobileBase base = mock(MobileBase.class);
		DHParameterKinematics leg = mock(DHParameterKinematics.class);
		ArrayList<DHParameterKinematics> legs = new ArrayList<>();
		legs.add(leg);
		when(base.getLegs()).thenReturn(legs);
		when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>());
		when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
		TransformNR home = new TransformNR(120, 160, 0);
		when(base.calcHome(leg)).thenReturn(home);
		when(base.inverseOffset(home)).thenReturn(home);
		GroovyObject first = mapping("launch-speed.groovy", base);
		GroovyObject second = mapping("launch-speed.groovy", base);
		first.invokeMethod("setWalkingSpeedMetersPerSecond", new Object[]{.3});
		for (GroovyObject instance : new GroovyObject[]{first, second}) {
			IGameControlEvent input = (IGameControlEvent) instance;
			input.onEvent("r-joy-up-down", -1);
			input.onEvent("l-joy-left-right", -1);
			input.onEvent("r-joy-left-right", -1);
			((Runnable) instance).run();
		}
		ArgumentCaptor<TransformNR> deltas = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(2)).DriveArc(deltas.capture(), eq(.032));
		for (int i = 0; i < 2; i++) {
			double speed = i == 0 ? .3 : .1;
			TransformNR delta = deltas.getAllValues().get(i);
			assertEquals(speed * 1000 * .032, Math.hypot(delta.getX(), delta.getY()), 1e-9);
			assertEquals(Math.toDegrees(speed / .2 * .032), delta.getRotation().getRotationAzimuthDegrees(), 1e-9);
		}
		((AutoCloseable) first).close();
		((AutoCloseable) second).close();
	}

	@Test
	void speedOverrideLeavesPoseCommandsIdenticalToLegacy() throws Exception {
		TransformNR[] commands = new TransformNR[2];
		String[] fixtures = {"launch.groovy", "launch-speed.groovy"};
		for (int i = 0; i < fixtures.length; i++) {
			MobileBase base = mock(MobileBase.class);
			when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
			when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>());
			when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
			when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR());
			when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
			GroovyObject instance = mapping(fixtures[i], base);
			if (i == 1)
				instance.invokeMethod("setWalkingSpeedMetersPerSecond", new Object[]{.7});
			IGameControlEvent input = (IGameControlEvent) instance;
			input.onEvent("y-mode", 1);
			input.onEvent("r-joy-up-down", -.5f);
			input.onEvent("l-joy-left-right", .7f);
			input.onEvent("r-joy-left-right", -.2f);
			input.onEvent("l-joy-up-down", .9f);
			((Runnable) instance).run();
			ArgumentCaptor<TransformNR> delta = ArgumentCaptor.forClass(TransformNR.class);
			verify(base).pose(delta.capture(), any(TransformNR.class), any(HashMap.class));
			commands[i] = delta.getValue();
			verify(base, never()).DriveArc(any(TransformNR.class), anyDouble());
			((AutoCloseable) instance).close();
		}
		for (int row = 0; row < 4; row++) {
			for (int column = 0; column < 4; column++) {
				assertEquals(commands[0].getMatrixTransform().get(row, column),
						commands[1].getMatrixTransform().get(row, column), 1e-9);
			}
		}
	}

	private GroovyObject mapping(String fixture, MobileBase base) throws Exception {
		Script script = new GroovyShell().parse(new File("src/test/resources/robot-controller", fixture));
		return (GroovyObject) script.invokeMethod("createControllerMapping", new Object[]{base});
	}
}
