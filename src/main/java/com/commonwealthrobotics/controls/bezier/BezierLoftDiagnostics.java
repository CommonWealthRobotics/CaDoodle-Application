package com.commonwealthrobotics.controls.bezier;

import java.util.Arrays;

import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

/** Click diagnostics shared by the picker and its workplane event handler. */
public final class BezierLoftDiagnostics {
	private BezierLoftDiagnostics() {
	}

	public static void log(String message) {
		System.out.println("[BezierLoft pick] time=" + java.time.Instant.now() + " thread="
				+ Thread.currentThread().getName() + " " + message);
	}

	public static String pose(TransformNR pose) {
		return Arrays.deepToString(pose.getMatrixTransform().getArray());
	}

	public static String identity(Object object) {
		return object == null
				? "<none>"
				: object.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(object));
	}
}
