package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.MoveUpArrow;
import com.commonwealthrobotics.controls.ResizingHandle;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.SceneStyleConfig;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.event.EventHandler;
import javafx.event.EventType;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Point3D;
import javafx.scene.DepthTest;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;

/**
 * A camera-facing workplane disc plus X, Y, and Z arrows; all move the same
 * world-space control point, each arrow constrained to its axis.
 */
final class BezierControlHandle {
	/** Resting colours; the X red is darker than {@link BezierHoverMesh#HIGHLIGHT_COLOR}. */
	private static final Color DISC_COLOR = Color.BLACK;
	private static final Color X_COLOR = Color.rgb(128, 0, 0);
	private static final Color Y_COLOR = Color.GREEN;
	private static final Color Z_COLOR = Color.BLUE;
	/** Same gap and proportion as {@link MoveUpArrow}: 15 wide, 30 tall, 5 clear of the disc. */
	private static final double ARROW_GAP = 5;
	private static final double ARROW_HEIGHT_FACTOR = 2;
	/**
	 * Handles draw above the model and above the guide lines, and are painter-sorted
	 * among themselves; a lower value is painted later, i.e. on top. The range stays
	 * below the guide lines, which use -5.
	 */
	private static final double VIEW_ORDER_BASE = -10;

	/** Which degrees of freedom a drag may change. */
	enum Axis {
		PLANE, X, Y, Z
	}

	private final BowlerStudio3dEngine engine;
	private final ActiveProject project;
	private final Consumer<Vector3d> moved;
	private final Affine frame = new Affine();
	private final Affine location = new Affine();
	private final Affine cameraOrientation = new Affine();
	private final Affine arrowLocation = new Affine();
	private final Affine xOffset = new Affine();
	private final Affine yOffset = new Affine();
	private final Scale scale = new Scale();
	private final BezierHoverMesh disc;
	private final BezierHoverMesh xArrow;
	private final BezierHoverMesh yArrow;
	private final Manipulation drag;
	private final MoveUpArrow arrow;
	private Point3D point = Point3D.ZERO;
	private Point3D localPoint = Point3D.ZERO;
	private Point3D start = Point3D.ZERO;
	private Point3D candidate = Point3D.ZERO;
	private Point3D projectionStart = Point3D.ZERO;
	private TransformNR dragFrame = new TransformNR();
	private Axis activeAxis = Axis.PLANE;
	private boolean pressed;
	private boolean showing;
	private final List<Runnable> detach = new ArrayList<>();

	BezierControlHandle(ActiveProject project, BowlerStudio3dEngine engine, Consumer<Vector3d> moved,
			Runnable released) {
		this.project = project;
		this.engine = engine;
		this.moved = moved;
		drag = new Manipulation(new Affine(), new Vector3d(1, 1, 0), new TransformNR(),
				(x, y, increment) -> project(x, y), false, false);
		drag.setFrameOfReference(() -> dragFrame);
		drag.setSnapGridStatus(false);
		drag.addEventListener(event -> {
			if (event != null && pressed)
				moved.accept(new Vector3d(candidate.getX(), candidate.getY(), candidate.getZ()));
		});
		arrow = new MoveUpArrow(new Affine(), frame, arrowLocation, scale, drag, () -> {
		}, () -> {
		});
		arrow.setColor(Z_COLOR);
		arrow.setSelectedColor(BezierHoverMesh.HIGHLIGHT_COLOR);
		disc = new BezierHoverMesh(new Cylinder(ResizingHandle.getSize(), 1).toCSG().getMesh(), DISC_COLOR);
		disc.mesh().getTransforms().addAll(frame, location, cameraOrientation, scale);
		xArrow = new BezierHoverMesh(axisArrow(true), X_COLOR);
		xArrow.mesh().getTransforms().addAll(frame, location, xOffset, scale);
		yArrow = new BezierHoverMesh(axisArrow(false), Y_COLOR);
		yArrow.mesh().getTransforms().addAll(frame, location, yOffset, scale);
		for (Axis axis : Axis.values()) {
			MeshView mesh = surface(axis);
			mesh.setDepthTest(DepthTest.DISABLE);
			filter(mesh, MouseEvent.MOUSE_PRESSED, event -> press(event, axis));
			// MoveUpArrow already binds the drag to the Z arrow.
			if (axis != Axis.Z)
				filter(mesh, MouseEvent.ANY, drag.getMouseEvents());
			filter(mesh, MouseEvent.MOUSE_RELEASED, event -> release(event, released));
		}
	}

