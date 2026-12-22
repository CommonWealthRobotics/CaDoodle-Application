package com.commonwealthrobotics.controls;

import java.util.Objects;
import java.util.Optional;

import javafx.geometry.Point3D;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;

/** Read-only focus picking for meshes directly displayed in the engine's world-space user group. */
final class DisplayedMeshFocus {
	private DisplayedMeshFocus() {
	}

	/** Call on JavaFX; include display transforms without snapping or updating a workplane. */
	static Optional<Point3D> worldPoint(MeshView display, PickResult pick) {
		Objects.requireNonNull(display, "display");
		if (pick == null || pick.getIntersectedNode() != display || !finite(pick.getIntersectedPoint()))
			return Optional.empty();
		Point3D world = display.localToParent(pick.getIntersectedPoint());
		return finite(world) ? Optional.of(world) : Optional.empty();
	}

	private static boolean finite(Point3D point) {
		return point != null && Double.isFinite(point.getX()) && Double.isFinite(point.getY())
				&& Double.isFinite(point.getZ());
	}
}
