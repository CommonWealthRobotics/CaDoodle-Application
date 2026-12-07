package com.commonwealthrobotics.controls.bezier;

import javafx.event.EventHandler;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;

/**
 * A handle mesh painted in its resting colour, switching to the shared highlight
 * colour while the pointer is over it.
 */
final class BezierHoverMesh {
	static final Color HIGHLIGHT_COLOR = Color.RED;
	private final MeshView mesh;
	private final PhongMaterial material;
	private final Color restingColor;
	private final EventHandler<MouseEvent> entered = event -> highlight(true);
	private final EventHandler<MouseEvent> exited = event -> highlight(false);

	BezierHoverMesh(MeshView mesh, Color restingColor) {
		this.mesh = mesh;
		this.restingColor = restingColor;
		material = new PhongMaterial(restingColor);
		mesh.setMaterial(material);
		mesh.addEventFilter(MouseEvent.MOUSE_ENTERED, entered);
		mesh.addEventFilter(MouseEvent.MOUSE_EXITED, exited);
	}

	MeshView mesh() {
		return mesh;
	}

	void setVisible(boolean visible) {
		mesh.setVisible(visible);
		if (!visible)
			highlight(false);
	}

	void dispose() {
		mesh.removeEventFilter(MouseEvent.MOUSE_ENTERED, entered);
		mesh.removeEventFilter(MouseEvent.MOUSE_EXITED, exited);
	}

	private void highlight(boolean value) {
		material.setDiffuseColor(value ? HIGHLIGHT_COLOR : restingColor);
	}
}
