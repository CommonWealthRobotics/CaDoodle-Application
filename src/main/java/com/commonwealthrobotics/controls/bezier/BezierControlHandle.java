package com.commonwealthrobotics.controls.bezier;

import java.util.Arrays;
import java.util.ArrayList;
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

import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.geometry.Point2D;
import javafx.event.EventHandler;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.DepthTest;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;

/** A workplane XY disc and Z arrow; both move the same world-space control point. */
final class BezierControlHandle {
	private static final Color RESTING_COLOR = Color.BLACK;
	private static final Color HOVER_COLOR = Color.RED;
	private final BowlerStudio3dEngine engine;
	private final ActiveProject project;
	private final Consumer<Vector3d> moved;
	private final Affine frame = new Affine();
	private final Affine location = new Affine();
	private final Affine cameraOrientation = new Affine();
	private final Affine arrowLocation = new Affine();
	private final Scale scale = new Scale();
	private final MeshView disc = new Cylinder(15, 1).toCSG().getMesh();
	private final PhongMaterial discMaterial = new PhongMaterial(RESTING_COLOR);
	private final Manipulation xy;
	private final Manipulation z;
	private final MoveUpArrow arrow;
	private Point3D point = Point3D.ZERO;
	private Point3D start = Point3D.ZERO;
	private Point3D candidate = Point3D.ZERO;
	private Point3D projectionStart = Point3D.ZERO;
	private TransformNR dragFrame = new TransformNR();
	private boolean pressed;
	private boolean hovering;
	private final List<Runnable> detach = new ArrayList<>();

	BezierControlHandle(ActiveProject project, BowlerStudio3dEngine engine, Consumer<Vector3d> moved,
			Runnable released) {
		this.project = project;
		this.engine = engine;
		this.moved = moved;
		xy = manipulation(false);
		z = manipulation(true);
		arrow = new MoveUpArrow(new Affine(), frame, arrowLocation, scale, z, () -> {
		}, () -> {
		});
		arrow.setColor(Color.BLACK);
		disc.setMaterial(discMaterial);
		disc.setViewOrder(-5);
		disc.getTransforms().addAll(frame, location, cameraOrientation, scale);
		filter(disc, MouseEvent.MOUSE_ENTERED, event -> {
			hovering = true;
			refreshColor();
		});
		filter(disc, MouseEvent.MOUSE_EXITED, event -> {
			hovering = false;
			refreshColor();
		});
		filter(disc, MouseEvent.MOUSE_PRESSED, event -> press(event, false));
		filter(arrow.getMesh(), MouseEvent.MOUSE_PRESSED, event -> press(event, true));
		filter(disc, MouseEvent.ANY, xy.getMouseEvents());
		for (MeshView mesh : meshes()) {
			mesh.setDepthTest(DepthTest.DISABLE);
			filter(mesh, MouseEvent.MOUSE_RELEASED, event -> {
				if (event.getButton() != MouseButton.PRIMARY || !pressed)
					return;
				pressed = false;
				released.run();
				reset();
				event.consume();
			});
		}
	}

	private void filter(MeshView mesh, EventType<MouseEvent> type, EventHandler<MouseEvent> handler) {
		mesh.addEventFilter(type, handler);
		detach.add(() -> mesh.removeEventFilter(type, handler));
	}

	void dispose() {
		reset();
		xy.clearListeners();
		z.clearListeners();
		for (Runnable removal : detach)
			removal.run();
		detach.clear();
	}

	private Manipulation manipulation(boolean vertical) {
		Manipulation result = new Manipulation(new Affine(), vertical ? new Vector3d(0, 0, 1) : new Vector3d(1, 1, 0),
				new TransformNR(), (x, y, increment) -> project(x, y, vertical), vertical, false);
		result.setFrameOfReference(() -> dragFrame);
		result.setSnapGridStatus(false);
		result.addEventListener(event -> {
			if (event != null && pressed)
				moved.accept(new Vector3d(candidate.getX(), candidate.getY(), candidate.getZ()));
		});
		return result;
	}

	private void press(MouseEvent event, boolean vertical) {
		if (event.getButton() != MouseButton.PRIMARY || Manipulation.isControlOrCommandPressed(event)) {
			if (vertical)
				arrow.resetSelected();
			return;
		}
		begin(vertical);
		(vertical ? z : xy).setStartingWorkplanePosition(projectionStart);
		event.consume();
	}

	private void begin(boolean vertical) {
		xy.reset();
		z.reset();
		pressed = true;
		start = point;
		candidate = point;
		dragFrame = project.get().getWorkplane().copy();
		projectionStart = vertical
				? new Point3D(arrowLocation.getTx(), arrowLocation.getTy(), arrowLocation.getTz())
				: new Point3D(location.getTx(), location.getTy(), location.getTz());
		// Keep the arrow display offset out of the control-point displacement.
		z.setIncrement(Manipulation.SNAP_GRID_OFF);
		(vertical ? z : xy).setState(Manipulation.DragState.Dragging);
	}

	private Point3D project(double x, double y, boolean vertical) {
		Point2D screen = engine.getOverlayPane().sceneToLocal(new Point2D(x, y));
		Point3D projected = vertical
				? new Point3D(projectionStart.getX(), projectionStart.getY(),
						engine.sceneToWorldFixedXY_WP(screen, projectionStart.getX(), projectionStart.getY()))
				: engine.sceneToWorldFixedZ_WP(screen, projectionStart.getZ());
		Point3D displacement = projected.subtract(projectionStart);
		Affine rotation = new Affine();
		TransformFactory.nrToAffine(dragFrame, rotation);
		candidate = worldPointFromDisplacement(start, rotation, displacement);
		return projected;
	}

	static Point3D worldPointFromDisplacement(Point3D worldStart, Affine workplane, Point3D displacement) {
		return worldStart.add(workplane.deltaTransform(displacement));
	}

	List<MeshView> meshes() {
		return Arrays.asList(disc, arrow.getMesh());
	}

	void update(Vector3d world, boolean visible) {
		if (!visible && hovering) {
			hovering = false;
			refreshColor();
		}
		point = new Point3D(world.x, world.y, world.z);
		TransformNR workplane = pressed ? dragFrame : project.get().getWorkplane();
		TransformFactory.nrToAffine(workplane, frame);
		TransformNR camera = new TransformNR(engine.getFlyingCamera().getCamerFrame().getRotation());
		TransformFactory.nrToAffine(new TransformNR(workplane.inverse().times(camera).getRotation()),
				cameraOrientation);
		Affine inverse = new Affine();
		TransformFactory.nrToAffine(workplane.inverse(), inverse);
		Point3D local = inverse.transform(point);
		double size = engine.screenToSceneMMscale(point) * SceneStyleConfig.getDouble("handle.scale", 0.75);
		scale.setX(size);
		scale.setY(size);
		scale.setZ(size);
		location.setTx(local.getX());
		location.setTy(local.getY());
		location.setTz(local.getZ());
		arrowLocation.setTx(local.getX());
		arrowLocation.setTy(local.getY());
		arrowLocation.setTz(local.getZ() + 5 + ResizingHandle.getSize() * size);
		for (MeshView mesh : meshes())
			mesh.setVisible(visible);
	}

	void reset() {
		pressed = false;
		xy.setState(Manipulation.DragState.IDLE);
		z.setState(Manipulation.DragState.IDLE);
		xy.reset();
		z.reset();
		arrow.resetSelected();
	}

	private void refreshColor() {
		discMaterial.setDiffuseColor(hovering ? HOVER_COLOR : RESTING_COLOR);
	}
}
