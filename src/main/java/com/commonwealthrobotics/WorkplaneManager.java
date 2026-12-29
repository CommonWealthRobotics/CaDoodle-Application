package com.commonwealthrobotics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.concurrent.atomic.AtomicLong;

import com.commonwealthrobotics.controls.bezier.BezierLoftDiagnostics;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.MissingManipulatorException;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil;
import eu.mihosoft.vrl.v3d.ext.quickhull3d.HullUtil;
import javafx.collections.ObservableFloatArray;
import javafx.event.EventHandler;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.ObservableFaceArray;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Affine;

public class WorkplaneManager implements EventHandler<MouseEvent> {

	private Optional<BiConsumer<String, TransformNR>> objectPick = Optional.empty();
	private final AtomicLong objectPickRevision = new AtomicLong();
	private boolean objectPickPending;
	private Optional<Set<String>> allowedObjectNames = Optional.empty();
	private boolean objectIndicatorReady;
	private boolean restrictedObjectPicker;
	private boolean groundPickEnabled = true;
	private final EventHandler<MouseEvent> objectPressCapture = this::captureObjectPress;
	private GridHolder wpPick;
	private BowlerStudio3dEngine engine;
	private Affine workplaneLocation = new Affine();
	private List<MeshView> indicatorMeshs;
	private TransformNR currentAbsolutePose;
	private Runnable onSelectEvent = () -> {
	};
	private boolean clickOnGround = false;
	private boolean clicked = false;
	private boolean active;
	private Affine wpPickPlacement = new Affine();
	private SelectionSession session;
	private boolean tempory;
	private ActiveProject ap;
	private double snapGridValue = 1.0;
	private IWorkplaneUpdate updater = null;
	private Runnable onCancel;
	private TransformNR pinedValue;
	private boolean physicsVisibilityHidden;
	private boolean planeVisibleBeforePhysics;
	private final java.util.Map<MeshView, Boolean> indicatorVisibilityBeforePhysics = new java.util.IdentityHashMap<>();

	private boolean isPhysicsActive() {
		return session != null && session.isPhysicsActive();
	}

	private void updatePhysicsVisibility() {
		if (isPhysicsActive()) {
			stopRestrictedPickerForPhysics();
			if (!physicsVisibilityHidden) {
				objectPickRevision.incrementAndGet();
				objectPickPending = false;
				planeVisibleBeforePhysics = wpPick.isVisible();
				if (indicatorMeshs != null)
					for (MeshView mesh : indicatorMeshs)
						indicatorVisibilityBeforePhysics.put(mesh, mesh.isVisible());
				physicsVisibilityHidden = true;
			}
			wpPick.setVisible(false);
			if (indicatorMeshs != null)
				for (MeshView mesh : indicatorMeshs)
					mesh.setVisible(false);
		} else if (physicsVisibilityHidden) {
			physicsVisibilityHidden = false;
			wpPick.setVisible(planeVisibleBeforePhysics);
			indicatorVisibilityBeforePhysics.forEach((mesh, visible) -> mesh.setVisible(visible));
			indicatorVisibilityBeforePhysics.clear();
		}
	}

	private void stopRestrictedPickerForPhysics() {
		if (!restrictedObjectPicker)
			return;
		objectPickRevision.incrementAndGet();
		active = false;
		objectPickPending = false;
		objectPick = Optional.empty();
		allowedObjectNames = Optional.empty();
		restrictedObjectPicker = false;
		objectIndicatorReady = false;
		groundPickEnabled = true;
		updater = null;
		engine.getRoot().removeEventFilter(MouseEvent.MOUSE_PRESSED, objectPressCapture);
		engine.getWorkplaneGroup().removeEventFilter(MouseEvent.ANY, this);
		wpPick.removeEventFilter(MouseEvent.ANY, this);
		for (CSG object : session.getMeshes().keySet())
			session.getMeshes().get(object).getDisplay().removeEventFilter(MouseEvent.ANY, this);
		if (indicatorMeshs != null)
			for (MeshView mesh : indicatorMeshs) {
				mesh.setVisible(false);
				if (indicatorVisibilityBeforePhysics.containsKey(mesh))
					indicatorVisibilityBeforePhysics.put(mesh, false);
			}
		Runnable cancelled = onCancel;
		onCancel = null;
		onSelectEvent = null;
		if (cancelled != null)
			cancelled.run();
	}

