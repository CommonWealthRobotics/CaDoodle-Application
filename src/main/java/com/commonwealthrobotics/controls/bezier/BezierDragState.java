package com.commonwealthrobotics.controls.bezier;

import java.util.Optional;
import eu.mihosoft.vrl.v3d.Vector3d;

/** Draft transaction; movement never writes the operation. */
final class BezierDragState {
	static final class Points {
		final Vector3d first;
		final Vector3d second;
		Points(Vector3d first, Vector3d second) {
			this.first = copy(first);
			this.second = copy(second);
		}
	}
	private Points baseline;
	private Points draft;
	private boolean selected;
	private boolean dragging;

	BezierDragState(Vector3d first, Vector3d second) {
		refresh(first, second);
	}

	void refresh(Vector3d first, Vector3d second) {
		baseline = new Points(first, second);
		draft = new Points(first, second);
		dragging = false;
	}

	void select(boolean selected) {
		this.selected = selected;
		cancel();
	}

	void cancel() {
		draft = new Points(baseline.first, baseline.second);
		dragging = false;
	}

	boolean move(int index, Vector3d point) {
		if (!selected)
			return false;
		Vector3d old = index == 0 ? draft.first : draft.second;
		if (same(old, point))
			return false;
		draft = index == 0 ? new Points(point, draft.second) : new Points(draft.first, point);
		dragging = true;
		return true;
	}

	Optional<Points> release() {
		if (!dragging)
			return Optional.empty();
		dragging = false;
		if (same(baseline.first, draft.first) && same(baseline.second, draft.second))
			return Optional.empty();
		baseline = new Points(draft.first, draft.second);
		return Optional.of(new Points(draft.first, draft.second));
	}

	Points points() {
		return new Points(draft.first, draft.second);
	}

	boolean isDragging() {
		return dragging;
	}

	private static boolean same(Vector3d a, Vector3d b) {
		return a.x == b.x && a.y == b.y && a.z == b.z;
	}

	private static Vector3d copy(Vector3d p) {
		return new Vector3d(p.x, p.y, p.z);
	}
}
