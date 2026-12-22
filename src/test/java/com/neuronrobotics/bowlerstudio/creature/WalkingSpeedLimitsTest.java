package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class WalkingSpeedLimitsTest {
	@Test
	void fullStickAndHalfStickScaleBothTranslationAxesAndNormalizeDiagonals() {
		MobileBase base = new MobileBase();
		for (double speed : new double[]{.01, .1, .7}) {
			for (double axis : new double[]{-1, -.5, 0, .5, 1}) {
				TransformNR forward = WalkingSpeedLimits.driveDelta(base, axis, 0, 0, .032, speed);
				TransformNR strafe = WalkingSpeedLimits.driveDelta(base, 0, axis, 0, .032, speed);
				assertEquals(axis * speed * 1000 * .032, forward.getX(), 1e-9);
				assertEquals(axis * speed * 1000 * .032, strafe.getY(), 1e-9);
			}
			TransformNR diagonal = WalkingSpeedLimits.driveDelta(base, 1, -1, 1, .032, speed);
			assertEquals(speed * 1000 * .032, Math.hypot(diagonal.getX(), diagonal.getY()), 1e-9);
			assertEquals(-diagonal.getX(), diagonal.getY(), 1e-9);
			assertEquals(0, diagonal.getRotation().getRotationAzimuthDegrees(), 1e-9);
		}
	}

	@Test
	void customHomesUseBaseFrameAndFarthestLegNotArmsOrAttachmentLocations() {
		MobileBase base = new MobileBase();
		base.setRobotToFiducialTransform(new TransformNR(1000, -800, 90, new RotationNR(15, 38, -7)));
		base.setFiducialToGlobalTransform(new TransformNR(-400, 600, 80, new RotationNR(8, -22, 12)));
		DHParameterKinematics near = mock(DHParameterKinematics.class);
		DHParameterKinematics far = mock(DHParameterKinematics.class);
		base.getLegs().add(near);
		base.getLegs().add(far);
		base.setHomeProvider(leg -> base
				.forwardOffset(leg == near ? new TransformNR(30, 40, 900) : new TransformNR(-120, 160, -500)));
		assertEquals(.2, WalkingSpeedLimits.supportRadiusMeters(base), 1e-9);
		TransformNR delta = WalkingSpeedLimits.driveDelta(base, 1, 1, -.5, .032, .1);
		assertEquals(Math.toDegrees(-.5 * .1 / .2 * .032), delta.getRotation().getRotationAzimuthDegrees(), 1e-9);
		assertEquals(3.2, Math.hypot(delta.getX(), delta.getY()), 1e-9);
		verify(near, never()).calcHome();
		verify(far, never()).calcHome();
	}

	@Test
	void smallDiagonalsRemainProportionalAndOutOfRangeAxesAreCapped() {
		MobileBase base = new MobileBase();
		base.getLegs().add(mock(DHParameterKinematics.class));
		base.setHomeProvider(leg -> new TransformNR(100, 0, 0));
		TransformNR small = WalkingSpeedLimits.driveDelta(base, .3, -.4, 0, .032, .1);
		assertEquals(.96, small.getX(), 1e-9);
		assertEquals(-1.28, small.getY(), 1e-9);
		TransformNR capped = WalkingSpeedLimits.driveDelta(base, 2, -3, -4, .032, .1);
		assertEquals(3.2, Math.hypot(capped.getX(), capped.getY()), 1e-9);
		assertEquals(Math.toDegrees(-.032), capped.getRotation().getRotationAzimuthDegrees(), 1e-9);
		TransformNR zero = WalkingSpeedLimits.driveDelta(base, 1, 1, 1, 0, .1);
		assertEquals(0, zero.getX(), 1e-9);
		assertEquals(0, zero.getRotation().getRotationAzimuthDegrees(), 1e-9);
	}

	@Test
	void zeroRadiusDisablesOnlyRotationAndInvalidSpeedsAreRejected() {
		MobileBase base = new MobileBase();
		base.getLegs().add(mock(DHParameterKinematics.class));
		base.setHomeProvider(leg -> new TransformNR(0, 0, 100));
		TransformNR delta = WalkingSpeedLimits.driveDelta(base, 1, 0, 1, .032, .1);
		assertEquals(3.2, delta.getX(), 1e-9);
		assertEquals(0, delta.getRotation().getRotationAzimuthDegrees(), 1e-9);
		for (double speed : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			assertThrows(IllegalArgumentException.class, () -> WalkingSpeedLimits.validateMetersPerSecond(speed));
		}
		assertThrows(IllegalArgumentException.class,
				() -> WalkingSpeedLimits.driveDelta(base, Double.NaN, 0, 0, .032, .1));
		assertThrows(IllegalArgumentException.class, () -> WalkingSpeedLimits.driveDelta(base, 0, 0, 0, -1, .1));
	}

	@Test
	void conversionRejectsUnrepresentableCommandsWithoutAvoidableIntermediateOverflow() {
		MobileBase base = new MobileBase();
		assertThrows(IllegalArgumentException.class,
				() -> WalkingSpeedLimits.driveDelta(base, 1, 0, 0, .032, Double.MAX_VALUE));
		TransformNR finite = WalkingSpeedLimits.driveDelta(base, 1, 0, 0, 1e-307, 1e307);
		assertEquals(1000, finite.getX(), 1e-9);
	}
}