	/**
	 * A cone the same size and distance from the control point as the Z arrow,
	 * rotated to point along the workplane +X or +Y axis.
	 */
	private static MeshView axisArrow(boolean xAxis) {
		CSG cone = new Cylinder(ResizingHandle.getSize(), 0, ResizingHandle.getSize() * ARROW_HEIGHT_FACTOR, 16)
				.toCSG();
		return (xAxis ? cone.roty(-90) : cone.rotx(90)).getMesh();
	}

	private void filter(MeshView mesh, EventType<MouseEvent> type, EventHandler<MouseEvent> handler) {
		mesh.addEventFilter(type, handler);
		detach.add(() -> mesh.removeEventFilter(type, handler));
	}

	void dispose() {
		reset();
		drag.clearListeners();
		for (Runnable removal : detach)
			removal.run();
		detach.clear();
		for (BezierHoverMesh mesh : hoverMeshes())
			mesh.dispose();
	}

	private void press(MouseEvent event, Axis axis) {
		if (event.getButton() != MouseButton.PRIMARY || Manipulation.isControlOrCommandPressed(event)) {
			if (axis == Axis.Z)
				arrow.resetSelected();
			return;
		}
		begin(axis, event.getSceneX(), event.getSceneY());
		drag.setStartingWorkplanePosition(projectionStart);
		event.consume();
	}

	private void release(MouseEvent event, Runnable released) {
		if (event.getButton() != MouseButton.PRIMARY || !pressed)
			return;
		pressed = false;
		released.run();
		reset();
		event.consume();
	}

	private void begin(Axis axis, double sceneX, double sceneY) {
		drag.reset();
		pressed = true;
		activeAxis = axis;
		start = point;
		candidate = point;
		dragFrame = project.get().getWorkplane().copy();
		// Anchor at the press point, not the handle centre; otherwise grabbing an
		// offset cone jumps the control point by the cone's offset.
		projectionStart = projectOnAxis(axis, sceneX, sceneY, localPoint);
		drag.setState(Manipulation.DragState.Dragging);
	}

	private Point3D project(double sceneX, double sceneY) {
		Point3D projected = projectOnAxis(activeAxis, sceneX, sceneY, projectionStart);
		Point3D displacement = constrained(projected.subtract(projectionStart), activeAxis);
		Affine rotation = new Affine();
		TransformFactory.nrToAffine(dragFrame, rotation);
		candidate = worldPointFromDisplacement(start, rotation, displacement);
		return projected;
	}

	/** The workplane-local point on the dragged axis, at the anchor's other coordinates. */
	private Point3D projectOnAxis(Axis axis, double sceneX, double sceneY, Point3D anchor) {
		Point2D screen = engine.getOverlayPane().sceneToLocal(new Point2D(sceneX, sceneY));
		if (axis == Axis.Z)
			return new Point3D(anchor.getX(), anchor.getY(),
					engine.sceneToWorldFixedXY_WP(screen, anchor.getX(), anchor.getY()));
		return engine.sceneToWorldFixedZ_WP(screen, anchor.getZ());
	}

	/** Drops the displacement components the given handle may not change. */
	static Point3D constrained(Point3D displacement, Axis axis) {
		switch (axis) {
			case X :
				return new Point3D(displacement.getX(), 0, 0);
			case Y :
				return new Point3D(0, displacement.getY(), 0);
			case Z :
				return new Point3D(0, 0, displacement.getZ());
			case PLANE :
			default :
				return new Point3D(displacement.getX(), displacement.getY(), 0);
		}
	}

	static Point3D worldPointFromDisplacement(Point3D worldStart, Affine workplane, Point3D displacement) {
		return worldStart.add(workplane.deltaTransform(displacement));
	}

