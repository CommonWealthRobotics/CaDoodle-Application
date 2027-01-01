package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import javafx.geometry.Point3D;

class DampedCameraPositionTest {
	@Test
	void constantTargetIsIndependentOfFrameSubdivisionIncludingRetainedVelocity() {
		Point3D initial = new Point3D(12, -35, 67);
		Point3D target = new Point3D(-80, 140, -25);
		for (int frames : new int[]{1, 2, 30, 60, 144, 1000}) {
			DampedCameraPosition single = new DampedCameraPosition(initial);
			DampedCameraPosition divided = new DampedCameraPosition(initial);
			single.advance(Point3D.ZERO, 0.13);
			divided.advance(Point3D.ZERO, 0.13);
			Point3D expected = single.advance(target, 0.7);
			Point3D actual = initial;
			for (int i = 0; i < frames; i++)
				actual = divided.advance(target, 0.7 / frames);
			assertPoint(expected, actual, 1e-10);
			assertPoint(single.advance(initial, 0.2), divided.advance(initial, 0.2), 1e-10);
		}
	}

	@Test
	void approachesConstantTargetMonotonicallyWithoutOvershootFromRest() {
		Point3D initial = new Point3D(10, 40, -20);
		Point3D target = new Point3D(110, -60, 80);
		DampedCameraPosition spring = new DampedCameraPosition(initial);
		Point3D previous = initial;
		for (int i = 0; i < 1200; i++) {
			Point3D current = spring.advance(target, 1.0 / 120);
			assertTrue(current.getX() >= previous.getX() && current.getX() <= target.getX());
			assertTrue(current.getY() <= previous.getY() && current.getY() >= target.getY());
			assertTrue(current.getZ() >= previous.getZ() && current.getZ() <= target.getZ());
			previous = current;
		}
		assertPoint(target, previous, 1e-10);
	}

	@Test
	void followsConstantVelocityWithBoundedSteadyLag() {
		double dt = 1.0 / 120;
		Point3D speed = new Point3D(20, -30, 10);
		DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
		Point3D previous = Point3D.ZERO;
		for (int frame = 1; frame <= 2400; frame++) {
			Point3D target = speed.multiply(frame * dt);
			Point3D current = spring.advance(target, dt);
			if (frame > 1200) {
				Point3D lag = target.subtract(current);
				assertEquals(speed.getX() * DampedCameraPosition.HORIZONTAL_SMOOTH_TIME_SECONDS, lag.getX(),
						Math.abs(speed.getX()) * dt);
				assertEquals(speed.getY() * DampedCameraPosition.HORIZONTAL_SMOOTH_TIME_SECONDS, lag.getY(),
						Math.abs(speed.getY()) * dt);
				assertEquals(speed.getZ() * DampedCameraPosition.VERTICAL_SMOOTH_TIME_SECONDS, lag.getZ(),
						Math.abs(speed.getZ()) * dt);
				assertPoint(speed, current.subtract(previous).multiply(1 / dt), 1e-8);
			}
			previous = current;
		}
	}

	@Test
	void attenuatesThreeHertzJitterAndDampsVerticalMotionMoreStrongly() {
		DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
		double horizontalSquares = 0;
		double verticalSquares = 0;
		int measuredFrames = 1200;
		for (int frame = 1; frame <= 2 * measuredFrames; frame++) {
			double jitter = 10 * Math.sin(2 * Math.PI * 3 * frame / 120);
			Point3D current = spring.advance(new Point3D(jitter, jitter, jitter), 1.0 / 120);
			assertEquals(current.getX(), current.getY(), 1e-12);
			if (frame > measuredFrames) {
				horizontalSquares += current.getX() * current.getX();
				verticalSquares += current.getZ() * current.getZ();
			}
		}
		double horizontalRms = Math.sqrt(horizontalSquares / measuredFrames);
		double verticalRms = Math.sqrt(verticalSquares / measuredFrames);
		assertTrue(horizontalRms < 1, "Horizontal RMS: " + horizontalRms);
		assertTrue(verticalRms < 0.5, "Vertical RMS: " + verticalRms);
		assertTrue(verticalRms < horizontalRms);
	}