	// Create textured work-plane based on tiles of custom size
	public GridHolder createTexturedWorkplane(double xSizeMM, double ySizeMM) {
		return engine.createTexturedWorkplane(xSizeMM, ySizeMM);
	}

	private static int webColorToArgb(Color color) {
		return (int) (color.getOpacity() * 255) << 24 | (int) (color.getRed() * 255) << 16
				| (int) (color.getGreen() * 255) << 8 | (int) (color.getBlue() * 255);
	}

	private static Color argbToColor(int argb) {

		return Color.color(((argb >> 16) & 0xFF) / 255.0, ((argb >> 8) & 0xFF) / 255.0, (argb & 0xFF) / 255.0,
				((argb >> 24) & 0xFF) / 255.0);
	}

	public WorkplaneManager(ActiveProject ap, BowlerStudio3dEngine engine, SelectionSession session) {

		this.ap = ap;
		this.engine = engine;
		this.session = session;

		wpPick = createTexturedWorkplane(200, 200);
		wpPick.transformsAdd(wpPickPlacement);
		wpPick.setMouseTransparent(true);

		wpPick.addEventFilter(MouseEvent.MOUSE_PRESSED, ev -> {
			setClickOnGround(true);
		});

		engine.getWorkplaneGroup().addEventFilter(MouseEvent.MOUSE_PRESSED, ev -> {
			setClickOnGround(true);
		});

		engine.addCustomWorkplaneNode(wpPick);
		engine.getWorkplaneGroup().setMouseTransparent(true);
		engine.groundToNormal();
		session.addPhysicsModeListener(this::updatePhysicsVisibility);
	}

	public void setIndicator(CSG indicator, Affine centerOffset) {
		if (isPhysicsActive())
			return;
		setIndicator(Arrays.asList(indicator), centerOffset);
	}

