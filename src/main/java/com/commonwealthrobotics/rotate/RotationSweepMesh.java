package com.commonwealthrobotics.rotate;

import javafx.scene.DepthTest;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

/** A planar rotation sweep using the 3D rendering path. */
final class RotationSweepMesh extends MeshView {
	private final TriangleMesh mesh = new TriangleMesh();
	private double radiusX;
	private double radiusY;
	private double startAngle;
	private double length;

	RotationSweepMesh() {
		setMesh(mesh);
		mesh.getTexCoords().setAll(0, 0);
		PhongMaterial material = new PhongMaterial(new Color(0, 0, 0, 0.5));
		javafx.scene.image.WritableImage blue = new javafx.scene.image.WritableImage(1, 1);
		blue.getPixelWriter().setColor(0, 0, Color.BLUE);
		material.setSelfIlluminationMap(blue);
		material.setSpecularColor(Color.BLACK);
		setMaterial(material);
		setCullFace(CullFace.NONE);
		setDepthTest(DepthTest.DISABLE);
		setMouseTransparent(true);
	}

	void setRadiusX(double radius) {
		radiusX = radius;
		rebuild();
	}

	void setRadiusY(double radius) {
		radiusY = radius;
		rebuild();
	}

	void setStartAngle(double angle) {
		startAngle = angle;
		rebuild();
	}

	void setLength(double angle) {
		length = angle;
		rebuild();
	}

	private void rebuild() {
		// At most one degree per segment; preserve the exact sweep endpoints
		int segments = (int) Math.ceil(Math.abs(length));
		if (segments == 0 || radiusX == 0 || radiusY == 0) {
			mesh.getFaces().clear();
			mesh.getPoints().clear();
			return;
		}
		float[] points = new float[(segments + 2) * 3];
		int[] faces = new int[segments * 6];
		for (int i = 0; i <= segments; i++) {
			double angle = Math.toRadians(startAngle + length * i / segments);
			points[(i + 1) * 3] = (float) (radiusX * Math.cos(angle));
			points[(i + 1) * 3 + 1] = (float) (-radiusY * Math.sin(angle));
			if (i < segments) {
				faces[i * 6 + 2] = i + 1;
				faces[i * 6 + 4] = i + 2;
			}
		}
		mesh.getPoints().setAll(points);
		mesh.getFaces().setAll(faces);
	}
}
