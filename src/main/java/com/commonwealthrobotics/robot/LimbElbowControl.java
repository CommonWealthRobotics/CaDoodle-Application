package com.commonwealthrobotics.robot;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.controls.DottedLine;
import com.commonwealthrobotics.controls.ResizingHandle;
import com.commonwealthrobotics.numbers.TextFieldDimension;
import com.commonwealthrobotics.numbers.ThreedNumber;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.SceneStyleConfig;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.geometry.Point2D;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Sphere;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;

/** Planar elbow grip and read-only segment measurements. */
final class LimbElbowControl {
	private enum State {
		IDLE, DRAGGING, SAVING
	}
	private final BowlerStudio3dEngine engine;
	private final BooleanSupplier enabled;
	private final Runnable begin, render, cancel;
	private final Function<TransformNR, Runnable> save;
	private final Sphere grip = new Sphere(ArmPointManipulator.HANDLE_RADIUS);
	private final Sphere outline = new Sphere(ArmPointManipulator.HANDLE_RADIUS);
	private final Affine outlineOrientation = new Affine();
	private final PhongMaterial material = new PhongMaterial(Color.ORANGE);
	private final DottedLine upper = new DottedLine(0.45, 3, new Affine(), Color.TEAL);
	private final DottedLine lower = new DottedLine(0.45, 3, new Affine(), Color.TEAL);
	private final ThreedNumber upperNumber, lowerNumber;
	private Optional<LimbElbowGeometry> geometry = Optional.empty();
	private Optional<DHParameterKinematics> displayedLimb = Optional.empty();
	private State state = State.IDLE;
	private TransformNR pointerOffset = new TransformNR();

