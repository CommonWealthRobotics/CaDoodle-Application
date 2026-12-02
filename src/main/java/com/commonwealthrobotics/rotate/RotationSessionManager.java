package com.commonwealthrobotics.rotate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.sdk.addons.kinematics.math.EulerAxis;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import javafx.scene.Node;
import javafx.scene.transform.Affine;

public class RotationSessionManager {

	private List<RotationHandle> handles;
	private Affine selection;
	private Affine viewRotation = new Affine();
	private SelectionSession controlSprites;
	private boolean initializeRequest = false;
	private boolean lock = false;

	public RotationSessionManager(Affine selection, ActiveProject ap, SelectionSession controlSprites,
			Affine workplaneOffset, RulerManager ruler, IOnRotateDone done) {

		this.selection = selection;
		this.controlSprites = controlSprites;

		RotationHandle az = new RotationHandle(EulerAxis.azimuth, selection, getViewRotation(), this, ap,
				controlSprites, workplaneOffset, ruler, done);

		RotationHandle el = new RotationHandle(EulerAxis.elevation, selection, getViewRotation(), this, ap,
				controlSprites, workplaneOffset, ruler, done);

		RotationHandle tlt = new RotationHandle(EulerAxis.tilt, selection, getViewRotation(), this, ap, controlSprites,
				workplaneOffset, ruler, done);

		handles = Arrays.asList(az, el, tlt);
	}

	public List<Node> getElements() {
		ArrayList<Node> result = new ArrayList<Node>();
		for (RotationHandle r : handles) {
			result.add(r.getImageSet());
			result.add(r.arc);
			result.addAll(r.TDnumber.getTextField());
		}
		return result;
	}

	public void initialize(boolean lock) {
		this.lock = lock;
		initializeRequest = true;
	}

	public void hide() {
		BowlerStudio.runLater(() -> {
			resetSelected();
			for (RotationHandle r : handles)
				r.handle.setVisible(false);
		});
	}

	public void show(boolean lock) {
		initialize(lock);
	}

	public void updateControls(double screenW, double screenH, double zoom, double az, double el, double x, double y,
			double z, List<String> selectedCSG, Bounds b, TransformNR cf, double cameraFieldOfView, double zoomScale) {
		boolean rotating = handles.stream().anyMatch(RotationHandle::isSelected);
		if (initializeRequest && !rotating) {
			initializeRequest = false;
			for (RotationHandle r : handles) {
				r.getImageSet().setVisible(true);
				if (!lock)
					r.handle.setVisible(!lock);

				r.controlCircle.setVisible(false);
				r.arc.setVisible(false);
				r.TDnumber.hide();
			}
		}
		for (RotationHandle r : handles)
			r.updateControls(screenW, screenH, zoom, az, el, x, y, z, selectedCSG, b, cf, cameraFieldOfView, zoomScale);

	}

	public Affine getViewRotation() {
		return viewRotation;
	}

	public void setViewRotation(Affine viewRotation) {
		this.viewRotation = viewRotation;
	}

	public void resetSelected() {
		BowlerStudio.runLater(() -> {
			for (RotationHandle r : handles)
				r.setSelected(false);
			TransformFactory.nrToAffine(new TransformNR(), viewRotation);
		});
	}

	public boolean isFocused() {
		for (RotationHandle r : handles)
			if (r.isFocused())
				return true;

		return false;
	}

	public void setLock(boolean moveLock) {

		for (RotationHandle r : handles)
			r.setLock(moveLock);
	}

	public void setMoving(IOnRotateMoving moving) {
		for (RotationHandle r : handles)
			r.setMoving(moving);
	}

	public void hideOthers(RotationHandle rotationHandle) {
		for (RotationHandle r : handles) {
			if (r == rotationHandle)
				continue;
			r.handle.setVisible(false);
			r.controlCircle.setVisible(false);
			r.arc.setVisible(false);
			r.TDnumber.hide();
		}
	}
}
