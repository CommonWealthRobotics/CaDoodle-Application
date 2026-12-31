package com.commonwealthrobotics;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;

/** Independent hover node sharing cached mesh data; never registers an editable model object. */
final class TimelinePreview {
	private TimelinePreview() {
	}

	static MeshView create(CSG shape) {
		MeshView source = shape.getMesh();
		MeshView preview = new MeshView(source.getMesh());
		Color color = shape.getColor();
		preview.setMaterial(new PhongMaterial(Color.color(color.getRed(), color.getGreen(), color.getBlue(), 0.4)));
		preview.getTransforms().add(new Affine(source.getLocalToParentTransform()));
		preview.setCullFace(source.getCullFace());
		preview.setDrawMode(source.getDrawMode());
		preview.setMouseTransparent(true);
		return preview;
	}
}
