package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.ResizingHandle;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.SceneStyleConfig;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Sphere;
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
import javafx.scene.shape.Mesh;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;

/**
 * A camera-facing workplane disc plus X, Y, and Z arrows; all move the same
 * world-space control point, each arrow constrained to its axis.
 */
final class BezierControlHandle {
	/** Resting colours; the X red is lighter than {@link BezierHoverMesh#HIGHLIGHT_COLOR}. */
	private static final Color DISC_COLOR = Color.BLACK;
	private static final Color X_COLOR = Color.rgb(255, 130, 130);
	private static final Color Y_COLOR = Color.GREEN;
	private static final Color Z_COLOR = Color.BLUE;
	private static final double DISC_RADIUS = ResizingHandle.getSize();
	/**
	 * Constant clearance from the disc edge to the cone base, in world units. The
	 * arrow's distance from the centre is this plus the scaled disc radius, so this
	 * stays a visible gap at every zoom level.
	 */
	private static final double ARROW_STANDOFF = 5;
	/** Shaft radius relative to the cone base; thin enough to read as a stem, not a second cone. */
	private static final double SHAFT_RADIUS_FACTOR = 0.3;
	/** Shaft end overlap, as a fraction of the disc radius; keeps the union manifold. */
	private static final double SHAFT_EMBED = 0.05;
	/** Draw order shared with the guide lines; same layer, so the model never covers it. */
	static final double VIEW_ORDER_LAYER = -5;
	/**
	 * The four surfaces are painter-sorted just inside the layer: lowest is painted
	 * last, i.e. on top. The band stays above the guide line's own order.
	 */
	private static final double VIEW_ORDER_TOP = VIEW_ORDER_LAYER - 4;

	/** Which degrees of freedom a drag may change. */
	enum Axis {
		PLANE, X, Y, Z
	}

	private final BowlerStudio3dEngine engine;
	private final ActiveProject project;
	private final Consumer<Vector3d> moved;
	private final Consumer<Runnable> executor;
	private final Affine frame = new Affine();
	private final Affine location = new Affine();
	private final Affine cameraOrientation = new Affine();
	private final Scale scale = new Scale();
	private final BezierHoverMesh disc;
	private final BezierHoverMesh xArrow;
	private final BezierHoverMesh yArrow;
	private final BezierHoverMesh zArrow;
	private final Manipulation drag;
	private Point3D point = Point3D.ZERO;
	private Point3D localPoint = Point3D.ZERO;
	private Point3D start = Point3D.ZERO;
	private Point3D candidate = Point3D.ZERO;
	private Point3D projectionStart = Point3D.ZERO;
	private TransformNR dragFrame = new TransformNR();
	private Axis activeAxis = Axis.PLANE;
	private boolean pressed;
	/** Scale the arrow meshes were built at, so they can be rebuilt when zoom changes. */
	private double builtScale = 1;
	private double requestedScale = 1;
	private boolean rebuildInFlight;
	private volatile boolean disposed;
	private final List<Runnable> detach = new ArrayList<>();

	BezierControlHandle(ActiveProject project, BowlerStudio3dEngine engine, Consumer<Vector3d> moved,
			Runnable released) {
		this(project, engine, moved, released, Runnable::run);
	}

	BezierControlHandle(ActiveProject project, BowlerStudio3dEngine engine, Consumer<Vector3d> moved, Runnable released,
			Consumer<Runnable> executor) {
		this.executor = executor;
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
		disc = new BezierHoverMesh(new Sphere(DISC_RADIUS).toCSG().getMesh(), DISC_COLOR);
		disc.mesh().getTransforms().addAll(frame, location, cameraOrientation, scale);
		xArrow = new BezierHoverMesh(arrow(Axis.X, 1), X_COLOR);
		xArrow.mesh().getTransforms().addAll(frame, location);
		yArrow = new BezierHoverMesh(arrow(Axis.Y, 1), Y_COLOR);
		yArrow.mesh().getTransforms().addAll(frame, location);
		zArrow = new BezierHoverMesh(arrow(Axis.Z, 1), Z_COLOR);
		zArrow.mesh().getTransforms().addAll(frame, location);
		for (Axis axis : Axis.values()) {
			MeshView mesh = surface(axis);
			// Same treatment as the guide line: drawn after the model, no depth test,
			// which is what keeps the controls above the solids.
			mesh.setDepthTest(DepthTest.DISABLE);
			filter(mesh, MouseEvent.MOUSE_PRESSED, event -> press(event, axis));
			filter(mesh, MouseEvent.ANY, drag.getMouseEvents());
			filter(mesh, MouseEvent.MOUSE_RELEASED, event -> release(event, released));
		}
	}

