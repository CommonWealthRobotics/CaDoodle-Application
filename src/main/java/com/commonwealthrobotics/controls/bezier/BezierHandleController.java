package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.DepthTest;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Cylinder;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Translate;

/** Owns only the two editable controls; selection and regeneration belong to the session. */
public class BezierHandleController {
	private final BezierLoftOperation operation;
	private final BowlerStudio3dEngine engine;
	private final Consumer<Runnable> commitAndRegenerate;
	private final BezierDragState state;
	private final BezierControlHandle[] handles;
	private final Cylinder[] lines = {new Cylinder(0.25, 1), new Cylinder(0.25, 1)};
	private final List<MeshView> previews = new ArrayList<>();
	private Vector3d start;
	private Vector3d end;
	private boolean selected;
	private boolean disposed;
	private boolean pendingCommit;
	private volatile boolean dragging;

	/** Construct on FX; the callback runs the save off FX, then regenerates with watcher suppression. */
	public BezierHandleController(BezierLoftOperation operation, SelectionSession session, ActiveProject project,
			BowlerStudio3dEngine engine, WorkplaneManager workplane, Consumer<Runnable> commitAndRegenerate) {
		this.operation = operation;
		this.engine = engine;
		this.commitAndRegenerate = commitAndRegenerate;
		BezierEditor editor = operation.getEditor()
				.orElseThrow(() -> new IllegalStateException("Loft is not generated"));
		state = new BezierDragState(editor.getControlOne(), editor.getControlTwo());
		start = editor.getStartPoint();
		end = editor.getEndPoint();
		handles = new BezierControlHandle[]{
				new BezierControlHandle(project, engine, point -> move(0, point), this::release),
				new BezierControlHandle(project, engine, point -> move(1, point), this::release)};
		for (BezierControlHandle handle : handles)
			for (MeshView mesh : handle.meshes()) {
				mesh.setVisible(false);
				engine.addUserNode(mesh);
			}
		for (Cylinder line : lines) {
			line.setMaterial(new PhongMaterial(Color.BLACK));
			line.setMouseTransparent(true);
			line.setDepthTest(DepthTest.DISABLE);
			line.setViewOrder(BezierControlHandle.VIEW_ORDER_LAYER);
			line.setVisible(false);
			engine.addUserNode(line);
		}
	}

	public BezierLoftOperation getOperation() {
		return operation;
	}

	public boolean isDragging() {
		return dragging;
	}

	public void setSelected(boolean value) {
		onFx(() -> {
			if (disposed || selected == value)
				return;
			selected = value;
			state.select(value && !pendingCommit);
			dragging = false;
			for (BezierControlHandle handle : handles)
				handle.reset();
			clearPreviews();
			updateView();
		});
	}

	public void refresh() {
		onFx(() -> {
			if (disposed)
				return;
			pendingCommit = false;
			operation.getEditor().ifPresent(editor -> {
				state.refresh(editor.getControlOne(), editor.getControlTwo());
				start = editor.getStartPoint();
				end = editor.getEndPoint();
			});
			state.select(selected);
			dragging = false;
			for (BezierControlHandle handle : handles)
				handle.reset();
			clearPreviews();
			updateView();
		});
	}

	public void updateControls() {
		onFx(() -> {
			if (!disposed)
				updateView();
		});
	}

	public void cancelDrag() {
		onFx(() -> {
			if (disposed)
				return;
			state.cancel();
			dragging = false;
			for (BezierControlHandle handle : handles)
				handle.reset();
			clearPreviews();
			updateView();
		});
	}

	private void move(int index, Vector3d point) {
		if (disposed || !state.move(index, point))
			return;
		dragging = true;
		updateView();
		BezierDragState.Points points = state.points();
		try {
			List<CSG> slices = operation.previewControlPoints(points.first, points.second);
			while (previews.size() > slices.size())
				engine.removeUserNode(previews.remove(previews.size() - 1));
			for (int i = 0; i < slices.size(); i++) {
				MeshView generated = slices.get(i).getMesh();
				if (i == previews.size()) {
					generated.setMouseTransparent(true);
					previews.add(generated);
					engine.addUserNode(generated);
				} else {
					MeshView existing = previews.get(i);
					existing.setMesh(generated.getMesh());
					existing.setMaterial(generated.getMaterial());
					existing.getTransforms().setAll(generated.getTransforms());
				}
			}
		} catch (RuntimeException failure) {
			clearPreviews();
			Log.error(failure);
		}
	}

	private void release() {
		clearPreviews();
		dragging = false;
		Optional<BezierDragState.Points> commit = state.release();
		if (disposed || !commit.isPresent())
			return;
		BezierDragState.Points points = commit.get();
		pendingCommit = true;
		state.select(false);
		updateView();
		commitAndRegenerate.accept(() -> {
			try {
				operation.commitControlPoints(points.first, points.second);
			} catch (Exception failure) {
				refresh();
				throw new IllegalStateException("Unable to save Bezier controls", failure);
			}
		});
	}

	private void updateView() {
		BezierDragState.Points points = state.points();
		handles[0].update(points.first, selected);
		handles[1].update(points.second, selected);
		for (BezierControlHandle handle : handles)
			for (MeshView mesh : handle.meshes())
				mesh.setMouseTransparent(pendingCommit);
		line(lines[0], start, points.first);
		line(lines[1], end, points.second);
	}

	private void line(Cylinder line, Vector3d anchor, Vector3d control) {
		Point3D a = new Point3D(anchor.x, anchor.y, anchor.z);
		Point3D b = new Point3D(control.x, control.y, control.z);
		Point3D delta = b.subtract(a);
		double length = delta.magnitude();
		line.setVisible(selected && length > 0);
		if (length == 0)
			return;
		Point3D midpoint = a.midpoint(b);
		Point3D axis = new Point3D(0, 1, 0).crossProduct(delta);
		double angle = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, delta.getY() / length))));
		line.setHeight(length);
		line.getTransforms().setAll(new Translate(midpoint.getX(), midpoint.getY(), midpoint.getZ()),
				new Rotate(angle, axis.magnitude() == 0 ? Rotate.X_AXIS : axis));
	}

	private void clearPreviews() {
		for (MeshView mesh : previews)
			engine.removeUserNode(mesh);
		previews.clear();
	}

	public void dispose() {
		onFx(() -> {
			if (disposed)
				return;
			disposed = true;
			state.select(false);
			dragging = false;
			clearPreviews();
			for (BezierControlHandle handle : handles) {
				handle.dispose();
				for (MeshView mesh : handle.meshes())
					engine.removeUserNode(mesh);
			}
			for (Node line : lines)
				engine.removeUserNode(line);
		});
	}

	private static void onFx(Runnable action) {
		if (Platform.isFxApplicationThread())
			action.run();
		else
			Platform.runLater(action);
	}
}
