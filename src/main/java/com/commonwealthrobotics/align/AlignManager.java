package com.commonwealthrobotics.align;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Align;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BoundsComputFailure;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.FailedToApplyOperation;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;

public class AlignManager {
	private static List<AlignRadioSet> AS_LIST = null;
	AlignRadioSet frontBack;
	AlignRadioSet leftRight;
	AlignRadioSet upDown;
	volatile Align operation = null;
	private final AtomicLong targetRequest = new AtomicLong();
	private ArrayList<CSG> toAlign = new ArrayList<CSG>();
	private SelectionSession session;
	private boolean alignemntSelected = false;
	private HashMap<CSG, MeshHolder> meshes;
	private HashMap<CSG, EventHandler<? super MouseEvent>> events = new HashMap<CSG, EventHandler<? super MouseEvent>>();
	private ActiveProject ap;

	public AlignManager(SelectionSession session, Affine move, Affine workplaneOffset, ActiveProject ap) {
		this.session = session;
		this.ap = ap;
		frontBack = new AlignRadioSet("frontBack", move, workplaneOffset, new Vector3d(1, 0, 0), ap);
		leftRight = new AlignRadioSet("leftRight", move, workplaneOffset, new Vector3d(0, 1, 0), ap);
		upDown = new AlignRadioSet("upDown", move, workplaneOffset, new Vector3d(0, 0, 1), ap);
		AS_LIST = Arrays.asList(frontBack, leftRight, upDown);
		for (AlignRadioSet r : AS_LIST) {
			r.setOnClickCallback(() -> {

				setAlignemntSelected(true);
				//session.clearBoundsCache(toAlign);
				recompute(() -> {
					CaDoodleOperation curOp = session.getCurrentOperation();
					if (curOp != operation && operation != null)
						ap.addOp(operation);
					else
						try {
							ap.get().regenerateCurrent();
						} catch (FailedToApplyOperation e) {
							Log.error(e);
						}
					com.neuronrobotics.sdk.common.Log.debug("AlignManager clicked " + operation);
					List<String> names = operation.getNamesAddedInThisOperation();
					session.selectAll(names);
				}, ap.get().getBoundsCache());

			});
		}
		hide();
	}

	public void clear(HashMap<String, Bounds> cache) {
		for (AlignRadioSet r : AS_LIST)
			r.clear(cache);
	}

	public void threeDTarget(double w, double h, double z, Bounds bo, TransformNR c,
			HashMap<String, Bounds> inWorkplaneBounds, double zoomScale) {
		final long request = targetRequest.incrementAndGet();
		final Align currentOperation = operation;
		if (currentOperation == null) {
			applyTargets(w, h, z, bo, c, zoomScale);
			return;
		}
		final Align snapshot = currentOperation.copy();
		final List<CSG> selected = new ArrayList<>(session.getSelected());
		if (selected.isEmpty())
			return;
		session.submit(() -> {
			try {
				Bounds targetBounds = snapshot.getBounds(selected, inWorkplaneBounds);
				BowlerStudio.runLater(() -> {
					if (targetRequest.get() == request && operation == currentOperation)
						applyTargets(w, h, z, targetBounds, c, zoomScale);
				});
			} catch (BoundsComputFailure e) {
				Log.error(e);
			}
		});
	}

	private void applyTargets(double w, double h, double z, Bounds bounds, TransformNR camera, double zoomScale) {
		frontBack.threeDTarget(w, h, z, bounds, camera, zoomScale);
		leftRight.threeDTarget(w, h, z, bounds, camera, zoomScale);
		upDown.threeDTarget(w, h, z, bounds, camera, zoomScale);
	}

	public List<Node> getElements() {
		ArrayList<Node> result = new ArrayList<Node>();
		for (AlignRadioSet r : AS_LIST) {
			result.addAll(r.getElements());
		}
		return result;
	}

	public ArrayList<CSG> getToAlign() {
		return toAlign;
	}

	public void initialize(List<String> boundNames, BowlerStudio3dEngine engine, List<CSG> ta, List<String> selected,
			HashMap<CSG, MeshHolder> meshes, HashMap<String, Bounds> inWorkplaneBounds) {
		this.meshes = meshes;
		for (Node n : getElements()) {
			BowlerStudio.runLater(() -> n.setVisible(true));;
		}
		this.toAlign.clear();
		for (CSG c : ta)
			this.toAlign.add(c);
		operation = new Align().setNames(selected).setWorkplane(session.getWorkplane());
		operation.setBounds(boundNames);

		com.neuronrobotics.sdk.common.Log.error("Align manager reinitialized");
		setAlignemntSelected(false);
		for (AlignRadioSet r : AS_LIST) {
			r.initialize(operation, engine, toAlign, selected);
		}
		recompute(null, inWorkplaneBounds);
		for (CSG c : toAlign) {
			MeshHolder holder = meshes.get(c);
			if (holder == null || holder.getDisplay() == null)
				continue;
			MeshView mv = holder.getDisplay();
			EventHandler<? super MouseEvent> eventFilter = event -> {
				if (operation == null)
					return;
				operation.setBounds(Arrays.asList(c.getName()));
				recompute(null, inWorkplaneBounds);
				session.updateControls();
			};
			BowlerStudio.runLater(() -> mv.addEventFilter(MouseEvent.MOUSE_CLICKED, eventFilter));
			events.put(c, eventFilter);
		}
	}

	private void recompute(Runnable r, HashMap<String, Bounds> cache) {
		// Heavy geometry processing runs on the shared SelectionSession worker; all
		// JavaFX node work inside recomputeOps is posted back to the UI thread.
		session.submit(() -> {
			try {
				for (AlignRadioSet rs : AS_LIST) {
					rs.recomputeOps(cache);
				}
				if (r != null)
					r.run();
			} catch (Throwable t) {
				Log.error(t);
			}
		});
	}

	public boolean isActive() {
		return toAlign.size() > 1;
	}

	public void cancel() {
		targetRequest.incrementAndGet();

		com.neuronrobotics.sdk.common.Log.debug("Align canceled here");
		// Remove the click filters first, while toAlign still holds the targets.
		for (CSG c : new ArrayList<>(events.keySet())) {
			EventHandler<? super MouseEvent> eventFilter = events.remove(c);
			MeshHolder holder = meshes == null ? null : meshes.get(c);
			if (holder == null || holder.getDisplay() == null || eventFilter == null)
				continue;
			MeshView mv = holder.getDisplay();
			BowlerStudio.runLater(() -> mv.removeEventFilter(MouseEvent.MOUSE_CLICKED, eventFilter));
		}
		if (isActive()) {
			this.toAlign.clear();
			if (isAlignemntSelected()) {
				com.neuronrobotics.sdk.common.Log.debug("Add op " + operation);
			}
			operation = null;
		}
		hide();
	}

	public void show() {
		BowlerStudio.runLater(() -> {
			if (!isActive())
				return;
			for (Node node : getElements())
				node.setVisible(true);
		});
	}

	public void hide() {
		for (AlignRadioSet r : AS_LIST) {
			r.hide();
		}
		for (Node n : getElements()) {
			BowlerStudio.runLater(() -> n.setVisible(false));
		}
	}

	public boolean isAlignemntSelected() {
		return alignemntSelected;
	}

	public void setAlignemntSelected(boolean alignemntSelected) {
		// new Exception("Alignment selected set to
		// "+alignemntSelected).printStackTrace();
		this.alignemntSelected = alignemntSelected;
	}
}