	public void setIndicator(List<CSG> indicators, Affine centerOffset) {
		if (isPhysicsActive())
			return;

		final long revision = objectPickRevision.get();
		BowlerKernel.runLater(() -> {
			if (isPhysicsActive() || revision != objectPickRevision.get())
				return;
			if (indicatorMeshs != null) {
				for (MeshView indicatorMesh : indicatorMeshs) {
					engine.removeUserNode(indicatorMesh);
				}
				indicatorMeshs.clear();
			}
			indicatorMeshs = new ArrayList<MeshView>();
			for (CSG indicator : indicators) {
				MeshView indicatorMesh = indicator.newMesh();
				indicatorMesh.getTransforms().addAll(getWorkplaneLocation(), centerOffset);
				indicatorMesh.setMouseTransparent(true);
				indicatorMesh.setVisible(!restrictedObjectPicker || objectIndicatorReady);

				PhongMaterial material = new PhongMaterial();

				if (indicator.isHole()) {
					material.setDiffuseColor(new Color(0.25, 0.25, 0.25, 0.75));
					material.setSpecularColor(javafx.scene.paint.Color.WHITE);
				} else {
					Color c = indicator.getColor();
					material.setDiffuseColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 0.75));
					material.setSpecularColor(javafx.scene.paint.Color.WHITE);
				}
				indicatorMesh.setMaterial(material);
				indicatorMeshs.add(indicatorMesh);
				engine.addUserNode(indicatorMesh);
			}
		});
	}

	public void cancel() {
		if (isPhysicsActive()) {
			stopRestrictedPickerForPhysics();
			return;
		}

		if (!active)
			return;

		final long revision = objectPickRevision.incrementAndGet();
		BowlerKernel.runLater(() -> {
			if (isPhysicsActive())
				return;
			if (revision != objectPickRevision.get())
				return;
			objectPickPending = false;
			engine.getRoot().removeEventFilter(MouseEvent.MOUSE_PRESSED, objectPressCapture);
			active = false;
			updater = null;
			engine.getWorkplaneGroup().removeEventFilter(MouseEvent.ANY, this);
			wpPick.setVisible(isWorkplaneNotOrigin());

			for (CSG key : session.getMeshes().keySet()) {
				MeshView mv = session.getMeshes().get(key).getDisplay();
				mv.removeEventFilter(MouseEvent.ANY, this);
			}

			if (indicatorMeshs != null)
				for (MeshView indicatorMesh : indicatorMeshs)
					indicatorMesh.setVisible(false);

			Runnable selected = onSelectEvent;
			Runnable cancelled = onCancel;
			onSelectEvent = null;
			onCancel = null;
			objectPick = Optional.empty();
			allowedObjectNames = Optional.empty();
			restrictedObjectPicker = false;
			objectIndicatorReady = false;
			groundPickEnabled = true;
			wpPick.removeEventFilter(MouseEvent.ANY, this);
			wpPick.setMouseTransparent(true);

			engine.getWorkplaneGroup().setVisible(true);
			engine.getWorkplaneGroup().setMouseTransparent(true);
			engine.groundToNormal();
			session.setMode(SpriteDisplayMode.Default);

			placeWorkplaneVisualization();
			engine.setToMovingMode(false);
			// Complete teardown before callbacks can activate another picker.
			if (selected != null)
				selected.run();
			if (cancelled != null)
				cancelled.run();
		});
	}

	public void activate() {
		if (isPhysicsActive())
			return;
		activate(true);
	}

	public void activate(boolean enableGroundPick) {
		if (isPhysicsActive())
			return;
		active = true;
		groundPickEnabled = enableGroundPick;
		tempory = false;
		setClickOnGround(false);
		clicked = false;
		final long revision = objectPickRevision.get();

		BowlerKernel.runLater(() -> {
			if (isPhysicsActive() || !active || revision != objectPickRevision.get())
				return;
			engine.setToMovingMode(true);
			// com.neuronrobotics.sdk.common.Log.debug("Starting workplane listeners");
			wpPick.removeEventFilter(MouseEvent.ANY, this);
			if (enableGroundPick)
				wpPick.addEventFilter(MouseEvent.ANY, this);
			wpPick.setMouseTransparent(!enableGroundPick);
			wpPick.setVisible(isWorkplaneNotOrigin());

			engine.getWorkplaneGroup().removeEventFilter(MouseEvent.ANY, this);
			if (enableGroundPick)
				engine.getWorkplaneGroup().addEventFilter(MouseEvent.ANY, this);
			engine.getWorkplaneGroup().setMouseTransparent(!enableGroundPick);
			if (enableGroundPick)
				engine.groundToPicking();
			else
				engine.groundToNormal();
			// Make user meshes pickable

			for (CSG key : session.getMeshes().keySet()) {
				MeshView mv = session.getMeshes().get(key).getDisplay();
				mv.addEventFilter(MouseEvent.ANY, this);
			}

			if (indicatorMeshs != null)
				for (MeshView indicatorMesh : indicatorMeshs) {
					indicatorMesh.setVisible(!restrictedObjectPicker || objectIndicatorReady);
					indicatorMesh.setMouseTransparent(true);
				}
		});
	}

	@Override
	public void handle(MouseEvent ev) {
		if (isPhysicsActive())
			return;
		try {
			if (ev.getEventType() == MouseEvent.MOUSE_PRESSED)
				BezierLoftDiagnostics.log("workplane dispatch event=" + BezierLoftDiagnostics.identity(ev) + " active="
						+ active + " objectPicker=" + objectPick.isPresent() + " consumed=" + ev.isConsumed());
			if (!active)
				return;
			engine.setToMovingMode(true);
			if (ev.getEventType() == MouseEvent.MOUSE_PRESSED) {
				doClickEvent(ev);

			} else if ((ev.getEventType() == MouseEvent.MOUSE_MOVED)
					|| (ev.getEventType() == MouseEvent.MOUSE_DRAGGED)) {
				if (!isEligibleInteraction(ev))
					return;
				final long revision = objectPickRevision.get();
				MouseEvent snapshot = ev.copyFor(ev.getSource(), ev.getTarget());
				session.submit(() -> {
					if (isPhysicsActive() || !active || revision != objectPickRevision.get())
						return;
					TransformNR screenLocation = pickInteractionToPose(snapshot);
					BowlerKernel.runLater(() -> {
						if (isPhysicsActive() || !active || revision != objectPickRevision.get())
							return;
						setCurrentAbsolutePose(screenLocation);
						if (objectPick.isPresent()) {
							objectIndicatorReady = true;
							if (indicatorMeshs != null)
								for (MeshView mesh : indicatorMeshs)
									mesh.setVisible(true);
						}
					});
				});
			}
		} catch (Throwable t) {
			Log.error(t);
		}
	}

	public TransformNR pickInteractionToPose(MouseEvent ev) {
		if (isPhysicsActive())
			return currentAbsolutePose;
		PickResult pickResult = ev.getPickResult();
		Node intersectedNode = pickResult.getIntersectedNode();
		// com.neuronrobotics.sdk.common.Log.error(ev);
		Point3D intersectedPoint = pickResult.getIntersectedPoint();
		double x = intersectedPoint.getX();
		double y = intersectedPoint.getY();
		double z = intersectedPoint.getZ();

		if (ev.getSource() == wpPick) {
			x *= MainController.groundScale();
			y *= MainController.groundScale();
			z *= MainController.groundScale();
		}

		TransformNR screenLocation;
		TransformNR pureRot = null;
		CSG source = null;

		if (intersectedNode instanceof MeshView) {
			MeshView meshView = (MeshView) intersectedNode;

			for (CSG csg : session.getMeshes().keySet()) {
				if (meshView == session.getMeshes().get(csg).getDisplay()) {
					source = csg;
					break;
				}
			}

			TriangleMesh mesh = (TriangleMesh) meshView.getMesh();

			int faceIndex = pickResult.getIntersectedFace();

			if (faceIndex >= 0) {
				if (source != null) {
					// Face indices address the original double-precision source triangle directly.
					Polygon p = getPolygonFromFaceIndex(faceIndex, source);

					if (p != null) {
						try {
							Transform npTF = PolygonUtil.calculateNormalTransform(p.getPlane().getNormal());
							npTF.set(0, 0, 0);
							pureRot = TransformFactory.csgToNR(npTF).inverse();
							// an in-plane snapping here by transforming the points into the plane
							// orientation, then snapping in plane, then transforming the points back.
							TransformNR t = new TransformNR(x, y, z);
							TransformNR screenLocationtmp = t; // manipulatorNR.times(t);
							TransformNR npTFNR = TransformFactory.csgToNR(npTF);
							Polygon flattened = p.transformed(npTF);
							TransformNR flattenedTouch = npTFNR.times(screenLocationtmp);
							// Log.debug("Polygon " + flattened);
							// Log.debug("Point " + flattenedTouch.toSimpleString());
							TransformNR adjusted = new TransformNR( // Snap in plane
									SelectionSession.roundToNearest(flattenedTouch.getX(), snapGridValue),
									SelectionSession.roundToNearest(flattenedTouch.getY(), snapGridValue),
									flattened.getPoints().get(0).z); // adhere to the plane of the polygon
							// flip the point back to its original orientation in the plane post snap
							TransformNR adjustedBack = npTFNR.inverse().times(adjusted);
							x = adjustedBack.getX();
							y = adjustedBack.getY();
							z = adjustedBack.getZ();
							// Log.debug("Polygon snapped " + adjusted);
						} catch (Exception e) {
							e.printStackTrace();
						}

					}

				} else {
					Polygon fromMesh = getFaceNormalAngles(mesh, faceIndex);
					if (fromMesh != null) {
						try {
							pureRot = TransformFactory
									.csgToNR(PolygonUtil.calculateNormalTransform(fromMesh.getPlane().getNormal()))
									.inverse();
						} catch (ColinearPointsException e) {
							throw new IllegalArgumentException("Cannot orient picked mesh face " + faceIndex, e);
						}
					}
					Point3D planePoint = meshView.localToParent(intersectedPoint);
					x = SelectionSession.roundToNearest(planePoint.getX(), snapGridValue);
					y = SelectionSession.roundToNearest(planePoint.getY(), snapGridValue);
					z = SelectionSession.roundToNearest(planePoint.getZ(), snapGridValue);
				}

			} else
				Log.error("Error face index came back: " + faceIndex);

		}
		if (pureRot == null)
			pureRot = new TransformNR();
		TransformNR t = new TransformNR(x, y, z);
		screenLocation = applySourceManipulator(source, t.times(pureRot));

		if ((intersectedNode == wpPick.getIntersectionNode())) {
			if (updater != null)
				updater.setWorkplaneLocation(screenLocation);

			screenLocation = ap.get().getWorkplane().times(screenLocation);
		} else if (updater != null)
			updater.setWorkplaneLocation(ap.get().getWorkplane().inverse().times(screenLocation));
		return screenLocation;
	}

	// Applies the picked CSG's manipulator to a mesh-local pose exactly once,
	// mapping the local pick point into world space. Identity when the source
	// has no manipulator. Callers must not compose the manipulator again.
	public static TransformNR applySourceManipulator(CSG source, TransformNR localPose) {
		Affine manipulator = new Affine();
		if (source != null) {
			try {
				manipulator = source.getManipulator();
			} catch (MissingManipulatorException e) {
				// no manipulator on this CSG; keep identity
			}
		}
		return TransformFactory.affineToNr(manipulator).times(localPose);
	}

	/** Picks only displayed object faces; grid/background contacts are ignored. */
	public void pickObjectContact(Color color, BiConsumer<String, TransformNR> selected, Runnable cancelled) {
		if (isPhysicsActive())
			return;
		BezierLoftDiagnostics.log("workplane arm color=" + color + " displayedObjects=" + session.getMeshes().size());
		for (CSG object : session.getMeshes().keySet())
			BezierLoftDiagnostics.log("pickable object=" + object.getName() + " node="
					+ BezierLoftDiagnostics.identity(session.getMeshes().get(object).getDisplay()));
		CSG indicator = new eu.mihosoft.vrl.v3d.Cylinder(2.5, 0, 5, 20).toCSG().setColor(color);
		startObjectPick(Optional.empty(), Collections.singletonList(indicator), selected, cancelled);
	}

	/** Picks contacts only on the supplied source names; an empty collection permits no objects. */
	public void pickObjectContact(Collection<String> allowedNames, List<CSG> indicators,
			BiConsumer<String, TransformNR> selected, Runnable cancelled) {
		Objects.requireNonNull(allowedNames, "allowedNames");
		Objects.requireNonNull(cancelled, "cancelled");
		Set<String> snapshot = new HashSet<>(allowedNames);
		for (String name : snapshot)
			Objects.requireNonNull(name, "allowed name");
		startObjectPick(Optional.of(Collections.unmodifiableSet(snapshot)), indicators, selected, cancelled);
	}

	private void startObjectPick(Optional<Set<String>> allowedNames, List<CSG> indicators,
			BiConsumer<String, TransformNR> selected, Runnable cancelled) {
		Objects.requireNonNull(selected, "selected");
		List<CSG> indicatorSnapshot = new ArrayList<>(Objects.requireNonNull(indicators, "indicators"));
		for (CSG indicator : indicatorSnapshot)
			Objects.requireNonNull(indicator, "indicator");
		if (isPhysicsActive())
			return;
		onSelectEvent = null;
		onCancel = cancelled;
		objectPick = Optional.of(selected);
		allowedObjectNames = allowedNames;
		restrictedObjectPicker = allowedNames.isPresent();
		objectIndicatorReady = false;
		updater = null;
		objectPickPending = false;
		final long revision = objectPickRevision.incrementAndGet();
		setIndicator(indicatorSnapshot, new Affine());
		activate(false);
		BowlerKernel.runLater(() -> {
			if (isPhysicsActive())
				return;
			if (revision == objectPickRevision.get() && objectPick.isPresent()) {
				engine.getRoot().removeEventFilter(MouseEvent.MOUSE_PRESSED, objectPressCapture);
				engine.getRoot().addEventFilter(MouseEvent.MOUSE_PRESSED, objectPressCapture);
			}
		});
	}

	public Optional<String> objectNameAt(PickResult pick) {
		if (isPhysicsActive())
			return Optional.empty();
		if (pick == null || pick.getIntersectedFace() < 0 || pick.getIntersectedPoint() == null)
			return Optional.empty();
		for (CSG csg : session.getMeshes().keySet()) {
			if (session.getMeshes().get(csg).getDisplay() == pick.getIntersectedNode())
				return Optional.of(csg.getName());
		}
		return Optional.empty();
	}

	private Optional<String> eligibleObjectName(PickResult pick) {
		return objectNameAt(pick)
				.filter(name -> !allowedObjectNames.isPresent() || allowedObjectNames.get().contains(name));
	}

	private boolean isEligibleInteraction(MouseEvent event) {
		if (objectPick.isPresent())
			return eligibleObjectName(event.getPickResult()).isPresent();
		return groundPickEnabled || objectNameAt(event.getPickResult()).isPresent();
	}

	private void captureObjectPress(MouseEvent event) {
		if (isPhysicsActive())
			return;
		if (!active || !objectPick.isPresent())
			return;
		PickResult pick = event.getPickResult();
		BezierLoftDiagnostics.log("root press event=" + BezierLoftDiagnostics.identity(event) + " revision="
				+ objectPickRevision.get() + " pending=" + objectPickPending + " consumed=" + event.isConsumed()
				+ " button=" + event.getButton() + " node="
				+ BezierLoftDiagnostics.identity(pick == null ? null : pick.getIntersectedNode()) + " face="
				+ (pick == null ? "<none>" : pick.getIntersectedFace()) + " meshLocalPoint="
				+ (pick == null ? "<none>" : pick.getIntersectedPoint()));
		if (event.isConsumed() || event.getButton() != javafx.scene.input.MouseButton.PRIMARY)
			return;
		Optional<String> name = eligibleObjectName(event.getPickResult());
		if (!name.isPresent()) {
			BezierLoftDiagnostics.log("root press ignored: no displayed object face");
			return;
		}
		MouseEvent snapshot = event.copyFor(event.getSource(), event.getTarget());
		event.consume();
		if (objectPickPending) {
			BezierLoftDiagnostics.log("root press ignored: previous contact is still processing");
			return;
		}
		objectPickPending = true;
		final long revision = objectPickRevision.get();
		BezierLoftDiagnostics.log("queue contact revision=" + revision + " object=" + name.get());
		try {
			session.submit(() -> {
				if (isPhysicsActive() || !active || revision != objectPickRevision.get())
					return;
				try {
					TransformNR contact = session.poseFromMeshClick(snapshot).copy();
					BezierLoftDiagnostics.log("computed contact revision=" + revision + " object=" + name.get()
							+ " worldPose=" + BezierLoftDiagnostics.pose(contact));
					BowlerKernel.runLater(() -> {
						if (isPhysicsActive())
							return;
						if (revision != objectPickRevision.get() || !objectPick.isPresent() || !active) {
							BezierLoftDiagnostics.log("discard stale contact revision=" + revision);
							return;
						}
						setCurrentAbsolutePose(contact);
						BiConsumer<String, TransformNR> callback = objectPick.get();
						onCancel = null;
						onSelectEvent = () -> callback.accept(name.get(), contact);
						clicked = true;
						cancel();
					});
				} catch (Throwable failure) {
					releaseObjectPress(revision, failure);
				}
			});
		} catch (Throwable failure) {
			releaseObjectPress(revision, failure);
		}
	}

	private void releaseObjectPress(long revision, Throwable failure) {
		Log.error(failure);
		BowlerKernel.runLater(() -> {
			if (isPhysicsActive())
				return;
			if (revision == objectPickRevision.get())
				objectPickPending = false;
		});
	}

	public void doClickEvent(MouseEvent ev) {
		if (isPhysicsActive())
			return;
		// Object presses belong to the root capture filter, before mesh drag handlers;
		if (!active || objectPick.isPresent() || ev.isConsumed() || !isEligibleInteraction(ev))
			return;
		final long revision = objectPickRevision.get();
		clicked = true;
		ev.consume();
		session.submit(() -> BowlerKernel.runLater(() -> {
			if (isPhysicsActive())
				return;
			if (revision != objectPickRevision.get() || !active)
				return;
			// Finish control cleanup before cancellation callbacks can arm another placement.
			session.getControls().hideRotationHandles();
			cancel();
		}));
	}

	private Polygon getPolygonFromFaceIndex(int faceIndex, CSG source) {
		long[] triangles = source.getTriangles();

		int i0 = (int) triangles[faceIndex * 3 + 0];
		int i1 = (int) triangles[faceIndex * 3 + 1];
		int i2 = (int) triangles[faceIndex * 3 + 2];

		Polygon p = null;
		try {
			p = Polygon.fromPoints(
					Arrays.asList(new Vector3d(source.getVertex_X(i0), source.getVertex_Y(i0), source.getVertex_Z(i0)),
							new Vector3d(source.getVertex_X(i1), source.getVertex_Y(i1), source.getVertex_Z(i1)),
							new Vector3d(source.getVertex_X(i2), source.getVertex_Y(i2), source.getVertex_Z(i2))));
		} catch (ColinearPointsException e) {
			// // TODO Auto-generated catch block
			// e.printStackTrace();
		}

		return p;
	}

	private TransformNR getFaceNormalAngles(CSG source, int faceIndex) throws ColinearPointsException {

		long[] triangles = source.getTriangles();

		int i0 = (int) triangles[faceIndex * 3 + 0];
		int i1 = (int) triangles[faceIndex * 3 + 1];
		int i2 = (int) triangles[faceIndex * 3 + 2];

		Vector3d p0 = new Vector3d(source.getVertex_X(i0), source.getVertex_Y(i0), source.getVertex_Z(i0));
		Vector3d p1 = new Vector3d(source.getVertex_X(i1), source.getVertex_Y(i1), source.getVertex_Z(i1));
		Vector3d p2 = new Vector3d(source.getVertex_X(i2), source.getVertex_Y(i2), source.getVertex_Z(i2));

		Vector3d normal = p1.minus(p0).cross(p2.minus(p0)).normalized();

		return TransformFactory.csgToNR(PolygonUtil.calculateNormalTransform(normal));
	}

	// public static Polygon getPolygonFromFaceIndex(int faceIndex, CSG polygons) {
	//
	// try {
	// return polygons.getPolygonByIndex(faceIndex);
	// } catch (Exception e) {
	// Log.error(e);
	// }
	// return null;
	// }

	private Vector3d toV(javafx.geometry.Point3D p) {
		return new Vector3d(p.getX(), p.getY(), p.getZ());
	}

	private Polygon getFaceNormalAngles(TriangleMesh mesh, int faceIndex) {
		ObservableFaceArray faces = mesh.getFaces();
		ObservableFloatArray points = mesh.getPoints();

		int p1Index = faces.get(faceIndex * 6) * 3;
		int p2Index = faces.get(faceIndex * 6 + 2) * 3;
		int p3Index = faces.get(faceIndex * 6 + 4) * 3;

		Point3D p1 = new Point3D(points.get(p1Index), points.get(p1Index + 1), points.get(p1Index + 2));
		Point3D p2 = new Point3D(points.get(p2Index), points.get(p2Index + 1), points.get(p2Index + 2));
		Point3D p3 = new Point3D(points.get(p3Index), points.get(p3Index + 1), points.get(p3Index + 2));

		try {
			// Polygon p =
			// Polygon.fromVector3d(Arrays.asList(toV(p1),toV(p2),toV(p3))).get(0);
			return Polygon.fromPoints(Arrays.asList(toV(p1), toV(p2), toV(p3)));

		} catch (Exception e) {
			e.printStackTrace();
		}

		return null;
	}

	public TransformNR getCurrentAbsolutePose() {
		return currentAbsolutePose;
	}

	public void setCurrentAbsolutePose(TransformNR currentAbsolutePose) {
		if (isPhysicsActive())
			return;
		this.currentAbsolutePose = currentAbsolutePose;
		final long revision = objectPickRevision.get();
		BowlerKernel.runLater(() -> {
			if (isPhysicsActive() || revision != objectPickRevision.get())
				return;
			TransformFactory.nrToAffine(getCurrentAbsolutePose(), getWorkplaneLocation());
		});
	}

	public Runnable getOnSelectEvent() {
		return onSelectEvent;
	}

	public void setOnSelectEvent(Runnable onSelectEvent) {
		if (isPhysicsActive())
			return;
		this.onSelectEvent = onSelectEvent;
	}

	public boolean isClickOnGround() {
		return clickOnGround;
	}

	public void setClickOnGround(boolean clickOnGround) {
		if (isPhysicsActive())
			return;
		this.clickOnGround = clickOnGround && (!active || groundPickEnabled);
	}

	public boolean isClicked() {
		return clicked;
	}

	public void pickPlane(Runnable r, Runnable always, RulerManager ruler) {
		if (isPhysicsActive())
			return;

		// Create work plane placement indicator
		double pointerLen = 5;
		double pointerWidth = 2;
		double pointerHeight = 10;

		CSG indicator = HullUtil
				.hull(Arrays.asList(new Vector3d(0, 0, 0), new Vector3d(pointerLen, 0, 0),
						new Vector3d(pointerWidth, pointerWidth, 0), new Vector3d(0, 0, pointerHeight)))
				.union(HullUtil.hull(Arrays.asList(new Vector3d(0, 0, 0), new Vector3d(0, pointerLen, 0),
						new Vector3d(pointerWidth, pointerWidth, 0), new Vector3d(0, 0, pointerHeight))))
				.setColor(Color.YELLOWGREEN);

		this.setIndicator(Arrays.asList(indicator), new Affine());

		ap.get().setWorkplane(new TransformNR());
		session.updateHandleOrientations(engine.getFlyingCamera().getCamerFrame());
		placeWorkplaneVisualization();

		this.setOnSelectEvent(() -> {
			if (isPhysicsActive())
				return;
			session.submit(() -> {
				if (isPhysicsActive())
					return;
				if (this.isClicked()) {

					if (this.isClickOnGround() || !CaDoodleFile.isWorkplaneNotOrigin(this.getCurrentAbsolutePose())) {
						com.neuronrobotics.sdk.common.Log
								.debug("Ground plane click detected " + this.getCurrentAbsolutePose() + " \nground= "
										+ this.isClickOnGround() + "\nisNotOrigin=" + isWorkplaneNotOrigin());
						ap.get().setWorkplane(new TransformNR());
						ruler.disableRulerMode();
					} else {
						// Move the workplane down from the surface to ensure a solid overlap between
						// the object and the surface
						com.neuronrobotics.sdk.common.Log.debug("Workplane CLick " + this.getCurrentAbsolutePose()
								+ " \nground= " + this.isClickOnGround() + "\nisNotOrigin=" + isWorkplaneNotOrigin());

						TransformNR downset = new TransformNR(0, 0, -Plane.getEPSILON() * 100);
						TransformNR currentAbsolutePose = this.getCurrentAbsolutePose().times(downset);

						ap.get().setWorkplane(currentAbsolutePose);
					}
					placeWorkplaneVisualization();
					r.run();
				} else {
					com.neuronrobotics.sdk.common.Log.debug("Click not regestered ");
				}

				always.run();
			});

		});

		this.activate(true);
	}

	public void placeWorkplaneVisualization() {
		if (isPhysicsActive())
			return;
		if (ap.isOpen())
			engine.placeGrid(ap.get().getWorkplane());
		else
			engine.placeGrid(new TransformNR());
		boolean workplaneNotOrigin = isWorkplaneNotOrigin();
		Log.debug("Placing workplane visualization " + workplaneNotOrigin);

		BowlerKernel.runLater(() -> {
			if (isPhysicsActive())
				return;
			wpPick.setVisible(workplaneNotOrigin);
			TransformNR workplane = ap.isOpen() ? ap.get().getWorkplane() : new TransformNR();
			TransformFactory.nrToAffine(workplane, wpPickPlacement);
		});
	}

	public boolean isWorkplaneNotOrigin() {
		if (!ap.isOpen())
			return false;
		TransformNR w = ap.get().getWorkplane();
		return CaDoodleFile.isWorkplaneNotOrigin(w);
	}


	public void completeObjectPlacement(boolean workplaneInOrigin) {
		if (isPhysicsActive())
			return;
		if (workplaneInOrigin && !isClickOnGround()) {
			ap.get().setWorkplane(getCurrentAbsolutePose());
			setTemporaryPlane();
		}
	}

	public void setTemporaryPlane() {
		if (isPhysicsActive())
			return;
		tempory = true;
	}

	public void clearTemporaryPlane() {
		if (isPhysicsActive())
			return;
		tempory = false;
	}

	public boolean isTemporaryPlane() {
		return tempory;
	}

	public double getIncrement() {
		return snapGridValue;
	}

	public void setIncrement(double snapGridValue) {
		if (isPhysicsActive())
			return;
		this.snapGridValue = snapGridValue;
		if (wpPick != null) {
			BowlerKernel.runLater(() -> {
				if (isPhysicsActive())
					return;
				wpPick.setSnap(snapGridValue);
			});
		}
	}

	public GridHolder getPlacementPlane() {
		return wpPick;
	}

	public Affine getWorkplaneLocation() {
		return workplaneLocation;
	}

	public void setWorkplaneLocation(Affine workplaneLocation) {
		if (isPhysicsActive())
			return;
		this.workplaneLocation = workplaneLocation;
	}

	public void setUpdater(IWorkplaneUpdate updater) {
		if (isPhysicsActive())
			return;
		this.updater = updater;
	}

	public void onCancel(Runnable onCancel) {
		if (isPhysicsActive())
			return;
		this.onCancel = onCancel;
	}

	public boolean isActive() {
		return active;
	}

	public void setPin(TransformNR pinedValue) {
		if (isPhysicsActive())
			return;
		if (pinedValue == null)
			return;
		pinedValue = ap.get().getWorkplane().times(pinedValue);
		this.pinedValue = pinedValue;

		if (updater != null)
			updater.setWorkplaneLocation(ap.get().getWorkplane().inverse().times(pinedValue));
		setCurrentAbsolutePose(pinedValue);
	}
}
