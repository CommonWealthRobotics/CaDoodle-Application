package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.util.ArrayList;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class GroovyWalkingSpeedCapabilityTest {
	@Test
	void hostCapabilityScalesPartialInputAndSurvivesReset() {
		MobileBase base = mock(MobileBase.class);
		when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
		try (ControllerMapping mapping = load("mappingControl.groovy", base)) {
			assertTrue(mapping.supportsWalkingSpeedOverride());
			mapping.setWalkingSpeedMetersPerSecond(.25);
			mapping.onEvent("r-joy-up-down", -.5f);
			mapping.run();
			assertThrows(IllegalArgumentException.class, () -> mapping.setWalkingSpeedMetersPerSecond(Double.NaN));
			mapping.reset();
			mapping.onEvent("r-joy-up-down", .5f);
			mapping.run();
			ArgumentCaptor<TransformNR> commands = ArgumentCaptor.forClass(TransformNR.class);
			verify(base, times(2)).DriveArc(commands.capture(), eq(.032));
			assertEquals(4, commands.getAllValues().get(0).getX(), 1e-9);
			assertEquals(-4, commands.getAllValues().get(1).getX(), 1e-9);
		}
		verify(base, never()).connect();
	}

	@Test
	void legacyMappingRemainsUsableAndExplicitlyReportsNoCapability() {
		MobileBase base = mock(MobileBase.class);
		try (ControllerMapping mapping = load("mappingControl-legacy.groovy", base)) {
			assertFalse(mapping.supportsWalkingSpeedOverride());
			assertThrows(UnsupportedOperationException.class, () -> mapping.setWalkingSpeedMetersPerSecond(.1));
			mapping.onEvent("r-joy-up-down", -.5f);
			mapping.run();
			ArgumentCaptor<TransformNR> command = ArgumentCaptor.forClass(TransformNR.class);
			verify(base).DriveArc(command.capture(), eq(.032));
			assertEquals(3.2, command.getValue().getX(), 1e-9);
		}
	}

	@Test
	void closedMappingCannotReceiveAnOverride() {
		MobileBase base = mock(MobileBase.class);
		ControllerMapping mapping = load("mappingControl.groovy", base);
		mapping.close();
		assertFalse(mapping.supportsWalkingSpeedOverride());
		assertThrows(IllegalStateException.class, () -> mapping.setWalkingSpeedMetersPerSecond(.2));
		verify(base, never()).DriveArc(any(TransformNR.class), anyDouble());
	}

	private static ControllerMapping load(String fixture, MobileBase base) {
		return GroovyControllerMapping.load(new File("src/test/resources/robot-controller", fixture), base,
				mock(CSGDatabaseInstance.class));
	}
}
