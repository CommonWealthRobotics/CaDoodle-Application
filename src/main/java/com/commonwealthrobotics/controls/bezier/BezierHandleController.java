package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftTransform;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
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
	private final SelectionSession session;
	private final Map<Node, Boolean> hiddenOutputs = new HashMap<>();
	private long previewVersion;
	// Separate drag lifetimes from updates; show completed slices while newer work is pending.
	private long previewGeneration;
	private boolean previewRunning;
	private final BowlerStudio3dEngine engine;
	private final Consumer<Runnable> commitAndRegenerate;
	private final BezierDragState state;
	private final BezierControlHandle[] handles;
	private final Cylinder[] lines = {new Cylinder(0.25, 1), new Cylinder(0.25, 1)};
	private final List<MeshView> previews = new ArrayList<>();
	private Vector3d start;
	private Vector3d end;
	private Optional<String> displayObject = Optional.empty();
	private Transform displayTransform = new Transform();
	private boolean selected;
	private boolean disposed;
	private boolean pendingCommit;
	private volatile boolean dragging;

	/** Construct on FX; the callback runs the save off FX, then regenerates with watcher suppression. */
	public BezierHandleController(BezierLoftOperation operation, SelectionSession session, ActiveProject project,
			BowlerStudio3dEngine engine, WorkplaneManager workplane, Consumer<Runnable> commitAndRegenerate) {
		this.operation = operation;
		this.session = session;
		this.engine = engine;
		this.commitAndRegenerate = commitAndRegenerate;
		BezierEditor editor = operation.getEditor()
				.orElseThrow(() -> new IllegalStateException("Loft is not generated"));
		state = new BezierDragState(editor.getControlOne(), editor.getControlTwo());
		start = editor.getStartPoint();
		end = editor.getEndPoint();
		handles = new BezierControlHandle[]{
				new BezierControlHandle(project, engine, point -> onFx(() -> move(0, point)), () -> onFx(this::release),
						session::submit),
				new BezierControlHandle(project, engine, point -> onFx(() -> move(1, point)), () -> onFx(this::release),
						session::submit)};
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

	public void setDisplayObject(String name) {
		if (session.isPhysicsActive())
			return;
		onFx(() -> {
			if (session.isPhysicsActive())
				return;
			displayObject = Optional.of(name);
			if (!disposed)
				updateView();
		});
	}

	public void setSelected(boolean value) {
		if (session.isPhysicsActive())
			return;
		onFx(() -> {
			if (session.isPhysicsActive() || disposed || selected == value)
				return;
			selected = value;
			if (!pendingCommit)
				restoreOutputs();
			state.select(value && !pendingCommit);
			dragging = false;
			for (BezierControlHandle handle : handles)
				handle.reset();
			clearPreviews();
			updateView();
		});
	}

	public void refresh() {
		if (session.isPhysicsActive())
			return;
		onFx(() -> {
			if (session.isPhysicsActive() || disposed)
				return;
			pendingCommit = false;
			restoreOutputs();
			state.select(selected);
			dragging = false;
			for (BezierControlHandle handle : handles)
				handle.reset();
			clearPreviews();
			updateView();
		});
	}

	public void updateControls() {
		if (session.isPhysicsActive())
			return;
		onFx(() -> {
			if (!disposed && !session.isPhysicsActive())
				updateView();
		});
	}

	public void hideEditingControls() {
		onFx(() -> {
			for (BezierControlHandle handle : handles)
				for (MeshView mesh : handle.meshes())
					mesh.setVisible(false);
			for (Cylinder line : lines)
				line.setVisible(false);
		});
	}

	public void cancelDrag() {
		onFx(() -> {
			if (disposed)
				return;
			state.cancel();
			if (!pendingCommit)
				restoreOutputs();
			dragging = false;
			for (BezierControlHandle handle : handles)
				handle.reset();
			clearPreviews();
			updateView();
		});
	}

	private void move(int index, Vector3d point) {
		// Generation-frame controls; inverse-map the displayed drag before saving
		if (disposed || session.isEditingControlsSuppressed()
				|| !state.move(index, point.transformed(displayTransform.inverse())))
			return;
		if (!dragging)
			hideOutputs();
		dragging = true;
		updateView();
		previewVersion++;
		requestPreview();
	}

	private void requestPreview() {
		if (previewRunning || disposed || !dragging)
			return;
		previewRunning = true;
		long version = previewVersion;
		long generation = previewGeneration;
		BezierDragState.Points points = state.points();
		Map<String, Transform> previewTransforms = new HashMap<>();
		for (CSG solid : session.getMeshes().keySet())
			previewTransforms.put(solid.getName(), BezierLoftTransform.get(solid));
		session.submit(() -> {
			List<MeshView> generated = new ArrayList<>();
			try {
				for (CSG slice : operation.previewControlPoints(points.first, points.second, previewTransforms))
					generated.add(slice.getMesh());
			} catch (RuntimeException failure) {
				generated.clear();
				Log.error(failure);
			}
			onFx(() -> {
				previewRunning = false;
				if (disposed || !dragging)
					return;
				if (generation == previewGeneration)
					applyPreview(generated);
				if (version != previewVersion)
					requestPreview();
			});
		});
	}

	private void applyPreview(List<MeshView> generated) {
		while (previews.size() > generated.size())
			engine.removeUserNode(previews.remove(previews.size() - 1));
		for (int i = 0; i < generated.size(); i++) {
			MeshView mesh = generated.get(i);
			if (i == previews.size()) {
				mesh.setMouseTransparent(true);
				previews.add(mesh);
				engine.addUserNode(mesh);
			} else {
				MeshView existing = previews.get(i);
				existing.setMesh(mesh.getMesh());
				existing.setMaterial(mesh.getMaterial());
				existing.getTransforms().setAll(mesh.getTransforms());
			}
		}
	}

	private void hideOutputs() {
		Set<String> names = new HashSet<>(operation.getNamesAddedInThisOperation());
		session.getMeshes().forEach((solid, holder) -> {
			if (names.contains(solid.getName())) {
				hideOutput(holder.getDisplay());
				if (holder.getHalo() != null)
					hideOutput(holder.getHalo());
				hideOutput(holder.edges);
			}
		});
	}

	private void hideOutput(Node node) {
		hiddenOutputs.putIfAbsent(node, node.isVisible());
		node.setVisible(false);
	}

	private void restoreOutputs() {
		hiddenOutputs.forEach(Node::setVisible);
		hiddenOutputs.clear();
		if (session.isEditingControlsSuppressed())
			session.hideHalos();
	}

	private void release() {
		if (session.isPhysicsActive())
			return;
		clearPreviews();
		dragging = false;
		Optional<BezierDragState.Points> commit = state.release();
		if (disposed || !commit.isPresent()) {
			restoreOutputs();
			return;
		}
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
		if (session.isPhysicsActive())
			return;
		// Follow regenerated contact frames while idle; retain drafts and pending edits;
		if (!state.isDragging() && !pendingCommit)
			operation.getEditor().ifPresent(editor -> {
				state.refresh(editor.getControlOne(), editor.getControlTwo());
				start = editor.getStartPoint();
				end = editor.getEndPoint();
			});
		if (!dragging) {
			displayTransform = new Transform();
			if (displayObject.isPresent())
				for (CSG solid : session.getMeshes().keySet())
					if (displayObject.get().equals(solid.getName())) {
						displayTransform = BezierLoftTransform.get(solid);
						break;
					}
		}
		BezierDragState.Points points = state.points();
		Vector3d first = points.first.transformed(displayTransform);
		Vector3d second = points.second.transformed(displayTransform);
		boolean visible = selected && !session.isEditingControlsSuppressed();
		handles[0].update(first, visible);
		handles[1].update(second, visible);
		for (BezierControlHandle handle : handles)
			for (MeshView mesh : handle.meshes())
				mesh.setMouseTransparent(pendingCommit);
		line(lines[0], start.transformed(displayTransform), first);
		line(lines[1], end.transformed(displayTransform), second);
	}

	private void line(Cylinder line, Vector3d anchor, Vector3d control) {
		Point3D a = new Point3D(anchor.x, anchor.y, anchor.z);
		Point3D b = new Point3D(control.x, control.y, control.z);
		Point3D delta = b.subtract(a);
		double length = delta.magnitude();
		line.setVisible(selected && !session.isEditingControlsSuppressed() && length > 0);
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
		previewVersion++;
		previewGeneration++;
		for (MeshView mesh : previews)
			engine.removeUserNode(mesh);
		previews.clear();
	}

	public void dispose() {
		onFx(() -> {
			if (disposed)
				return;
			disposed = true;
			restoreOutputs();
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
		BowlerStudio.runLater(action);
	}
}
