package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.bowlerstudio.creature.JogThread;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class ControllerDriveWindowTest {
	@ParameterizedTest
	@ValueSource(floats = {-1f, -.25f, .25f, 1f})
	void heldInputUsesBowlerJogWindowWithCorrectLinearAndAngularVelocities(float value) {
		MobileBase base = mock(MobileBase.class);
		try (ControllerMapping mapping = GroovyControllerMapping.load(
				new File("src/test/resources/robot-controller/mappingControl-legacy.groovy"), base,
				mock(CSGDatabaseInstance.class))) {
			mapping.onEvent("r-joy-up-down", value);
			mapping.onEvent("l-joy-left-right", value);
			mapping.onEvent("r-joy-left-right", value);
			mapping.run();
			mapping.run();
			ArgumentCaptor<TransformNR> commands = ArgumentCaptor.forClass(TransformNR.class);
			ArgumentCaptor<Double> durations = ArgumentCaptor.forClass(Double.class);
			verify(base, times(2)).DriveArc(commands.capture(), durations.capture());
			for (int i = 0; i < 2; i++) {
				double seconds = durations.getAllValues().get(i);
				TransformNR command = commands.getAllValues().get(i);
				assertEquals(JogThread.getToseconds(), seconds, 1e-12);
				assertEquals(-200 * value, command.getX() / seconds, 1e-8);
				assertEquals(-100 * value, command.getY() / seconds, 1e-8);
				assertEquals(-100 * value, command.getRotation().getRotationAzimuthDegrees() / seconds, 1e-8);
				assertEquals(0, command.getZ(), 1e-8);
				assertEquals(0, command.getRotation().getRotationTiltDegrees(), 1e-8);
				assertEquals(0, command.getRotation().getRotationElevationDegrees(), 1e-8);
			}
			mapping.onEvent("r-joy-up-down", 0);
			mapping.onEvent("l-joy-left-right", 0);
			mapping.onEvent("r-joy-left-right", 0);
			mapping.run();
			verify(base).stopDrive();
			verify(base, times(2)).DriveArc(any(TransformNR.class), anyDouble());
			assertFalse(mapping.isMoving());
		}
	}
}
