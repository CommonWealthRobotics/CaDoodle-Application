package com.commonwealthrobotics.controls;

import com.neuronrobotics.bowlerstudio.BowlerStudio;

import javafx.scene.DepthTest;
import javafx.scene.effect.BlendMode;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Transform;
import javafx.scene.transform.Translate;

final class FootprintMesh extends MeshView {
	private final Translate corner = new Translate();
	private final Scale size = new Scale(100, 100, 1, 0, 0, 0);

	FootprintMesh(Transform... frameTransforms) {
		TriangleMesh mesh = new TriangleMesh();
		mesh.getPoints().setAll(0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0);
		mesh.getTexCoords().setAll(0, 0);
		mesh.getFaces().setAll(0, 0, 1, 0, 2, 0, 0, 0, 2, 0, 3, 0);
		setMesh(mesh);

		PhongMaterial material = new PhongMaterial(new Color(0, 0, 1, 0.25));
		material.setSpecularColor(Color.BLACK);
		setMaterial(material);
		setBlendMode(BlendMode.SRC_OVER);
		setCullFace(CullFace.NONE);
		setDepthTest(DepthTest.DISABLE);
		setMouseTransparent(true);

		// Scale the unit square before positioning its corner in the workplane
		getTransforms().addAll(frameTransforms);
		getTransforms().addAll(corner, size);
	}

	void setFootprint(double x1, double y1, double x2, double y2) {
		BowlerStudio.runLater(() -> {
			corner.setX(Math.min(x1, x2));
			corner.setY(Math.min(y1, y2));
			size.setX(Math.abs(x2 - x1));
			size.setY(Math.abs(y2 - y1));
		});
	}
}
