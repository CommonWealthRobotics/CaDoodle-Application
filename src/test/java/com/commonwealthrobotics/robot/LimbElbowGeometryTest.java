package com.commonwealthrobotics.robot;

import static com.commonwealthrobotics.robot.ElbowTestFixture.assertPosition;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class LimbElbowGeometryTest {
	@ParameterizedTest
	@ValueSource(ints = {3, 4, 5})
	void absolutePlanarSamplesKeepTipFixedAndOnlyEditLinksTwoAndThree(int count) throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(count)) {
			double[] joints = new double[count];
			joints[0] = 17;
			joints[1] = -12;
			joints[2] = 21;
			f.limb.setDesiredJointSpaceVector(joints, 0);
			TransformNR tip = f.tip();
			LimbElbowGeometry geometry = LimbElbowGeometry.capture(f.limb).get();
			double[][] original = parameters(f);
			for (double x : new double[]{25, 70, -20, 25}) {
				TransformNR local = new TransformNR(x, -80, 20);
				assertTrue(geometry.preview(geometry.getPlaneToWorld().times(local)));
				assertPosition(tip, f.tip());
				assertPosition(geometry.getPlaneToWorld().times(new TransformNR(x, -80, 0)), geometry.getElbowWorld());
				assertEquals(Math.hypot(x, -80), f.limb.getDhLink(1).getRadius(), 1e-7);
				assertArrayEquals(joints, f.limb.getCurrentJointSpaceTarget(), 1e-9);
				for (int index = 0; index < count; index++) {
					assertEquals(original[index][2], f.limb.getDhLink(index).getAlpha(), 1e-9);
					assertEquals(original[index][3], f.limb.getDhLink(index).getDelta(), 1e-9);
					if (index != 1 && index != 2)
						assertArrayEquals(original[index], parameters(f)[index], 1e-9);
				}
			}
			geometry.restore();
			for (int i = 0; i < count; i++)
				assertArrayEquals(original[i], parameters(f)[i], 1e-9);
			assertPosition(tip, f.tip());
			assertFalse(geometry.isChanged());
		}
	}

	@Test
	void measurementsUseTheTwoDisplayedSegmentsIncludingTheToolTail() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(4)) {
			LimbElbowGeometry geometry = LimbElbowGeometry.capture(f.limb).get();
			assertTrue(geometry.preview(geometry.getPlaneToWorld().times(new TransformNR(40, -70, 0))));
			assertEquals(distance(geometry.getShoulderWorld(), geometry.getElbowWorld()), geometry.getUpperLength(),
					1e-8);
			assertEquals(distance(geometry.getElbowWorld(), geometry.getTipWorld()), geometry.getLowerLength(), 1e-8);
			assertNotEquals(f.limb.getDhLink(2).getRadius(), geometry.getLowerLength(), 1e-6);
		}
	}

	@Test
	void collapsedAndNonfiniteSamplesLeaveLastValidGeometryIntact() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(3)) {
			LimbElbowGeometry geometry = LimbElbowGeometry.capture(f.limb).get();
			assertTrue(geometry.preview(geometry.getPlaneToWorld().times(new TransformNR(40, -70, 0))));
			double[][] valid = parameters(f);
			assertFalse(geometry.preview(geometry.getShoulderWorld()));
			assertFalse(geometry.preview(geometry.getTipWorld()));
			assertThrows(RuntimeException.class, () -> geometry.preview(new TransformNR(Double.NaN, 0, 0)));
			for (int i = 0; i < 3; i++)
				assertArrayEquals(valid[i], parameters(f)[i], 1e-9);
		}
	}

	@Test
	void straightLimbUsesItsElevationPlaneAndAntiparallelAxesAreSupported() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(3)) {
			f.limb.getDhLink(1).setTheta(0);
			f.limb.getDhLink(2).setTheta(0);
			f.limb.getDhLink(1).setAlpha(Math.PI);
			TransformNR tip = f.tip();
			LimbElbowGeometry geometry = LimbElbowGeometry.capture(f.limb).get();
			assertTrue(geometry.preview(geometry.getPlaneToWorld().times(new TransformNR(80, -50, 0))));
			assertPosition(tip, f.tip());
		}
	}

	@Test
	void incompatibleJointGeometryDoesNotOfferAnInaccurateHandle() throws Exception {
		try (ElbowTestFixture shortLimb = new ElbowTestFixture(2); ElbowTestFixture f = new ElbowTestFixture(3)) {
			assertFalse(LimbElbowGeometry.capture(shortLimb.limb).isPresent());
			f.limb.getDhLink(1).setAlpha(Math.PI / 2);
			assertFalse(LimbElbowGeometry.capture(f.limb).isPresent());
			f.limb.getDhLink(1).setAlpha(0);
			f.limb.getDhLink(1).setDelta(15);
			assertFalse(LimbElbowGeometry.capture(f.limb).isPresent());
		}
	}

	@Test
	void radiusAndThetaEditsSurviveRealBackForwardAndJsonReplay() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(3)) {
			TransformNR fixedTip = f.tip();
			double[][] original = parameters(f);
			ModifyLimb first = edit(f, 40, -70);
			double[][] afterFirst = parameters(f);
			edit(f, 65, -100);
			double[][] afterSecond = parameters(f);
			for (int cycle = 0; cycle < 3; cycle++) {
				f.file.back();
				assertState(f, afterFirst, fixedTip);
				f.file.back();
				assertState(f, original, fixedTip);
				f.file.forward();
				assertState(f, afterFirst, fixedTip);
				f.file.forward();
				assertState(f, afterSecond, fixedTip);
			}
			Gson json = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
			ModifyLimb restored = json.fromJson(json.toJson(first), ModifyLimb.class).setLimb(f.limb);
			f.limb.setDesiredJointSpaceVector(restored.applyKinematics(false, new double[3]), 0);
			assertState(f, afterFirst, fixedTip);
			f.limb.setDesiredJointSpaceVector(restored.applyKinematics(true, new double[3]), 0);
			assertState(f, original, fixedTip);
			verify(f.cad, org.mockito.Mockito.atLeast(2)).generateCad(f.file.getCsgDBinstance(), f.limb);
		}
	}

	private ModifyLimb edit(ElbowTestFixture f, double x, double y) {
		ModifyLimb operation = f.begin();
		LimbElbowGeometry geometry = LimbElbowGeometry.capture(f.limb).get();
		assertTrue(geometry.preview(geometry.getPlaneToWorld().times(new TransformNR(x, y, 0))));
		operation.setElbow(geometry.getElbowWorld()).commitCurrentPose();
		f.process(operation);
		return operation;
	}

	private static void assertState(ElbowTestFixture f, double[][] expected, TransformNR tip) {
		for (int i = 0; i < expected.length; i++)
			assertArrayEquals(expected[i], parameters(f)[i], 1e-7);
		assertArrayEquals(new double[expected.length], f.limb.getCurrentJointSpaceTarget(), 1e-9);
		assertPosition(tip, f.tip());
	}

	private static double[][] parameters(ElbowTestFixture f) {
		double[][] result = new double[f.limb.getNumberOfLinks()][4];
		for (int i = 0; i < result.length; i++) {
			DHLink link = f.limb.getDhLink(i);
			result[i] = new double[]{link.getRadius(), link.getTheta(), link.getAlpha(), link.getDelta()};
		}
		return result;
	}

	private static double distance(TransformNR a, TransformNR b) {
		return Math.sqrt(
				Math.pow(a.getX() - b.getX(), 2) + Math.pow(a.getY() - b.getY(), 2) + Math.pow(a.getZ() - b.getZ(), 2));
	}
}
