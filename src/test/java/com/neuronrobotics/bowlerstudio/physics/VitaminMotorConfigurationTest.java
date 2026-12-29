package com.neuronrobotics.bowlerstudio.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class VitaminMotorConfigurationTest {
	@Test
	void legacyConfigurationPreservesDefaults() {
		VitaminMotorConfiguration motor = new VitaminMotorConfiguration(new HashMap<>());
		assertEquals(660, motor.gearRatio(), 0);
		assertEquals(0.000006, motor.positionGain(), 0);
		assertEquals(0.0980665 * 3.5 / 660, motor.actuatorForceLimit(), 1e-15);
		assertEquals(1e-8, motor.damping(), 0);
		assertEquals(1320, motor.controlTarget(2, -1), 0);
	}

	@Test
	void ratingsAreOutputShaftValuesAndAcceptNumericStrings() {
		Map<String, Object> values = values("100", "2.5", "5");
		VitaminMotorConfiguration motor = new VitaminMotorConfiguration(values);
		assertEquals(100, motor.gearRatio(), 0);
		assertEquals(2.5, motor.actuatorForceLimit() * motor.gearRatio(), 1e-12);
		assertEquals(0.00005, motor.damping(), 1e-15);
		assertEquals(0, motor.controlTarget(0, 0), 0);
	}

	@Test
	void invalidMeasurementsFallbackIndependently() {
		for (Object invalid : new Object[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, "bad", "", true}) {
			VitaminMotorConfiguration badGear = new VitaminMotorConfiguration(values(invalid, 2.5, 5));
			assertEquals(660, badGear.gearRatio(), 0);
			assertEquals(2.5 / 660, badGear.actuatorForceLimit(), 1e-15);
			VitaminMotorConfiguration badTorque = new VitaminMotorConfiguration(values(100, invalid, 5));
			assertEquals(0.0980665 * 3.5 / 100, badTorque.actuatorForceLimit(), 1e-15);
			VitaminMotorConfiguration badSpeed = new VitaminMotorConfiguration(values(100, 2.5, invalid));
			assertEquals(1e-8, badSpeed.damping(), 0);
			assertEquals(10000, badSpeed.controlTarget(100, 0), 0);
		}
	}

	@Test
	void explicitControllerGainsOverrideDerivedDefaults() {
		Map<String, Object> configuration = values(100, 2.5, 5);
		configuration.put("Kp", "0.000012");
		configuration.put("Kv", 0.002);
		VitaminMotorConfiguration motor = new VitaminMotorConfiguration(configuration);
		assertEquals(0.000012, motor.positionGain(), 0);
		assertEquals(0.002, motor.damping(), 0);
		assertEquals(2.5, outputTorque(motor, 1e9, 0), 1e-10);
		assertEquals(-2.5, outputTorque(motor, -1e9, 0), 1e-10);
	}

	@Test
	void invalidControllerGainsRetainIndependentDefaults() {
		for (Object invalid : new Object[]{-1, Double.NaN, Double.POSITIVE_INFINITY, "bad", "", true}) {
			Map<String, Object> configuration = values(100, 2.5, 5);
			configuration.put("Kp", invalid);
			configuration.put("Kv", invalid);
			VitaminMotorConfiguration motor = new VitaminMotorConfiguration(configuration);
			assertEquals(0.000006, motor.positionGain(), 0);
			assertEquals(0.00005, motor.damping(), 1e-15);
		}
	}

	@Test
	void explicitZeroVelocityFeedbackIsRespectedButPositionGainMustRemainPositive() {
		Map<String, Object> configuration = values(100, 2.5, 5);
		configuration.put("Kp", 0);
		configuration.put("Kv", "0");
		VitaminMotorConfiguration motor = new VitaminMotorConfiguration(configuration);
		assertEquals(0.000006, motor.positionGain(), 0);
		assertEquals(0, motor.damping(), 0);
		assertEquals(2.5, outputTorque(motor, 1e9, 0), 1e-10);
	}

	@Test
	void changingPositionGainPreservesTheStallTorqueLimit() {
		for (double gain : new double[]{1e-6, 0.000012, 0.0001}) {
			Map<String, Object> configuration = values(660, 0.343, 9.52);
			configuration.put("Kp", gain);
			VitaminMotorConfiguration motor = new VitaminMotorConfiguration(configuration);
			assertEquals(0.343, outputTorque(motor, 1e9, 0), 1e-12);
			assertEquals(-0.343, outputTorque(motor, -1e9, 0), 1e-12);
		}
	}

	@Test
	void torqueSpeedCurveReachesFreeSpeedInBothDirectionsForAnyGear() {
		for (double gear : new double[]{1, 100, 660, 1000}) {
			VitaminMotorConfiguration motor = new VitaminMotorConfiguration(values(gear, 2.5, 5));
			for (double direction : new double[]{-1, 1}) {
				assertEquals(direction * 2.5, outputTorque(motor, direction * 1e9, 0), 1e-9);
				assertEquals(direction * 1.25, outputTorque(motor, direction * 1e9, direction * 2.5), 1e-9);
				assertEquals(0, outputTorque(motor, direction * 1e9, direction * 5), 1e-9);
				assertTrue(direction * outputTorque(motor, direction * 1e9, direction * 6) < 0);
			}
		}
	}

	@Test
	void nearbyTargetsRemainPreciseAndReverseCommandsBrake() {
		VitaminMotorConfiguration motor = new VitaminMotorConfiguration(values(100, 2.5, 5));
		assertEquals(100.01, motor.controlTarget(1.0001, 1), 1e-10);
		assertTrue(outputTorque(motor, -1e9, 5) < 0);
		assertEquals(0, outputTorque(motor, 1, 0), 1e-12);
	}

	private static double outputTorque(VitaminMotorConfiguration motor, double requested, double speed) {
		double actual = 1;
		double force = motor.positionGain() * (motor.controlTarget(requested, actual) - actual * motor.gearRatio())
				- motor.damping() * speed * motor.gearRatio();
		return Math.max(-motor.actuatorForceLimit(), Math.min(motor.actuatorForceLimit(), force)) * motor.gearRatio();
	}

	private static Map<String, Object> values(Object gear, Object torque, Object speed) {
		Map<String, Object> values = new HashMap<>();
		values.put("GearRatio", gear);
		values.put("MaxTorqueNewtonmeters", torque);
		values.put("MaxFreeSpeedRadPerSec", speed);
		return values;
	}
}
