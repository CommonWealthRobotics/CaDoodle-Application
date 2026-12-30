package com.commonwealthrobotics.robot;

import java.util.ArrayList;
import java.util.List;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.rotate.RotationSessionManager;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation.DragState;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BoundsComputFailure;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.DepthTest;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import javafx.scene.transform.Affine;

public class LimbControlManager {

	private BowlerStudio3dEngine engine;
	private DHParameterKinematics limb;
	private SelectionSession session;
	private ControlSprites sprites;
	private MobileBaseBuilder builder;
	private ModifyLimb mod;
	// private Manipulation tipManip = new Manipulation(baseSelection, new
	// Vector3d(1, 1, 0), new TransformNR());
	// private EventHandler<MouseEvent> tipMouseMover = tipManip.getMouseEvents();
	// private Manipulation baseManip = new Manipulation(baseSelection, new
	// Vector3d(1, 1, 0), new TransformNR());
	// private EventHandler<MouseEvent> baseMouseMover = baseManip.getMouseEvents();
	// ResizingHandle base = null;
	// ResizingHandle tip = null;

	ArmPointManipulator baseManipulator;
	ArmPointManipulator tipManipulator;
	final LimbElbowControl elbowControl;
	RotationSessionManager rotationManager;
	Affine workplaneOffset = new Affine();
	ArrayList<Node> handles;
	private ActiveProject ap;
	private Bounds b;
	private List<String> selectedCSG;
	private VirtualCameraMobileBase camera;

