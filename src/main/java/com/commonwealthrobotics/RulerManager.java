package com.commonwealthrobotics;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.numbers.TextFieldDimension;
import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cylinder;
import javafx.scene.Group;
import javafx.scene.control.Button;
import javafx.scene.transform.Affine;

public class RulerManager {

	private Affine wp = new Affine();
	private Affine buttonLoc = new Affine();
	private boolean active = false;
	private TransformNR newWP;
	private Button cancel = new Button("X");
	private ActiveProject ap;
	private Affine rulerOffset;
	private WorkplaneManager workplane;
	private CSG csg = new Cylinder(0, 5, 10, 20).toCSG();
	private CSG csg2 = new Cylinder(2, 2, 10, 20).toCSG().movez(10);
	private CSG union = csg.union(csg2);
	private SelectionSession session;
	private boolean physicsVisibilityHidden;
	private boolean cancelVisibleBeforePhysics;

	private boolean isPhysicsActive() {
		return session != null && session.isPhysicsActive();
	}

	private void updatePhysicsVisibility() {
		if (isPhysicsActive()) {
			if (!physicsVisibilityHidden) {
				cancelVisibleBeforePhysics = cancel.isVisible();
				physicsVisibilityHidden = true;
			}
			cancel.setVisible(false);
		} else if (physicsVisibilityHidden) {
			physicsVisibilityHidden = false;
			cancel.setVisible(cancelVisibleBeforePhysics);
		}
	}

	public RulerManager(ActiveProject ap) {
		this.ap = ap;

	}

	// public Group getRulerGroup() {
	// return rulerGroup;
	// }

	public double getOffset(TextFieldDimension dim) {
		switch (dim) {
			default :
				return 0;
			case X :
				return ap.get().getRulerLocation().getX();
			case Y :
				return ap.get().getRulerLocation().getY();
			case Z :
				return ap.get().getRulerLocation().getZ();
		}
	}

	public void initialize(Group rulerGroup, Affine wpUpstream, Affine ro, SelectionSession session) {
		rulerOffset = ro;
		wp = wpUpstream;
		this.session = session;

		rulerGroup.getChildren().add(cancel);
		cancel.getTransforms().addAll(wp, ro);
		BowlerStudio.runLater(() -> cancel.setVisible(false));
		session.addPhysicsModeListener(this::updatePhysicsVisibility);
		cancel.setOnAction(ev -> {
			if (isPhysicsActive())
				return;
			disableRulerMode();
			session.updateControls();
		});
		cancel.getTransforms().addAll(buttonLoc);
		BowlerStudio.runLater(() -> TransformFactory
				.nrToAffine(new TransformNR(-10, -30, 1, RotationNR.getRotationY(180)), buttonLoc));

		TransformNR rulerLocation = new TransformNR();
		BowlerStudio.runLater(() -> {
			TransformFactory.nrToAffine(rulerLocation, rulerOffset);
		});
		if ((Math.abs(rulerLocation.getX()) > 0.01) || (Math.abs(rulerLocation.getY()) > 0.01)
				|| (Math.abs(rulerLocation.getZ()) > 0.01)) {
			setActive(true);
		}
	}

	public void setWP(TransformNR n) {
		if (isPhysicsActive())
			return;
		if (n == null)
			return;

		this.newWP = n.copy();
		// newWP.setX(0);
		// newWP.setY(0);
		// newWP.setZ(0);
		if (isActive())
			BowlerStudio.runLater(() -> {
				if (!isPhysicsActive())
					TransformFactory.nrToAffine(newWP, wp);
			});
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		if (isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("Setting ruler active to: " + active);
		this.active = active;
		if (!active) {
			// com.neuronrobotics.sdk.common.Log.error(new Exception("Clear ruler"));
			BowlerStudio.runLater(() -> TransformFactory.nrToAffine(new TransformNR(), wp));
			BowlerStudio.runLater(() -> TransformFactory.nrToAffine(new TransformNR(), rulerOffset));
			new Thread(() -> ap.get().setRulerLocation(new TransformNR())).start();
		} else
			setWP(newWP);

		BowlerStudio.runLater(() -> cancel.setVisible(!isPhysicsActive() && this.active));
	}

	public void startPick(Runnable onFinish) {
		if (isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("Start Pick for Ruler");

		workplane.setIndicator(union, new Affine());
		workplane.setUpdater(tf -> {
			if (isPhysicsActive())
				return;
			TransformNR tmp = tf.copy();
			tmp.setRotation(new RotationNR());
			BowlerKernel.runLater(() -> {
				if (!isPhysicsActive())
					TransformFactory.nrToAffine(tmp, rulerOffset);
			});
		});
		workplane.onCancel(() -> {
			if (isPhysicsActive())
				return;
			com.neuronrobotics.sdk.common.Log.debug("Canceling active ruler pick session");
			onFinish.run();
		});

		workplane.setOnSelectEvent(() -> {
			if (isPhysicsActive())
				return;
			session.submit(() -> {
				if (isPhysicsActive())
					return;
				if (workplane.isClicked()) {
					TransformNR affineToNr = TransformFactory.affineToNr(rulerOffset);
					com.neuronrobotics.sdk.common.Log.debug("Placing ruler " + affineToNr);
					ap.get().setRulerLocation(affineToNr);
				} else
					disableRulerMode();
				onFinish.run();
			});
		});

		boolean workplaneInOrigin = workplane.isWorkplaneNotOrigin();
		workplane.activate(!workplaneInOrigin);
	}

	public void setWorkplane(WorkplaneManager workplane) {
		this.workplane = workplane;
	}

	public void disableRulerMode() {
		setActive(false);
	}

	public void cancelRulerPick() {
		if (isPhysicsActive())
			return;
		workplane.cancel();
	}

}