	@Test
	void verticalStepResponseIsSlowerThanHorizontal() {
		DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
		Point3D current = spring.advance(new Point3D(100, 100, 100), 0.2);
		assertTrue(current.getZ() > 0);
		assertTrue(current.getZ() < current.getX());
		assertEquals(current.getX(), current.getY(), 1e-12);
	}

	@Test
	void targetJumpPreservesVelocityContinuity() {
		DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
		Point3D target = new Point3D(30, -20, 40);
		double dt = 1e-7;
		Point3D before = spring.advance(target, 0.2);
		Point3D atJump = spring.advance(target, dt);
		Point3D after = spring.advance(new Point3D(-100, 90, -80), dt);
		Point3D velocityBefore = atJump.subtract(before).multiply(1 / dt);
		Point3D velocityAfter = after.subtract(atJump).multiply(1 / dt);
		assertTrue(velocityBefore.magnitude() > 1);
		assertPoint(velocityBefore, velocityAfter, 0.001);
	}

	@Test
	void frameSpikesRemainStableAndConvergeWithoutTimestepClamping() {
		Point3D target = new Point3D(100, -200, 300);
		for (double spike : new double[]{0.5, 2, 10, 1000, Double.MAX_VALUE}) {
			DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
			spring.advance(target, 0.1);
			Point3D current = spring.advance(target, spike);
			assertTrue(Double.isFinite(current.getX()));
			assertTrue(Double.isFinite(current.getY()));
			assertTrue(Double.isFinite(current.getZ()));
			assertTrue(current.getX() >= 0 && current.getX() <= target.getX());
			assertTrue(current.getY() <= 0 && current.getY() >= target.getY());
			assertTrue(current.getZ() >= 0 && current.getZ() <= target.getZ());
			if (spike >= 10)
				assertPoint(target, current, 1e-10);
			assertPoint(target, spring.advance(target, 10), 1e-10);
		}
	}

	@Test
	void freshInstanceStartsAtItsInitialPositionWithZeroVelocity() {
		DampedCameraPosition old = new DampedCameraPosition(Point3D.ZERO);
		Point3D current = old.advance(new Point3D(100, -50, 30), 0.15);
		DampedCameraPosition fresh = new DampedCameraPosition(current);
		assertPoint(current, fresh.advance(current, 1), 0);
		assertTrue(old.advance(current, 0.1).distance(current) > 1);
	}

	@Test
	void zeroElapsedTimeAndRejectedElapsedTimesLeavePositionAndVelocityUntouched() {
		Point3D target = new Point3D(100, -50, 30);
		DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
		DampedCameraPosition reference = new DampedCameraPosition(Point3D.ZERO);
		Point3D current = spring.advance(target, 0.2);
		reference.advance(target, 0.2);
		assertPoint(current, spring.advance(Point3D.ZERO, 0), 0);
		assertPoint(current, spring.advance(Point3D.ZERO, -0.0), 0);
		for (double invalid : new double[]{-1, -Double.MIN_VALUE, Double.NaN, Double.POSITIVE_INFINITY,
				Double.NEGATIVE_INFINITY}) {
			assertThrows(IllegalArgumentException.class, () -> spring.advance(Point3D.ZERO, invalid));
		}
		assertPoint(reference.advance(target, 0.1), spring.advance(target, 0.1), 0);
	}

	@Test
	void requiresInitialAndTargetPositions() {
		assertThrows(NullPointerException.class, () -> new DampedCameraPosition(null));
		DampedCameraPosition spring = new DampedCameraPosition(Point3D.ZERO);
		assertThrows(NullPointerException.class, () -> spring.advance(null, 0.1));
	}

	private static void assertPoint(Point3D expected, Point3D actual, double tolerance) {
		assertEquals(expected.getX(), actual.getX(), tolerance);
		assertEquals(expected.getY(), actual.getY(), tolerance);
		assertEquals(expected.getZ(), actual.getZ(), tolerance);
	}
}