	public LimbControlManager(BowlerStudio3dEngine engine, SelectionSession session, ActiveProject ap,
			RulerManager ruler, WorkplaneManager workplane, ControlSprites controlSprites) {
		this.engine = engine;
		camera = engine.getFlyingCamera();

		this.session = session;
		this.ap = ap;
		sprites = session.getControls();
		Runnable r = this::saveChanges;

		Runnable onReset = () -> {
			onReset();
		};
		Runnable onSelect = () -> {
			updateControls();
		};
		tipManipulator = new ArmPointManipulator(r, ev -> {
			if (session.isPhysicsActive())
				return;
			session.beginLimbMove();
			TransformNR base2 = mod.getTipTF().copy();
			// com.neuronrobotics.sdk.common.Log.debug("from "+base2.toSimpleString());
			RotationNR nr = base2.getRotation();
			TransformNR tf = new TransformNR(base2.getX(), base2.getY(), base2.getZ())
					.times(tipManipulator.getCurrentPoseInReferenceFrame());
			tf.setRotation(nr);
			// com.neuronrobotics.sdk.common.Log.debug("Moving "+tf.toSimpleString());
			try {
				limb.setDesiredTaskSpaceTransform(tf, 0);
			} catch (Exception e) {
				// TODO Auto-generated catch block
				com.neuronrobotics.sdk.common.Log.error(e);
			}
			updateControls();
		}, ap, engine, workplaneOffset, onSelect, onReset, workplane, controlSprites);

		baseManipulator = new ArmPointManipulator(r, ev -> {
			if (session.isPhysicsActive())
				return;
			session.beginLimbMove();
			TransformNR baseAtStart = mod.getBase().copy();
			// The handle returns a world delta; the mount is stored in its parent frame.
			TransformNR parentRotation = new TransformNR(limb.getFiducialToGlobalTransform().getRotation());
			TransformNR parentDelta = parentRotation.inverse().times(baseManipulator.getCurrentPoseInReferenceFrame());
			TransformNR tf = new TransformNR(baseAtStart.getX() + parentDelta.getX(),
					baseAtStart.getY() + parentDelta.getY(), baseAtStart.getZ() + parentDelta.getZ(),
					baseAtStart.getRotation());
			mod.setBase(tf);
			limb.setRobotToFiducialTransform(tf);
			mod.setTip(limb.getCurrentTaskSpaceTransform());
			updateControls();
		}, ap, engine, workplaneOffset, onSelect, onReset, workplane, controlSprites);

		rotationManager = new RotationSessionManager(new Affine(), ap, session, workplaneOffset, ruler, (tf) -> {
			r.run();
		});
		rotationManager.setMoving(toUpdate -> {
			if (session.isPhysicsActive())
				return;
			try {

				session.beginLimbMove();
				TransformNR baseAtStartTF = mod.getBase().copy();
				TransformNR parentRotation = new TransformNR(limb.getFiducialToGlobalTransform().getRotation());
				TransformNR workplaneRotation = new TransformNR(ap.get().getWorkplane().getRotation());
				TransformNR workplaneInParent = parentRotation.inverse().times(workplaneRotation);
				TransformNR tf = workplaneInParent.times(toUpdate).times(workplaneInParent.inverse())
						.times(new TransformNR(baseAtStartTF.getRotation()));
				baseAtStartTF.setRotation(tf.getRotation());
				mod.setBase(baseAtStartTF);
				// com.neuronrobotics.sdk.common.Log.debug("Moving "+tf.toSimpleString());
				limb.setRobotToFiducialTransform(baseAtStartTF);
				mod.setTip(limb.getCurrentTaskSpaceTransform());
				updateControls();
			} catch (Exception ex) {
				com.neuronrobotics.sdk.common.Log.error(ex);;
			}
		});

		elbowControl = new LimbElbowControl(engine, ruler,
				() -> !session.isPhysicsActive() && !session.isEditingControlsSuppressed() && !workplane.isActive(),
				() -> {
					onReset();
					mod = new ModifyLimb().setLimb(limb).setNames(session.selectedSnapshot());
					mod.setUndo(true);
					session.beginLimbMove();
				}, this::updateControls, elbow -> {
					ModifyLimb completed = mod;
					completed.setElbow(elbow);
					return () -> saveChanges(completed);
				}, session::finishLimbMove);
		handles = new ArrayList<>();
		handles.addAll(tipManipulator.getMesh());
		handles.addAll(baseManipulator.getMesh());
		handles.addAll(rotationManager.getElements());
		handles.addAll(elbowControl.nodes());
		hide();
		for (Node n : handles) {
			n.setDepthTest(DepthTest.DISABLE);
			if (n instanceof TextField) {
				engine.addControlNode(n);
			} else {
				n.setViewOrder(-2);
				engine.addUserNode(n);
			}
			n.setVisible(false);
		}
		baseManipulator.tip.getOutline().setViewOrder(-1);
		tipManipulator.tip.getOutline().setViewOrder(-1);
		elbowControl.outline().setViewOrder(-1);

	}

	private void saveChanges() {
		saveChanges(mod);
	}

	private void saveChanges(ModifyLimb completed) {
		if (session.isPhysicsActive())
			return;
		try {
			completed.setUndo(false);
			completed.commitCurrentPose();
			ap.addOp(completed).join();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			Log.error(e);
		} catch (Exception e) {
			Log.error(e);
		} finally {
			try {
				update(builder);
			} finally {
				session.finishLimbMove();
			}
		}
	}