	/** One entry per {@link Axis}, in that order. */
	List<MeshView> meshes() {
		List<MeshView> result = new ArrayList<>();
		for (Axis axis : Axis.values())
			result.add(surface(axis));
		return result;
	}

	private MeshView surface(Axis axis) {
		switch (axis) {
			case X :
				return xArrow.mesh();
			case Y :
				return yArrow.mesh();
			case Z :
				return arrow.getMesh();
			case PLANE :
			default :
				return disc.mesh();
		}
	}

	private List<BezierHoverMesh> hoverMeshes() {
		return Arrays.asList(disc, xArrow, yArrow);
	}

	void update(Vector3d world, boolean visible) {
		// A hidden node receives no exit event, so clear the arrow's highlight here.
		if (showing && !visible)
			arrow.resetSelected();
		showing = visible;
		point = new Point3D(world.x, world.y, world.z);
		TransformNR workplane = pressed ? dragFrame : project.get().getWorkplane();
		TransformFactory.nrToAffine(workplane, frame);
		TransformNR camera = new TransformNR(engine.getFlyingCamera().getCamerFrame().getRotation());
		TransformFactory.nrToAffine(new TransformNR(workplane.inverse().times(camera).getRotation()),
				cameraOrientation);
		Affine inverse = new Affine();
		TransformFactory.nrToAffine(workplane.inverse(), inverse);
		localPoint = inverse.transform(point);
		double size = engine.screenToSceneMMscale(point) * SceneStyleConfig.getDouble("handle.scale", 0.75);
		scale.setX(size);
		scale.setY(size);
		scale.setZ(size);
		location.setTx(localPoint.getX());
		location.setTy(localPoint.getY());
		location.setTz(localPoint.getZ());
		arrowLocation.setTx(localPoint.getX());
		arrowLocation.setTy(localPoint.getY());
		// Same offset scheme as the Z arrow so all three arrows look identical.
		double axisOffset = ARROW_GAP + ResizingHandle.getSize() * size;
		arrowLocation.setTz(localPoint.getZ() + axisOffset);
		xOffset.setTx(axisOffset);
		yOffset.setTy(axisOffset);
		for (BezierHoverMesh mesh : hoverMeshes())
			mesh.setVisible(visible);
		arrow.getMesh().setVisible(visible);
		sortForPainter();
	}

	/** Paints the nearest surface last, so the disc and cones occlude each other. */
	private void sortForPainter() {
		Point3D origin = cameraOrigin();
		Point3D forward = cameraForward();
		List<Axis> order = new ArrayList<>(Arrays.asList(Axis.values()));
		// Nearest first; a lower viewOrder is painted later, on top.
		order.sort((a, b) -> Double.compare(depth(a, origin, forward), depth(b, origin, forward)));
		for (int i = 0; i < order.size(); i++)
			surface(order.get(i)).setViewOrder(VIEW_ORDER_BASE + i);
	}

	private double depth(Axis axis, Point3D origin, Point3D forward) {
		return surface(axis).localToScene(surfaceCentre(axis)).subtract(origin).dotProduct(forward);
	}

	/** Centre of a surface in its own local coordinates. */
	private Point3D surfaceCentre(Axis axis) {
		Bounds bounds = surface(axis).getBoundsInLocal();
		return new Point3D((bounds.getMinX() + bounds.getMaxX()) / 2, (bounds.getMinY() + bounds.getMaxY()) / 2,
				(bounds.getMinZ() + bounds.getMaxZ()) / 2);
	}

	/** Eye position, matching the ray origin used by the engine's screen projection. */
	private Point3D cameraOrigin() {
		TransformNR camera = engine.getFlyingCamera().getCamerFrame()
				.times(new TransformNR(0, 0, engine.getFlyingCamera().getZoomDepth()));
		return new Point3D(camera.getX(), camera.getY(), camera.getZ());
	}

	private Point3D cameraForward() {
		double[][] rotation = engine.getFlyingCamera().getCamerFrame().getRotation().getRotationMatrix();
		return new Point3D(rotation[0][2], rotation[1][2], rotation[2][2]);
	}

	void reset() {
		pressed = false;
		drag.setState(Manipulation.DragState.IDLE);
		drag.reset();
		arrow.resetSelected();
	}
}
