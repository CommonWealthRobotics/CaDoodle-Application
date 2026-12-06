package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class BezierLoftDiagnosticsTest {
	@Test
	void poseIncludesFullPrecisionTranslationAndOrientation() {
		TransformNR pose = new TransformNR(12.34567890123456, -23.45678901234567, 34.56789012345678,
				new RotationNR(30, 45, 60));
		double[][] expected = pose.getMatrixTransform().getArray();
		double[][] logged = new Gson().fromJson(BezierLoftDiagnostics.pose(pose), double[][].class);
		assertEquals(4, logged.length);
		for (int i = 0; i < expected.length; i++)
			assertArrayEquals(expected[i], logged[i], 0.0);
		assertEquals(12.34567890123456, logged[0][3], 0.0);
		assertEquals(-23.45678901234567, logged[1][3], 0.0);
		assertEquals(34.56789012345678, logged[2][3], 0.0);
	}
}
