package com.commonwealthrobotics.controls;

import java.util.Arrays;

import javafx.scene.Node;
import javafx.scene.transform.Transform;

/** Places controller geometry previews in world space without changing other modes. */
final class ControllerMovePreview {
	private ControllerMovePreview() {
	}

	static void attach(Node node, Transform viewRotation, Transform selection, boolean controllerMove) {
		if (controllerMove)
			node.getTransforms().addAll(0, Arrays.asList(viewRotation, selection));
		else
			node.getTransforms().addAll(viewRotation, selection);
	}
}