	private void onReset() {
		if (session.isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("Reset Limb Controller");

		baseManipulator.onReset();
		tipManipulator.onReset();
	}

	public boolean isFocused() {
		return rotationManager.isFocused() || elbowControl.isDragging();
	}

	public void show(DHParameterKinematics limb) {
		if (session.isPhysicsActive())
			return;
		this.limb = limb;
		try {
			b = session.getBounds(limb);
		} catch (BoundsComputFailure e) {
			Log.error(e);
			b = null;
		}
		if (b == null)
			throw new RuntimeException("Limb has no parts");
		selectedCSG = session.selectedSnapshot();
		mod = new ModifyLimb().setLimb(limb).setNames(session.selectedSnapshot());
		long controlsRevision = session.editingControlsRevision();
		// The handle visibility/transform changes below touch the scene graph, so run
		// them on the UI thread (mirrors hide()). Model setup above stays on this thread.
		BowlerStudio.runLater(() -> {
			if (controlsRevision != session.editingControlsRevision())
				return;
			if (session.isEditingControlsSuppressed()) {
				hideEditingControls();
				return;
			}
			baseManipulator.show();
			tipManipulator.show();
			mod.setUndo(true);
			onReset();
			rotationManager.setLock(false);
			rotationManager.show(false);
			updateHandleTargets();
		});
		com.neuronrobotics.sdk.common.Log.debug("\n\nShowing Limb " + limb.getScriptingName());
	}

	public void hideEditingControls() {
		elbowControl.hide();
		for (Node handle : handles)
			handle.setVisible(false);
	}

	public void hide() {
		if (session.isLimbMoveActive())
			session.finishLimbMove();
		long controlsRevision = session.editingControlsRevision();
		BowlerStudio.runLater(() -> {
			if (controlsRevision != session.editingControlsRevision())
				return;
			baseManipulator.hide();
			tipManipulator.hide();
			rotationManager.hide();
			elbowControl.hide();
		});
	}

	private void updateControls() {
		if (session.isPhysicsActive() || limb == null || builder == null)
			return;
		updateHandleTargets();
		builder.getCadManager().render();
	}

	private void updateHandleTargets() {
		double zoom = camera.getZoomDepth();
		double screenW = engine.getWidth();
		double screenH = engine.getHeight();
		TransformNR cf = engine.getFlyingCamera().getCamerFrame().times(new TransformNR(0, 0, zoom));
		threeDTarget(screenW, screenH, zoom, cf, false, engine.getFlyingCamera().getCamera().getFieldOfView());
	}

	public void threeDTarget(double screenW, double screenH, double zoom, TransformNR cf, boolean locked,
			double cameraFieldOfView) {
		if (session.isPhysicsActive())
			return;
		if (session.isEditingControlsSuppressed()) {
			hideEditingControls();
			return;
		}
		if (limb == null)
			return;
		double az = camera.getPanAngle();
		double el = camera.getTiltAngle();
		double x = camera.getGlobalX();
		double y = camera.getGlobalY();
		double z = camera.getGlobalZ();
		TransformNR workplane = ap.get().getWorkplane();
		if (baseManipulator.getState() == DragState.IDLE) {
			TransformNR worldFromLimb = limb.getFiducialToGlobalTransform().times(limb.getRobotToFiducialTransform());
			baseManipulator.threeDTarget(screenW, screenH, zoom, workplane.inverse().times(worldFromLimb), cf, locked);
		}

		if (tipManipulator.getState() == DragState.IDLE)
			tipManipulator.threeDTarget(screenW, screenH, zoom,
					workplane.inverse().times(limb.getCurrentTaskSpaceTransform()), cf, locked);
		DHParameterKinematics displayedLimb = limb;
		long revision = session.editingControlsRevision();
		BowlerStudio.runLater(() -> {
			if (limb != displayedLimb || revision != session.editingControlsRevision())
				return;
			if (session.isPhysicsActive() || session.isEditingControlsSuppressed()) {
				elbowControl.hide();
				return;
			}
			elbowControl.update(displayedLimb, screenW, screenH, zoom, cf, cameraFieldOfView, locked);
		});

		rotationManager.updateControls(screenW, screenH, zoom, az, el, x, y, z, selectedCSG, b, cf, cameraFieldOfView,
				1.0 / camera.getZoomScale());
		BowlerStudio.runLater(() -> {
			if (session.isPhysicsActive())
				return;
			TransformFactory.nrToAffine(workplane, workplaneOffset);
		});

	}

	public void update(MobileBaseBuilder builder) {
		if (session.isPhysicsActive())
			return;
		this.builder = builder;
		if (builder != null)
			for (CSG c : session.getCurrentStateSelected()) {
				if (c.getLimbName().isPresent()) {
					String name = c.getLimbName().get();
					DHParameterKinematics kin = builder.getMobileBase().getLimbByName(name);
					show(kin);
					return;
				}

			}
		limb = null;
		hide();
	}

}