	/**
	 * One CSG per axis, merged in a single boolean union: a cone head and the thin
	 * shaft joining it to the disc edge, so the handle reads as an arrow rather than
	 * a cone floating in space. Built at the given scale, so the constant clearance
	 * stays constant on screen while the handle itself grows and shrinks.
	 */
	private static MeshView arrow(Axis axis, double size) {
		CSG merged = arrowShaft(size).union(cone(size));
		switch (axis) {
			case X :
				return merged.roty(-90).getMesh();
			case Y :
				return merged.rotx(90).getMesh();
			case Z :
			case PLANE :
			default :
				return merged.getMesh();
		}
	}

	/** Head of the arrow, clear of the disc, pointing along local +Z. */
	private static CSG cone(double size) {
		double radius = DISC_RADIUS * size;
		return new Cylinder(radius, 0, radius * 2, 16).toCSG().movez(standoff(size));
	}

	/** Distance from the control point to the arrow head's base. */
	private static double standoff(double size) {
		return ARROW_STANDOFF + DISC_RADIUS * size;
	}

	/**
	 * Shaft from the disc edge out to the arrow head, along local +Z. Its length is
	 * the arrow's distance from the centre minus the disc radius. The ends are
	 * embedded slightly: an exactly touching boolean leaves the mesh non-manifold.
	 */
	private static CSG arrowShaft(double size) {
		double radius = DISC_RADIUS * SHAFT_RADIUS_FACTOR * size;
		double overlap = SHAFT_EMBED * DISC_RADIUS * size;
		double discEdge = DISC_RADIUS * size;
		return new Cylinder(radius, radius, standoff(size) - discEdge + 2 * overlap, 16).toCSG()
				.movez(discEdge - overlap);
	}

	private void filter(MeshView mesh, EventType<MouseEvent> type, EventHandler<MouseEvent> handler) {
		mesh.addEventFilter(type, handler);
		detach.add(() -> mesh.removeEventFilter(type, handler));
	}

	void dispose() {
		disposed = true;
		reset();
		drag.clearListeners();
		for (Runnable removal : detach)
			removal.run();
		detach.clear();
		for (BezierHoverMesh mesh : hoverMeshes())
			mesh.dispose();
	}

	private void press(MouseEvent event, Axis axis) {
		if (event.getButton() != MouseButton.PRIMARY || Manipulation.isControlOrCommandPressed(event))
			return;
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
				return zArrow.mesh();
			case PLANE :
			default :
				return disc.mesh();
		}
	}

	private List<BezierHoverMesh> hoverMeshes() {
		return Arrays.asList(disc, xArrow, yArrow, zArrow);
	}

	void update(Vector3d world, boolean visible) {
		if (disposed)
			return;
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
		requestedScale = size;
		requestArrowRebuild();
		// The disc scales with the transform; the arrows are baked at this size.
		scale.setX(size);
		scale.setY(size);
		scale.setZ(size);
		location.setTx(localPoint.getX());
		location.setTy(localPoint.getY());
		location.setTz(localPoint.getZ());
		for (BezierHoverMesh mesh : hoverMeshes())
			mesh.setVisible(visible);
		sortForPainter();
	}

	/**
	 * Without a depth test the surfaces cannot occlude each other, so the nearest is
	 * painted last. Ordering is by camera distance; ties resolve in axis order.
	 */
	private void sortForPainter() {
		Point3D origin = cameraOrigin();
		Point3D forward = cameraForward();
		List<Axis> order = new ArrayList<>(Arrays.asList(Axis.values()));
		order.sort((a, b) -> Double.compare(depth(a, origin, forward), depth(b, origin, forward)));
		for (int i = 0; i < order.size(); i++)
			surface(order.get(i)).setViewOrder(VIEW_ORDER_TOP + i);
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

	/**
	 * Reruns the union at a new scale. The arrow's clearance from the disc must stay
	 * constant on screen, so the geometry is scale dependent; rebuilding keeps the
	 * arrows off the centre when zoomed out.
	 */
	private void requestArrowRebuild() {
		if (disposed || rebuildInFlight || requestedScale == builtScale)
			return;
		double size = requestedScale;
		rebuildInFlight = true;
		try {
			executor.accept(() -> rebuildArrows(size));
		} catch (RuntimeException | Error failure) {
			rebuildInFlight = false;
			throw failure;
		}
	}

	private void rebuildArrows(double size) {
		try {
			if (disposed)
				return;
			Mesh x = arrow(Axis.X, size).getMesh();
			Mesh y = arrow(Axis.Y, size).getMesh();
			Mesh z = arrow(Axis.Z, size).getMesh();
			BowlerStudio.runLater(() -> {
				if (disposed || requestedScale != size)
					return;
				xArrow.mesh().setMesh(x);
				yArrow.mesh().setMesh(y);
				zArrow.mesh().setMesh(z);
				builtScale = size;
				sortForPainter();
			});
		} finally {
			BowlerStudio.runLater(() -> {
				rebuildInFlight = false;
				if (requestedScale != size)
					requestArrowRebuild();
			});
		}
	}

	void reset() {
		pressed = false;
		drag.setState(Manipulation.DragState.IDLE);
		drag.reset();
	}
}
