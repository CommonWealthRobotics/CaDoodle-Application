package com.commonwealthrobotics.controls.bezier;

import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;

/** A mesh that shows the highlight colour while hovered and clears it when hidden. */
final class BezierHoverMesh {
	static final Color HIGHLIGHT_COLOR = Color.RED;
	private final MeshView mesh;
	private final PhongMaterial material;
	private final Color restingColor;
	private boolean hovering;

	BezierHoverMesh(MeshView mesh, Color restingColor) {
		this.mesh = mesh;
		this.restingColor = restingColor;
		material = new PhongMaterial(restingColor);
		mesh.setMaterial(material);
		mesh.addEventFilter(MouseEvent.MOUSE_ENTERED, event -> setHovering(true));
		mesh.addEventFilter(MouseEvent.MOUSE_EXITED, event -> setHovering(false));
	}

	MeshView mesh() {
		return mesh;
	}

	void setVisible(boolean visible) {
		mesh.setVisible(visible);
		if (!visible)
			setHovering(false);
	}

	private void setHovering(boolean value) {
		hovering = value;
		material.setDiffuseColor(hovering ? HIGHLIGHT_COLOR : restingColor);
	}
}
