package com.neuronrobotics.bowlerstudio.creature;

import eu.mihosoft.vrl.v3d.CSG;

final class RobotMeshVolume {
	private RobotMeshVolume() {
	}

	static double volume(CSG geometry) {
		double[] vertices = geometry.getVertices();
		long[] triangles = geometry.getTriangles();
		double sixTimesVolume = 0;
		for (int i = 0; i < triangles.length; i += 3) {
			int a = (int) triangles[i] * 3;
			int b = (int) triangles[i + 1] * 3;
			int c = (int) triangles[i + 2] * 3;
			sixTimesVolume += vertices[a] * (vertices[b + 1] * vertices[c + 2] - vertices[b + 2] * vertices[c + 1])
					+ vertices[a + 1] * (vertices[b + 2] * vertices[c] - vertices[b] * vertices[c + 2])
					+ vertices[a + 2] * (vertices[b] * vertices[c + 1] - vertices[b + 1] * vertices[c]);
		}
		return Math.abs(sixTimesVolume) / 6;
	}
}