	LimbElbowControl(BowlerStudio3dEngine engine, RulerManager ruler, BooleanSupplier enabled, Runnable begin,
			Runnable render, Function<TransformNR, Runnable> save, Runnable cancel) {
		this.engine = engine;
		this.enabled = enabled;
		this.begin = begin;
		this.render = render;
		this.save = save;
		this.cancel = cancel;
		upperNumber = measurement(ruler);
		lowerNumber = measurement(ruler);
		grip.setMaterial(material);
		grip.setFocusTraversable(true);
		grip.addEventFilter(MouseEvent.MOUSE_ENTERED, event -> material.setDiffuseColor(Color.LIGHTBLUE));
		grip.addEventFilter(MouseEvent.MOUSE_EXITED, event -> material.setDiffuseColor(Color.ORANGE));
		outline.setMaterial(new PhongMaterial(Color.BLACK));
		outline.setMouseTransparent(true);
		outline.getTransforms().addAll(outlineOrientation, new Scale(ResizingHandle.OUTLINE_SCALE,
				ResizingHandle.OUTLINE_SCALE, ResizingHandle.OUTLINE_DEPTH_SCALE));
		upper.setMouseTransparent(true);
		lower.setMouseTransparent(true);
		grip.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
			if (event.getButton() != MouseButton.PRIMARY || !enabled.getAsBoolean() || !geometry.isPresent()
					|| state != State.IDLE)
				return;
			Optional<TransformNR> hit = pointer(event);
			if (!hit.isPresent())
				return;
			TransformNR elbow = geometry.get().getElbowWorld();
			pointerOffset = new TransformNR(elbow.getX() - hit.get().getX(), elbow.getY() - hit.get().getY(),
					elbow.getZ() - hit.get().getZ());
			beginDrag();
			grip.requestFocus();
			event.consume();
		});
		grip.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
			if (state != State.DRAGGING)
				return;
			pointer(event).ifPresent(point -> dragTo(new TransformNR(point.getX() + pointerOffset.getX(),
					point.getY() + pointerOffset.getY(), point.getZ() + pointerOffset.getZ())));
			event.consume();
		});
		grip.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
			if (state == State.DRAGGING) {
				release();
				event.consume();
			}
		});
		grip.setOnKeyPressed(event -> {
			if (event.getCode() == KeyCode.ESCAPE && state == State.DRAGGING) {
				cancelDrag();
				event.consume();
			}
		});
		setVisible(false);
	}

	private static ThreedNumber measurement(RulerManager ruler) {
		ThreedNumber number = new ThreedNumber(new Affine(), new Affine(), () -> {
		}, TextFieldDimension.None, ruler, 8, null);
		for (Node node : number.getTextField()) {
			node.setMouseTransparent(true);
			if (node instanceof TextField) {
				((TextField) node).setEditable(false);
				node.setFocusTraversable(false);
			}
		}
		return number;
	}

	List<Node> nodes() {
		List<Node> nodes = new ArrayList<>();
		nodes.add(grip);
		nodes.add(outline);
		nodes.add(upper);
		nodes.add(lower);
		nodes.addAll(upperNumber.getTextField());
		nodes.addAll(lowerNumber.getTextField());
		return nodes;
	}

	Node outline() {
		return outline;
	}

	void update(DHParameterKinematics limb, double width, double height, double zoom, TransformNR camera, double fov,
			boolean locked) {
		if (!displayedLimb.isPresent() || displayedLimb.get() != limb) {
			cancelDrag();
			displayedLimb = Optional.of(limb);
			geometry = LimbElbowGeometry.capture(limb);
		}
		if (state == State.IDLE)
			geometry = LimbElbowGeometry.capture(limb);
		if (!geometry.isPresent() || locked || !enabled.getAsBoolean()) {
			hide();
			return;
		}
		LimbElbowGeometry model = geometry.get();
		TransformNR elbow = model.getElbowWorld();
		grip.setTranslateX(elbow.getX());
		grip.setTranslateY(elbow.getY());
		grip.setTranslateZ(elbow.getZ());
		double scale = engine.screenToSceneMMscale(new Point3D(elbow.getX(), elbow.getY(), elbow.getZ()))
				* SceneStyleConfig.getDouble("handle.scale", 0.75);
		grip.setScaleX(scale);
		grip.setScaleY(scale);
		grip.setScaleZ(scale);
		grip.setVisible(true);
		TransformNR setback = new TransformNR(camera.getRotation())
				.times(new TransformNR(0, 0, ResizingHandle.OUTLINE_OFFSET * scale));
		outline.setTranslateX(elbow.getX() + setback.getX());
		outline.setTranslateY(elbow.getY() + setback.getY());
		outline.setTranslateZ(elbow.getZ() + setback.getZ());
		outline.setScaleX(scale);
		outline.setScaleY(scale);
		outline.setScaleZ(scale);
		TransformFactory.nrToAffine(new TransformNR(camera.getRotation()), outlineOrientation);
		outline.setVisible(true);
		boolean measuring = state == State.DRAGGING;
		upper.setVisible(measuring);
		lower.setVisible(measuring);
		if (measuring) {
			segment(upper, model.getShoulderWorld(), elbow, scale);
			segment(lower, elbow, model.getTipWorld(), scale);
			upperNumber.setValue(model.getUpperLength());
			lowerNumber.setValue(model.getLowerLength());
			upperNumber.threeDTarget(width, height, zoom, midpoint(model.getShoulderWorld(), elbow), camera,
					new TransformNR(), fov);
			lowerNumber.threeDTarget(width, height, zoom, midpoint(elbow, model.getTipWorld()), camera,
					new TransformNR(), fov);
			upperNumber.show();
			lowerNumber.show();
		} else {
			upperNumber.hide();
			lowerNumber.hide();
		}
	}

	boolean beginDrag() {
		if (state != State.IDLE || !geometry.isPresent() || !enabled.getAsBoolean())
			return false;
		state = State.DRAGGING;
		begin.run();
		render.run();
		return true;
	}

	boolean dragTo(TransformNR point) {
		if (state != State.DRAGGING || !enabled.getAsBoolean())
			return false;
		boolean accepted = geometry.get().preview(point);
		if (accepted)
			render.run();
		return accepted;
	}

	void release() {
		if (state != State.DRAGGING)
			return;
		if (!geometry.get().isChanged() || !enabled.getAsBoolean()) {
			cancelDrag();
			return;
		}
		TransformNR elbow = geometry.get().getElbowWorld();
		state = State.SAVING;
		Runnable commit = save.apply(elbow);
		new Thread(() -> {
			try {
				commit.run();
			} finally {
				BowlerStudio.runLater(() -> {
					state = State.IDLE;
					render.run();
				});
			}
		}, "Commit elbow geometry").start();
	}

	void cancelDrag() {
		if (state != State.DRAGGING)
			return;
		geometry.get().restore();
		state = State.IDLE;
		cancel.run();
		render.run();
	}

	void hide() {
		cancelDrag();
		material.setDiffuseColor(Color.ORANGE);
		setVisible(false);
	}

	boolean isDragging() {
		return state == State.DRAGGING;
	}

	private void setVisible(boolean visible) {
		for (Node node : nodes())
			node.setVisible(visible);
	}

	private static void segment(DottedLine line, TransformNR a, TransformNR b, double scale) {
		line.setPoints(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ());
		line.setScale(scale);
	}

	private static TransformNR midpoint(TransformNR a, TransformNR b) {
		return new TransformNR((a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2, (a.getZ() + b.getZ()) / 2);
	}

	private Optional<TransformNR> pointer(MouseEvent event) {
		Point2D pixel = engine.getOverlayPane().sceneToLocal(event.getSceneX(), event.getSceneY());
		double ppm = engine.cameraDistanceToPixelPerMM();
		TransformNR camera = engine.getFlyingCamera().getCamerFrame()
				.times(new TransformNR(0, 0, engine.getFlyingCamera().getZoomDepth()));
		TransformNR rayPoint = camera
				.times(new TransformNR(-(pixel.getX() - engine.getOverlayPane().getWidth() / 2) / ppm,
						-(pixel.getY() - engine.getOverlayPane().getHeight() / 2) / ppm, 500));
		return intersect(geometry.get().getPlaneToWorld(), camera, rayPoint);
	}

	static Optional<TransformNR> intersect(TransformNR plane, TransformNR origin, TransformNR point) {
		TransformNR inverse = plane.inverse();
		TransformNR from = inverse.times(origin), to = inverse.times(point);
		double dz = to.getZ() - from.getZ();
		if (!Double.isFinite(dz) || Math.abs(dz) < 1e-9)
			return Optional.empty();
		double t = -from.getZ() / dz;
		if (!Double.isFinite(t) || t < 0)
			return Optional.empty();
		return Optional.of(plane.times(new TransformNR(from.getX() + t * (to.getX() - from.getX()),
				from.getY() + t * (to.getY() - from.getY()), 0)));
	}
}
