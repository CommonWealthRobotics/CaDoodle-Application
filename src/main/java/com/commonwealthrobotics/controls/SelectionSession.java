package com.commonwealthrobotics.controls;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.WatchEvent;
import java.util.OptionalLong;
import java.util.Optional;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;


import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.robot.RobotCadScriptSession;
import com.commonwealthrobotics.controls.bezier.BezierLoftDiagnostics;
import com.commonwealthrobotics.controls.bezier.BezierLoftPicking;
import com.commonwealthrobotics.controls.bezier.BezierOperationOwnership;
import com.commonwealthrobotics.controls.bezier.BezierParametricSources;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;
import com.commonwealthrobotics.controls.bezier.BezierSliceBindings;
import com.commonwealthrobotics.controls.bezier.BezierSliceControl;
import com.commonwealthrobotics.controls.bezier.BezierHandleController;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.commonwealthrobotics.controls.bezier.BezierHandleControllers;
import com.commonwealthrobotics.controls.bezier.BezierSourceChanges;
import com.commonwealthrobotics.PluginType;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.TimelineManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.fillet.ExtrudeUIManager;
import com.commonwealthrobotics.fillet.FilletUIManager;
import com.commonwealthrobotics.robot.LimbControlManager;
import com.commonwealthrobotics.ColorPaletteController;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerkernel.Bezier3d.IInteractiveUIElementProvider;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.assets.FontSizeManager;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.CaDoodleLoader;
import com.neuronrobotics.bowlerstudio.scripting.DownloadManager;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.*;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.scripting.external.ExternalEditorController;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.FeatureEdgeExtractor;
import com.neuronrobotics.bowlerstudio.threed.SceneStyleConfig;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.bowlerstudio.util.FileChangeWatcher;
import com.neuronrobotics.bowlerstudio.util.IFileChangeListener;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;
import com.neuronrobotics.sdk.common.TickToc;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.MissingManipulatorException;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Vector3d;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import eu.mihosoft.vrl.v3d.parametrics.IParameterChanged;
import eu.mihosoft.vrl.v3d.parametrics.LengthParameter;
import eu.mihosoft.vrl.v3d.parametrics.Parameter;
import eu.mihosoft.vrl.v3d.parametrics.StringParameter;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.scene.DepthTest;
import javafx.scene.Node;
import javafx.scene.PerspectiveCamera;
import javafx.scene.control.Accordion;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import javafx.scene.effect.BlendMode;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.DrawMode;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.text.Font;
import javafx.scene.transform.Affine;
import javafx.scene.transform.NonInvertibleTransformException;
import javafx.scene.transform.Scale;
import javafx.stage.Popup;
import javafx.geometry.HPos;
import javafx.geometry.Point2D;
import javafx.geometry.Point3D;
import javafx.util.Duration;

@SuppressWarnings("unused")
public class SelectionSession implements ICaDoodleStateUpdate {
	private ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
	private ControlSprites controls;
	// Halo meshes are opt-out from the settings screen; volatile because the
	// settings checkbox flips it on the UI thread while display reads it on
	// the operation threads
	private volatile boolean halosEnabled = SceneStyleConfig.getBoolean("halos.enabled", true);
	// Edge tints mark selection and lock: selected shapes get light blue
	// edges, locked shapes purple, and lock wins when both apply
	private static final Color SELECTED_EDGE_COLOR = Color.LIGHTBLUE;
	private static final Color LOCKED_EDGE_COLOR = Color.MEDIUMPURPLE;
	double scaleX = 1.02;
	double scaleY = 1.02;
	double scaleZ = 1.03;

	public class MeshHolder {
		private MeshView display;
		private MeshView halo;
		private Optional<Affine> physicsTransform = Optional.empty();
		public javafx.scene.Group edges = new javafx.scene.Group();
		public Bounds bouds;
		Scale haloScale = new Scale();
		List<FeatureEdgeExtractor.Edge> visibleEdges = null;
		// Whether the built prism geometry uses the highlighted width; written
		// before the build is queued, read by the off-thread builds
		volatile boolean edgeHighlighted = false;

		public MeshHolder(MeshView display, MeshView halo, Bounds bouds) {
			if (display == null || bouds == null)
				throw new NullPointerException("MeshHolder requires a display mesh and bounds");
			this.setDisplay(display);
			this.setHalo(halo);
			this.bouds = bouds;
		}

		public MeshView getHalo() {
			return halo;
		}

		public void setHalo(MeshView halo) {
			removePhysicsTransform(this.halo);
			this.halo = halo;
			applyPhysicsTransform(halo);
		}

		public MeshView getDisplay() {
			return display;
		}

		public void setDisplay(MeshView display) {
			removePhysicsTransform(this.display);
			this.display = display;
			applyPhysicsTransform(display);
		}

		public void setPhysicsTransform(Affine pose) {
			java.util.Objects.requireNonNull(pose, "pose");
			if (physicsTransform.isPresent() && physicsTransform.get() != pose)
				clearPhysicsTransform(physicsTransform.get());
			physicsTransform = Optional.of(pose);
			applyPhysicsTransform(display);
			applyPhysicsTransform(halo);
			applyPhysicsTransform(edges);
		}

		public void clearPhysicsTransform(Affine pose) {
			if (!physicsTransform.isPresent() || physicsTransform.get() != pose)
				return;
			removePhysicsTransform(display);
			removePhysicsTransform(halo);
			removePhysicsTransform(edges);
			physicsTransform = Optional.empty();
		}

		private void applyPhysicsTransform(Node node) {
			if (node != null && physicsTransform.isPresent() && !node.getTransforms().contains(physicsTransform.get()))
				node.getTransforms().add(0, physicsTransform.get());
		}

		private void removePhysicsTransform(Node node) {
			if (node != null && physicsTransform.isPresent())
				node.getTransforms().remove(physicsTransform.get());
		}
	}

	private final HashMap<CSG, MeshHolder> meshes = new HashMap<CSG, MeshHolder>();
	private PauseTransition edgeRebuildTimer;
	private PauseTransition cameraSettleTimer;
	private final double MAX_NUMBER_FILED = 9999;
	private Label shapeConfiguration;
	private Accordion shapeConfigurationBox;
	private AnchorPane shapeConfigurationHolder;
	private GridPane configurationGrid;
	private AnchorPane control3d;
	public BowlerStudio3dEngine engine;
	private LinkedHashSet<CSG> selected = new LinkedHashSet<>();
	private AnchorPane colorPickerHolder;
	private ColorPaletteController colorPaletteController;
	private ComboBox<String> snapGrid;
	private List<Button> buttons;
	private Button ungroupButton;
	private Button groupButton;
	private ImageView showHideImage;
	private List<String> copySetinternal;
	private Button alignButton;
	private volatile long timeSinceLastMove = System.currentTimeMillis();
	private double screenW;
	private double screenH;
	private double zoom;
	private double az;
	private double el;
	private double x;
	private double y;
	private double z;

	private Affine selection = new Affine();
	private Manipulation manipulation = new Manipulation(selection, new Vector3d(1, 1, 0), new TransformNR(),
			this::sendNewWorldPosition, false, false);
	private Point3D startingPosition3D;
	private EventHandler<MouseEvent> mouseMover = event -> {
		if (!isPhysicsActive())
			manipulation.getMouseEvents().handle(event);
	};

	public WorkplaneManager workplane;
	boolean intitialization = false;

	private VBox parametrics;
	private ActiveProject ap = null;
	private Optional<RobotCadScriptSession> robotCadScripts = Optional.empty();
	private HashMap<FileChangeWatcher, CaDoodleOperation> myWatchers = new HashMap<>();
	private Button lockButton;
	private ImageView lockImage;
	// private boolean useButton = false;
	// private Button regenerate = new Button("Re-Generate");
	// private HashMap<String, EventHandler<ActionEvent>> regenEvents = new
	// HashMap<>();
	private boolean showConstituants = false;
	private Button intersectButton;
	private Button xorButton;
	private TimelineManager timeline;
	private RulerManager ruler;
	private Button objectWorkplane;
	private Button dropToWorkplane;
	private boolean isObjectWorkplane = false;
	private TransformNR previousWP;
	private boolean advanced;
	private boolean robotLabOpen = true;
	private Button robotLabDrawer;
	private Runnable updateRobotLab = null;
	private LimbControlManager limbs;
	private boolean regenerating;
	private final List<Runnable> selectionListeners = new CopyOnWriteArrayList<>();
	private final List<Runnable> robotBodyMoveListeners = new CopyOnWriteArrayList<>();
	private final List<Runnable> operationStartListeners = new CopyOnWriteArrayList<>();
	private ProgressIndicator memUsage;
	private boolean resizeLiveMode = false;
	private final Pane overlayPane; // Overlay pane for 2D objects
	private FilletUIManager filletTool = new FilletUIManager();
	private final BezierLoftPicking bezierLoftPicking = new BezierLoftPicking();
	private final BezierSliceBindings bezierSliceBindings = new BezierSliceBindings();
	private final BezierHandleControllers bezierHandleControllers = new BezierHandleControllers();
	private final Map<BezierLoftOperation, BezierSourceChanges> bezierSourceChanges = new java.util.concurrent.ConcurrentHashMap<>();
	private ExtrudeUIManager extrudeManager = new ExtrudeUIManager();

	public boolean isResizeLiveMode() {
		return resizeLiveMode;
	}

	private final LockableHandler lockableMouseMover = new LockableHandler(manipulation.getMouseEvents());
	public volatile Thread timeoutMoveThread = null;
	private volatile boolean applyingMoveOperation;
	// Guards the manipulator mutation, the pending-apply bookkeeping and the
	// session deltas so a queued arrow-key move can not run concurrently with
	// the move-commit thread or with onUpdate's manipulator reset.
	private final Object moveGate = new Object();
	private final ManipulatorBoundsTracker manipulatorBounds = new ManipulatorBoundsTracker();
	private final RobotBodyMovePreview robotBodyPreview = new RobotBodyMovePreview();
	private final ControllerMoveMode controllerMoveMode = new ControllerMoveMode();
	private final LimbBoundsLifecycle limbBounds = new LimbBoundsLifecycle();
	private final EditingControlsVisibility editingControlsVisibility = new EditingControlsVisibility();
	private volatile boolean physicsActive;
	// Reject work from before physics starts, including completions arriving after stop
	private volatile long edgeBuildGeneration;
	private volatile boolean featureEdgeRefreshPending;
	private volatile boolean edgeWidthRefreshPending;
	private final PhysicsObjectVisibility physicsObjectVisibility = new PhysicsObjectVisibility();
	private volatile boolean physicsDisplayRefreshPending;
	private volatile boolean physicsHaloRefreshPending;
	private boolean editingSuppressionRequested;
	private final List<Runnable> physicsModeListeners = new CopyOnWriteArrayList<>();
	private Button renameBtn;
	private Button filletButton;
	private Button extrudeButton;
	private Button hexDistributeButton;
	private Button boltHoleButton;
	private CaDoodleOperation source;
	private volatile TransformNR screenPositionOfLatestMeshClick = null;
	private GridPane materialGrid;
	private TitledPane materialPanel;
	private double sessionDeltaX = 0;
	private double sessionDeltaY = 0;
	private double sessionDeltaZ = 0;
	private Button hullButton;
	private Button bendButton;
	private Button breakUpButton;
	private Button simplifyButton;
	private volatile boolean conversionButtonsAwaitSelection;
	private Button convertToBlenderButton;
	private Button convertToFreeCADButton;
	private Button convertToOpenSCADButton;
	private Button convertToBowlerScriptButton;
	// cached on a background thread like the shapes pallet does, the FX thread
	// must never block on plugin lookup
	private volatile Boolean blenderPluginInstalled;
	private volatile Boolean freecadPluginInstalled;
	private volatile Boolean openscadPluginInstalled;
	private TitledPane shapeConfiguration2;
	private List<Button> convertButtons;;

	@SuppressWarnings("static-access")
	public SelectionSession(BowlerStudio3dEngine e, ActiveProject ap, RulerManager ruler) {
		this.engine = e;
		engine.addListener(camera -> requestCameraSettleUpdate());

		this.ruler = ruler;
		workplane = new WorkplaneManager(ap, engine, this);

		this.overlayPane = engine.getOverlayPane();
		//

		setActiveProject(ap, workplane);
		manipulation.addSaveListener(() -> {

			if (isPhysicsActive() || intitialization)
				return;

			TransformNR globalPose = manipulation.getGlobalPoseInReferenceFrame();
			// com.neuronrobotics.sdk.common.Log.error("Objects Moved! " +
			// globalPose.toSimpleString());
			Thread t;
			try {
				t = commitMove(globalPose, selectedSnapshot());
				try {
					t.join();
				} catch (InterruptedException ex) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				}
			} catch (InvalidLocationMove e1) {
				Log.error(e1);
			}

			getControls().setMode(SpriteDisplayMode.Default);

		});

		manipulation.addEventListener(ev -> {
			if (isPhysicsActive() || intitialization)
				return;

			getControls().setMode(SpriteDisplayMode.MoveXY);
			BowlerKernel.runLater(() -> updateControls());
		});

		Manipulation.setUi(new IInteractiveUIElementProvider() {

			public void runLater(Runnable r) {
				BowlerKernel.runLater(r);
			}

			public TransformNR getCamerFrame() {
				return engine.getFlyingCamera().getCamerFrame();
			}

			public double getCamerDepth() {
				return engine.getFlyingCamera().getZoomDepth();
			}

			@Override
			public PerspectiveCamera getCamera() {
				return engine.getFlyingCamera().getCamera();
			}

		});

		manipulation.setFrameOfReference(() -> ap.get().getWorkplane());
		javafx.event.EventHandler<javafx.scene.transform.TransformChangedEvent> preview = event -> {
			if (isPhysicsActive() || intitialization || !robotBodyPreview.hasTargets())
				return;
			if (!robotBodyPreview.bounds().isPresent()) {
				if (selection.isIdentity() && getControls().getViewRotation().isIdentity())
					return;
				try {
					for (Runnable listener : robotBodyMoveListeners)
						listener.run();
					robotBodyPreview.captureBounds(getSellectedBounds());
				} catch (BoundsComputFailure failure) {
					Log.error(failure);
					return;
				}
			}
			robotBodyPreview.apply(TransformFactory.affineToNr(getControls().getViewRotation())
					.times(TransformFactory.affineToNr(selection)));
		};
		selection.addEventHandler(javafx.scene.transform.TransformChangedEvent.TRANSFORM_CHANGED, preview);
		getControls().getViewRotation().addEventHandler(javafx.scene.transform.TransformChangedEvent.TRANSFORM_CHANGED,
				preview);
		ap.addListener(this);
	}

	public double clamp(double in, double min, double max) {
		return Math.max(min, Math.min(in, max));
	}

	public Point3D sendNewWorldPosition(double screenX, double screenY, double snapGridValue) {

		// Convert to subscene coordinates to remove offsets
		Point2D overlayPaneCoordinates = overlayPane.sceneToLocal(new Point2D(screenX, screenY));

		// Clamp object center for standard and custom work plane
		double clampValue = workplane.isWorkplaneNotOrigin() ? 300 : 600;

		// XY-move: fixed Z in local space
		Point3D wp3d = engine.sceneToWorldFixedZ_WP(overlayPaneCoordinates, startingPosition3D.getZ());
		wp3d = new Point3D(clamp(wp3d.getX(), -clampValue, clampValue), clamp(wp3d.getY(), -clampValue, clampValue),
				clamp(wp3d.getZ(), -clampValue, clampValue));

		return new Point3D(this.manipulation.snapToGrid(wp3d.getX()), this.manipulation.snapToGrid(wp3d.getY()),
				wp3d.getZ());
	}

	public boolean moveLock() {

		for (CSG sel : getSelected())
			if (sel.isMotionLock() || sel.isInGroup())
				return true;

		return false;
	}

	public List<String> selectedSnapshot() {
		ArrayList<String> s = new ArrayList<String>();
		for (CSG c : getSelected())
			s.add(c.getName());

		return s;
	}

	@Override
	public void onUpdate(List<CSG> currentState, CaDoodleOperation source, CaDoodleFile f) {
		if (!ap.isOpen() || ap.get() != f)
			return;
		this.source = source;
		if (isPhysicsActive()) {
			physicsDisplayRefreshPending = true;
			return;
		}
		// TickToc.setEnabled(true);
		TickToc.tic("Start On Update In Selected Session");

		// this.source = source;
		intitialization = true;
		// manipulation.set(0, 0, 0);

		intitialization = false;
		setUpUpdatedParametrics(currentState, source, f);
		refreshBezierSelection();
		displayCurrent(source);

		// TickToc.setEnabled(false);
	}

	public void updateMemoryDisplay() {
		double value = ((double) CaDoodleFile.getFreeMemory()) / 100.0;
		Log.info("Mem=" + value);
		BowlerStudio.runLater(() -> memUsage.setProgress(value));

		// if (value > 0.5 && value < 0.75) { }
	}

	private class LockableHandler implements EventHandler<MouseEvent> {
		private final EventHandler<MouseEvent> delegate;
		private volatile boolean enabled = true;

		LockableHandler(EventHandler<MouseEvent> delegate) {
			this.delegate = delegate;
		}

		void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		@Override
		public void handle(MouseEvent event) {
			if (enabled && !isPhysicsActive())
				delegate.handle(event);
		}
	}

	private Thread myRegenerate(CaDoodleOperation source, IFileChangeListener l, File f) {
		return myRegenerate(source, l, f, () -> {
		});
	}

	private Thread myRegenerate(CaDoodleOperation source, IFileChangeListener l, File f, Runnable beforeRegenerate) {
		if (SplashManager.isVisibleSplash() || ap.get().isOperationRunning()) {
			Log.error("Rejecting regeneration " + l + " spash: " + SplashManager.isVisibleSplash()
					+ " operation running status " + ap.get().isOperationRunning());
			return null;
		}
		if (regenerating)
			return null;

		regenerating = true;
		FileChangeWatcher fileChangeWatcher = null;
		for (FileChangeWatcher w : myWatchers.keySet())
			if (myWatchers.get(w) == source && (f == null || w.getFileToWatch().toPath().equals(f.toPath())))
				fileChangeWatcher = w;

		if (fileChangeWatcher != null) {
			fileChangeWatcher.close();
			myWatchers.remove(fileChangeWatcher);
		}

		com.neuronrobotics.sdk.common.Log.debug("Regenerating from CaDoodle " + source);

		CaDoodleFile boundProject = ap.get();
		Thread tr = new Thread(() -> {
			boolean completed = false;
			try {
				if (!ap.isOpen() || ap.get() != boundProject)
					return;
				boundProject.getCsgDBinstance().saveDatabase();
				beforeRegenerate.run();
				Thread regeneration = ap.regenerateFrom(source);
				if (regeneration == null) {
					SplashManager.closeSplash();
					throw new IllegalStateException("Regeneration was not started");
				}
				regeneration.join();
				completed = true;
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				Log.error(e);
			} catch (Exception e) {
				Log.error(e);
			} finally {
				try {
					if (f != null && l != null && ap.isOpen() && ap.get() == boundProject) {
						FileChangeWatcher watcher = FileChangeWatcher.watch(f);
						myWatchers.put(watcher, source);
						watcher.addIFileChangeListener(l);
					}
				} catch (IOException e) {
					completed = false;
					Log.error(e);
				} finally {
					regenerating = false;
					if (ap.isOpen() && ap.get() == boundProject) {
						if (completed)
							SplashManager.closeSplash();
						else
							SplashManager.closeSplashOnFailure();
					}
				}
			}
		});

		tr.start();
		return tr;
	}

	private void setUpUpdatedParametrics(List<CSG> currentState, CaDoodleOperation source, CaDoodleFile project) {
		if (!ap.isOpen() || ap.get() != project)
			return;
		setUpParametrics(currentState, source);
		for (CalibrationStand stand : BezierParametricSources.indirectlyUpdated(
				new ArrayList<>(project.getOperations()), project.getCurrentIndex(), currentState, source))
			setUpParametrics(currentState, stand);
	}

	private void setUpParametrics(List<CSG> currentState, CaDoodleOperation source) {
		if (source instanceof CalibrationStand) {
			for (BezierLoftOperation loft : ((CalibrationStand) source).getLofts())
				setUpParametrics(currentState, loft, source);
			return;
		}
		setUpParametrics(currentState, source, source);
	}

	private void setUpParametrics(List<CSG> currentState, CaDoodleOperation source,
			CaDoodleOperation regenerationOwner) {
		if (source instanceof Simplify) {
			Simplify simplify = (Simplify) source;
			CSGDatabaseInstance db = ap.get().getCsgDBinstance();
			Set<String> keys = new HashSet<>();
			for (CSG shape : currentState) {
				for (String key : shape.getParameters(db)) {
					if (simplify.ownsParameterKey(key))
						keys.add(key);
				}
			}
			for (String key : keys) {
				db.clearParameterListeners(key);
				db.addParameterListener(key, (name, parameter) -> {
					CaDoodleFile file = ap.get();
					if (!file.isRegenerating() && file.getPercentInitialized() >= 1)
						submit(() -> myRegenerate(source, null, null));
				});
			}
		}

		if (source instanceof AddRobotLimb) {
			try {
				robotCadScripts.get().register(ap.get(), (AddRobotLimb) source);
			} catch (Exception failure) {
				Log.error(failure);
			}
		}

		if (AbstractAddFrom.class.isInstance(source)) {
			AbstractAddFrom s = (AbstractAddFrom) source;
			// com.neuronrobotics.sdk.common.Log.error("Adding A op for "+s.getClass());
			List<String> namesAdded = s.getNamesAddedInThisOperation();
			// com.neuronrobotics.sdk.common.Log.error(namesAdded.size());
			File f = null;
			IFileChangeListener l = null;
			try {
				f = s.getFile();
				if (f != null) {
					File myFile = f;
					CaDoodleFile watchedProject = ap.get();
					l = new IFileChangeListener() {
						@Override
						public void onFileDelete(File fileThatIsDeleted) {
						}

						@Override
						public void onFileChange(File fileThatChanged, @SuppressWarnings("rawtypes") WatchEvent event) {
							if (!ap.isOpen() || ap.get() != watchedProject
									|| !watchedProject.getOperations().contains(regenerationOwner)
									|| (source instanceof BezierLoftOperation && !BezierOperationOwnership
											.ownerOf(watchedProject.getOperations(), (BezierLoftOperation) source)
											.isPresent()))
								return;
							if (source instanceof BezierLoftOperation
									&& !bezierSourceChanges.computeIfAbsent((BezierLoftOperation) source,
											op -> new BezierSourceChanges(myFile.toPath())).changedExternally())
								return;
							com.neuronrobotics.sdk.common.Log.debug("File Change updating " + source.getType());
							Thread tr = source instanceof BezierLoftOperation
									? myRegenerate(regenerationOwner, this, myFile,
											() -> ((BezierLoftOperation) source).reloadSource())
									: myRegenerate(regenerationOwner, this, myFile);
							if (tr != null) {
								try {
									tr.join();
								} catch (InterruptedException e) {
									// TODO Auto-generated catch block
									e.printStackTrace();
								}
							}
						}

					};

					FileChangeWatcher fileChangeWatcher = null;
					for (FileChangeWatcher w : myWatchers.keySet()) {

						if (w.getFileToWatch().toPath().compareTo(f.toPath()) == 0)
							fileChangeWatcher = w;

					}

					if (fileChangeWatcher == null) {
						try {
							FileChangeWatcher w = FileChangeWatcher.watch(f);
							myWatchers.put(w, regenerationOwner);
							w.addIFileChangeListener(l);
						} catch (IOException e) {
							// Auto-generated catch block
							com.neuronrobotics.sdk.common.Log.error(e);
						}
					}
				}
			} catch (NoSuchFileException ex) {
				// thats ok
			}

			if (source instanceof BezierLoftOperation) {
				BezierLoftOperation loft = (BezierLoftOperation) source;
				CaDoodleFile boundFile = ap.get();
				CSGDatabaseInstance db = boundFile.getCsgDBinstance();
				Set<String> keys = new HashSet<>();
				for (CSG shape : currentState)
					for (String key : shape.getParameters(db))
						if (loft.ownsSliceParameterKey(key))
							keys.add(key);
				IFileChangeListener fileListener = l;
				File watchedFile = f;
				for (String key : keys)
					bezierSliceBindings.bind(db, key, loft,
							() -> ap.isOpen() && ap.get() == boundFile && !boundFile.isRegenerating()
									&& !boundFile.isOperationRunning() && boundFile.getPercentInitialized() >= 1
									&& BezierOperationOwnership.ownerOf(boundFile.getOperations(), loft).isPresent(),
							() -> submit(() -> {
								if (ap.isOpen() && ap.get() == boundFile
										&& BezierOperationOwnership.ownerOf(boundFile.getOperations(), loft)
												.filter(owner -> owner == regenerationOwner).isPresent())
									myRegenerate(regenerationOwner, fileListener, watchedFile);
							}));
				if (loft.getEditor().isPresent())
					registerBezierController(loft, regenerationOwner, boundFile, fileListener, watchedFile);
				return;
			}

			for (String nameString : namesAdded) {

				CSG n = null;
				for (CSG c : currentState) {
					if (c.isHide() || c.isInGroup())
						continue;
					if (c.getName().contentEquals(nameString))
						n = c;
				}
				if (n == null)
					continue;

				String name = s.getName();
				// com.neuronrobotics.sdk.common.Log.error("Adding Listeners for " + name);
				// new Exception().printStackTrace();
				CSGDatabaseInstance db = ap.get().getCsgDBinstance();
				Set<String> parameters = n.getParameters(db);
				IFileChangeListener myL = l;
				File myFile = f;
				for (String k : parameters) {
					if (bezierSliceBindings.owns(db, k))
						continue;
					Parameter para = db.get(k);
					// com.neuronrobotics.sdk.common.Log.error("Adding listener to " + k + " on " +
					// nameString);
					db.clearParameterListeners(k);
					db.addParameterListener(k, (name1, p) -> {
						if (LengthParameter.class.isInstance(p)) {
							// new Exception().printStackTrace();
							com.neuronrobotics.sdk.common.Log
									.debug("Value Updating " + p.getName() + " to " + p.getMM());
						}
						CaDoodleFile caDoodleFile = ap.get();
						double percentInitialized = caDoodleFile.getPercentInitialized();
						boolean regenerating = caDoodleFile.isRegenerating();
						if (regenerating || (percentInitialized < 1))
							return;

						submit(() -> {
							// if (useButton)
							// BowlerStudio.runLater(() -> regenerate.setDisable(false));
							// else
							myRegenerate(source, myL, myFile);

						});
					});
				}
			}
		}
	}

	private void registerBezierController(BezierLoftOperation operation, CaDoodleOperation regenerationOwner,
			CaDoodleFile project, IFileChangeListener listener, File file) {
		BezierSourceChanges changes = bezierSourceChanges.computeIfAbsent(operation,
				op -> new BezierSourceChanges(file.toPath()));
		BowlerStudio.runLater(() -> {
			if (!ap.isOpen() || ap.get() != project)
				return;
			bezierHandleControllers.register(operation,
					() -> new BezierHandleController(operation, this, ap, engine, workplane,
							commit -> commitBezierChanges(operation, regenerationOwner, project, listener, file,
									changes, commit)));
			refreshBezierSelection();
		});
	}

	private void commitBezierChanges(BezierLoftOperation operation, CaDoodleOperation regenerationOwner,
			CaDoodleFile project, IFileChangeListener listener, File file, BezierSourceChanges changes,
			Runnable commit) {
		submit(() -> {
			try {
				if (!ap.isOpen() || ap.get() != project || project.isOperationRunning() || project.isRegenerating()
						|| !BezierOperationOwnership.ownerOf(project.getOperations(), operation)
								.filter(owner -> owner == regenerationOwner).isPresent())
					return;
				BezierEditor curve = operation.getEditor().orElse(null);
				Vector3d control1 = curve == null ? null : curve.getControlOne();
				Vector3d control2 = curve == null ? null : curve.getControlTwo();
				boolean generated;
				changes.internalEdit(() -> {
					commit.run();
					Thread regeneration = myRegenerate(regenerationOwner, listener, file);
					if (regeneration == null)
						throw new IllegalStateException("Bezier regeneration was not started");
					try {
						regeneration.join();
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
						throw new IllegalStateException("Bezier regeneration wait interrupted", e);
					}
				});
				java.util.Set<String> outputs = new java.util.HashSet<>(operation.getNamesAddedInThisOperation());
				generated = false;
				for (CSG generatedSolid : project.getStateAtOperation(regenerationOwner))
					generated |= outputs.contains(generatedSolid.getName()) && generatedSolid.getVertCount() > 0
							&& generatedSolid.getTriCount() > 0;
				if (generated)
					return;
				if (curve != null && control1 != null && control2 != null) {
					Log.error("Bezier loft failed to generate; restoring the previous control points");
					try {
						operation.commitControlPoints(control1, control2);
					} catch (Exception failure) {
						throw new IllegalStateException("Bezier rollback could not save the previous control points",
								failure);
					}
					changes.internalEdit(() -> {
						Thread regeneration = myRegenerate(regenerationOwner, listener, file);
						if (regeneration == null)
							throw new IllegalStateException("Bezier rollback regeneration was not started");
						try {
							regeneration.join();
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
							throw new IllegalStateException("Bezier rollback wait interrupted", e);
						}
					});
				}
			} finally {
				BowlerStudio.runLater(() -> {
					if (ap.isOpen() && ap.get() == project) {
						bezierHandleControllers.refresh(operation);
						refreshBezierSelection();
					}
				});
			}
		});
	}

	private void refreshBezierSelection() {
		if (isEditingControlsSuppressed())
			return;
		BowlerStudio.runLater(() -> {
			if (isEditingControlsSuppressed())
				return;
			if (!ap.isOpen()) {
				bezierHandleControllers.clear();
				return;
			}
			CaDoodleFile project = ap.get();
			List<CaDoodleOperation> operations = new ArrayList<>(project.getOperations());
			bezierHandleControllers.retainOperations(operations);
			bezierSourceChanges.keySet()
					.removeIf(operation -> !BezierOperationOwnership.ownerOf(operations, operation).isPresent());
			if (project.isRegenerating() || project.isOperationRunning()) {
				bezierHandleControllers.hide();
				return;
			}
			int applied = Math.min(project.getCurrentIndex(), operations.size());
			bezierHandleControllers.select(selectedSnapshot(), operations.subList(0, applied));
		});
	}


	private void displayCurrent(CaDoodleOperation source) {
		if (isPhysicsActive()) {
			physicsDisplayRefreshPending = true;
			return;
		}

		@SuppressWarnings("unchecked")
		List<CSG> process = (List<CSG>) CaDoodleLoader.filterForDisplay(ap.get(), true);
		// if (ap.get().isRegenerating())
		// return;

		List<CSG> currentState = getCurrentState();
		HashMap<CSG, MeshHolder> transport = new HashMap<CSG, MeshHolder>();
		populateTransport(process, transport);
		if (ModifyLimb.class.isInstance(source)) {
			source.getCaDoodleFile().getBoundsCache().clear();
		}
		// The bounds only feed manipulator centering; a failure to compute them (for
		// example stale robot parts after a kinematics rebuild) must not abort the
		// display update.
		Bounds computed = null;
		if (getSelected().size() > 0) {
			try {
				computed = getSellectedBounds();
			} catch (BoundsComputFailure failure) {
				Log.error("Bounds for manipulator centering unavailable: " + failure.getMessage());
			}
		}
		final Bounds b = computed;
		OperationCompletion.onUiAndWait(() -> {
			if (isPhysicsActive()) {
				physicsDisplayRefreshPending = true;
				return;
			}
			if (isAlignActive() && Align.class.isInstance(source))
				getControls().setMode(SpriteDisplayMode.Align);
			else if (isMirrorActive() && Mirror.class.isInstance(source)) {
				getControls().setMode(SpriteDisplayMode.Mirror);
				onMirror();
			} else
				getControls().setMode(SpriteDisplayMode.Default);

			clearScreen();
			resetManipulator();
			controls.resetManipulator(b);
			for (CSG c : transport.keySet())
				displayCSG(c, transport.get(c));

			requestFeatureEdgeRebuild();
			transport.clear();
			ArrayList<CSG> toRemove = new ArrayList<>();
			List<String> selectedSnapshot = selectedSnapshot();
			selected.clear();
			for (String s : selectedSnapshot) {
				boolean exists = false;
				for (CSG c : currentState) {
					if (c.getName().contentEquals(s) && !c.isInGroup()) {
						addToSelected(c);
					}
				}
			}

			fireSelectionChanged();
			updateControlsDisplayOfSelected();
			updateRobotLab.run();
			TickToc.setEnabled(false);
			TickToc.tic("Update memory display");
			updateMemoryDisplay();
			TickToc.tic("Finish On Update In Selected Session");
			TickToc.toc();
		});

	}

	/**
	 * Builds the displayable mesh holders. A CSG with no mesh, or with bounds that
	 * cannot be computed, is skipped with a named log; one unrenderable part must
	 * not abort the whole display update.
	 */
	void populateTransport(List<CSG> process, HashMap<CSG, MeshHolder> transport) {
		for (CSG c : process) {
			if (c.isHide() || c.isInGroup())
				continue;
			// Halos are opt-in from the settings; skip generating them
			// entirely when unchecked
			MeshView halo = halosEnabled ? c.newMesh(true) : null;
			MeshView meshView = c.newMesh();
			if (meshView == null) {
				Log.error("Skipping " + c.getName() + " in this update: no mesh available");
				continue;
			}
			Bounds bounds = ap.get().getBoundsCache().get(c.getName());
			if (bounds == null) {
				// A cache miss is fillable state; compute the bounds instead of failing
				try {
					bounds = ap.get().getBounds(Arrays.asList(c));
				} catch (BoundsComputFailure failure) {
					Log.error("Skipping " + c.getName() + " in this update: " + failure.getMessage());
					continue;
				}
			}
			transport.put(c, new MeshHolder(meshView, halo, bounds));
		}
	}

	public void clearScreen() {

		if (getMeshes() == null)
			return;
		BowlerStudio.runLater(() -> {
			manipulatorBounds.clear();
			for (CSG c : getMeshes().keySet()) {
				MeshHolder meshHolder = getMeshes().get(c);
				engine.removeUserNode(meshHolder.getDisplay());
				engine.removeUserNode(meshHolder.edges);
				try {
					engine.removeUserNode(meshHolder.getHalo());
				} catch (Exception ex) {
					Log.error(ex);
				}
			}
			getMeshes().clear();
		});
	}

	private static void addEdgePoint(List<Float> points, Point3D point) {
		points.add((float) point.getX());
		points.add((float) point.getY());
		points.add((float) point.getZ());
	}

	private static void addEdgeFace(List<Integer> faces, int a, int b, int c) {
		faces.add(a);
		faces.add(0);
		faces.add(b);
		faces.add(0);
		faces.add(c);
		faces.add(0);
	}

	private static void addEdgePrism(List<Float> points, List<Integer> faces, FeatureEdgeExtractor.Edge edge,
			Point3D cameraPosition, double radius) {

		Point3D a = new Point3D(edge.a.x, edge.a.y, edge.a.z);
		Point3D b = new Point3D(edge.b.x, edge.b.y, edge.b.z);
		Point3D direction = b.subtract(a);

		if (direction.magnitude() < 1e-9)
			return;

		direction = direction.normalize();

		Point3D midpoint = a.midpoint(b);
		Point3D toCamera = cameraPosition.subtract(midpoint);
		Point3D u = direction.crossProduct(toCamera);

		if (u.magnitude() < 1e-9) {
			Point3D reference = Math.abs(direction.getY()) < 0.9 ? new Point3D(0, 1, 0) : new Point3D(1, 0, 0);
			u = direction.crossProduct(reference);
		}

		u = u.normalize().multiply(radius);
		Point3D v = direction.crossProduct(u).normalize().multiply(radius);

		Point3D[] ringA = {a.add(u).add(v), a.add(u).subtract(v), a.subtract(u).subtract(v), a.subtract(u).add(v)};
		Point3D[] ringB = {b.add(u).add(v), b.add(u).subtract(v), b.subtract(u).subtract(v), b.subtract(u).add(v)};

		int base = points.size() / 3;

		for (Point3D point : ringA)
			addEdgePoint(points, point);

		for (Point3D point : ringB)
			addEdgePoint(points, point);

		for (int i = 0; i < 4; i++) {
			int j = (i + 1) % 4;
			addEdgeFace(faces, base + i, base + j, base + 4 + j);
			addEdgeFace(faces, base + i, base + 4 + j, base + 4 + i);
		}

		addEdgeFace(faces, base, base + 2, base + 1);
		addEdgeFace(faces, base, base + 3, base + 2);
		addEdgeFace(faces, base + 4, base + 5, base + 6);
		addEdgeFace(faces, base + 4, base + 6, base + 7);
	}

	// Snapshot highlighting before queuing; do not read the selected set during builds
	private javafx.scene.Group buildFeatureEdgeGroup(CSG csg, List<FeatureEdgeExtractor.Edge> visibleEdges,
			boolean highlighted, long generation) {
		javafx.scene.Group group = new javafx.scene.Group();
		if (!canBuildEdges(generation))
			return group;
		group.setMouseTransparent(true);
		group.setDepthTest(DepthTest.ENABLE);

		if (!SceneStyleConfig.getBoolean("edges.enabled", true))
			return group;

		if (visibleEdges == null || visibleEdges.isEmpty())
			return group;

		VirtualCameraMobileBase camera = engine.getVirtualcam();
		TransformNR cameraPose = camera.getCamerFrame().times(new TransformNR(0, 0, camera.getZoomDepth()));
		Point3D cameraPosition = new Point3D(cameraPose.getX(), cameraPose.getY(), cameraPose.getZ());

		double[][] cameraRotation = cameraPose.getRotation().getRotationMatrix();
		Point3D cameraForward = new Point3D(cameraRotation[0][2], cameraRotation[1][2], cameraRotation[2][2]);

		TriangleMesh mesh = new TriangleMesh();
		MeshView view = createFeatureEdgeView(csg, mesh);
		javafx.scene.transform.Transform localToWorld = view.getLocalToParentTransform();
		Point3D localCameraPosition;
		try {
			localCameraPosition = localToWorld.inverseTransform(cameraPosition);
		} catch (NonInvertibleTransformException e) {
			throw new IllegalStateException("Non-invertible feature-edge manipulator for " + csg.getName(), e);
		}

		String widthMode = SceneStyleConfig.getString("edges.widthMode", "screen");
		boolean screenWidth = !"world".equalsIgnoreCase(widthMode);

		// Selection/lock tints and a thicker line share one highlight flag so
		// both swap atomically with the geometry rebuild
		double widthMultiplier = highlighted ? highlightWidthMultiplier() : 1.0;
		double widthPx = Math.max(0.1, SceneStyleConfig.getDouble("edges.widthPx", 1.6)) * widthMultiplier;
		double worldRadius = Math.max(0.001, SceneStyleConfig.getDouble("edges.radius", 0.15)) * widthMultiplier;
		double screenRadiusPerDepth = 0.0;

		if (screenWidth) {
			double cx = 0;
			double cy = 0;
			double cz = 0;
			int count = 0;

			for (FeatureEdgeExtractor.Edge edge : visibleEdges) {
				if (!canBuildEdges(generation))
					return group;
				cx += edge.a.x + edge.b.x;
				cy += edge.a.y + edge.b.y;
				cz += edge.a.z + edge.b.z;
				count += 2;
			}

			// Projection uses world positions; prism vertices stay local to the manipulator
			Point3D center = localToWorld.transform(cx / count, cy / count, cz / count);
			double centerDepth = Math.max(0.1, center.subtract(cameraPosition).dotProduct(cameraForward));
			double centerRadius = Math.max(0.0001, engine.screenToSceneMMscale(center) * widthPx * 0.5);

			screenRadiusPerDepth = centerRadius / centerDepth;
		}

		List<Float> points = new ArrayList<>();
		List<Integer> faces = new ArrayList<>();

		for (FeatureEdgeExtractor.Edge edge : visibleEdges) {
			if (!canBuildEdges(generation))
				return group;
			double radius = worldRadius;

			if (screenWidth) {
				Point3D midpoint = localToWorld.transform((edge.a.x + edge.b.x) / 2.0, (edge.a.y + edge.b.y) / 2.0,
						(edge.a.z + edge.b.z) / 2.0);
				double depth = Math.max(0.1, midpoint.subtract(cameraPosition).dotProduct(cameraForward));
				radius = Math.max(0.0001, screenRadiusPerDepth * depth);
			}

			addEdgePrism(points, faces, edge, localCameraPosition, radius);
		}

		if (points.isEmpty())
			return group;

		float[] pointArray = new float[points.size()];
		for (int i = 0; i < points.size(); i++)
			pointArray[i] = points.get(i);

		int[] faceArray = new int[faces.size()];
		for (int i = 0; i < faces.size(); i++)
			faceArray[i] = faces.get(i);

		mesh.getPoints().setAll(pointArray);
		mesh.getTexCoords().setAll(0f, 0f);
		mesh.getFaces().setAll(faceArray);

		PhongMaterial material = new PhongMaterial(highlighted ? highlightEdgeColor() : defaultEdgeColor());
		material.setSpecularColor(Color.BLACK);

		view.setMaterial(material);
		view.setCullFace(CullFace.NONE);
		view.setMouseTransparent(true);
		view.setDepthTest(DepthTest.ENABLE);

		group.getChildren().add(view);
		return group;
	}

	static MeshView createFeatureEdgeView(CSG csg, TriangleMesh mesh) {
		MeshView view = new MeshView(mesh);
		if (csg.hasManipulator()) {
			try {
				view.getTransforms().add(csg.getManipulator());
			} catch (MissingManipulatorException e) {
				throw new IllegalStateException("Missing feature-edge manipulator for " + csg.getName(), e);
			}
		}
		return view;
	}

	private static Color defaultEdgeColor() {
		double brightness = SceneStyleConfig.clamp01(SceneStyleConfig.getDouble("edges.brightness", 0.0));
		return Color.color(brightness, brightness, brightness);
	}

	// Lock wins over selection so locked shapes stay recognizable
	private static Color highlightEdgeColor() {
		return LOCKED_EDGE_COLOR;
	}

	// Selection and lock tint overrides for the edge lines
	private Color edgeColorFor(CSG csg) {
		if (csg.isLock())
			return LOCKED_EDGE_COLOR;
		if (isSelected(csg))
			return SELECTED_EDGE_COLOR;
		return defaultEdgeColor();
	}

	private boolean isEdgeHighlighted(CSG csg) {
		return csg.isLock() || isSelected(csg);
	}

	// Settings-driven highlight thickness; clamped like the settings field is
	private double highlightWidthMultiplier() {
		return Math.max(1.0, Math.min(4.0, SceneStyleConfig.getDouble("edges.highlightWidthMultiplier", 1.8)));
	}

	// FX-thread tint of the prism meshes inside the holder's edge group
	private void applyEdgeColorNow(MeshHolder holder, CSG csg) {
		if (holder.edges == null)
			return;
		Color color = edgeColorFor(csg);
		for (javafx.scene.Node node : holder.edges.getChildren()) {
			if (node instanceof MeshView) {
				PhongMaterial material = (PhongMaterial) ((MeshView) node).getMaterial();
				if (material != null)
					material.setDiffuseColor(color);
			}
		}
	}

	// Applies the color for the new selection/lock state and rebuilds the
	// prism geometry when the highlighted width differs from what is shown;
	// no-ops when the state did not actually change so bulk reselections
	// do not trigger a rebuild storm
	private void styleEdgesForStateChange(MeshHolder holder, CSG csg) {
		BowlerStudio.runLater(() -> {
			boolean highlighted = isEdgeHighlighted(csg);
			if (holder.edgeHighlighted == highlighted)
				return;
			holder.edgeHighlighted = highlighted;
			applyEdgeColorNow(holder, csg);
			requestEdgeWidthRebuild(csg, holder);
		});
	}

	// Convergence sweep over every displayed shape: an operation can drop a
	// shape from the selection without going through removeSelected, so the
	// highlight has to be re-derived from the current state, not just toggled
	// at the edges of a transition
	private void restyleAllEdges() {
		for (Map.Entry<CSG, MeshHolder> entry : getMeshes().entrySet())
			styleEdgesForStateChange(entry.getValue(), entry.getKey());
	}

	private boolean canBuildEdges(long generation) {
		return !isPhysicsActive() && edgeBuildGeneration == generation;
	}

	private void requestFeatureEdgeRebuild() {
		featureEdgeRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation))
			return;
		if (!ap.get().isInitialized())
			return;
		if (!SceneStyleConfig.getBoolean("edges.enabled", true))
			return;
		BowlerStudio.runLater(() -> {
			if (!canBuildEdges(generation))
				return;
			double delayMs = SceneStyleConfig.getDouble("edges.sceneSettleDelayMs", 500.0);

			if (edgeRebuildTimer == null) {
				edgeRebuildTimer = new PauseTransition();
				edgeRebuildTimer.setOnFinished(event -> rebuildFeatureEdges());
			}

			edgeRebuildTimer.setDuration(Duration.millis(Math.max(0.0, delayMs)));
			edgeRebuildTimer.playFromStart();
		});
	}

	/**
	 * Camera-dependent view state: Bezier handle size/orientation and screen-space
	 * hairline widths. Both are re-derived once the camera stops, not per frame.
	 */
	private void requestCameraSettleUpdate() {
		edgeWidthRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation))
			return;
		BowlerStudio.runLater(() -> {
			if (!canBuildEdges(generation))
				return;
			double delayMs = SceneStyleConfig.getDouble("edges.cameraSettleDelayMs", 120.0);

			if (cameraSettleTimer == null) {
				cameraSettleTimer = new PauseTransition();
				cameraSettleTimer.setOnFinished(event -> {
					if (isPhysicsActive())
						return;
					if (engine.isMoving((long) delayMs)) {
						requestCameraSettleUpdate();
					} else {
						BowlerStudio.runLater(() -> {
							if (!isEditingControlsSuppressed())
								bezierHandleControllers.updateControls();
						});
						refreshFeatureEdgeWidths();
					}
				});
			}

			cameraSettleTimer.setDuration(Duration.millis(Math.max(0.0, delayMs)));
			cameraSettleTimer.playFromStart();
		});
	}

	private void rebuildFeatureEdges() {
		featureEdgeRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation))
			return;
		if (!SceneStyleConfig.getBoolean("edges.enabled", true)) {
			clearFeatureEdges();
			return;
		}
		if (!ap.get().isInitialized())
			return;
		List<Map.Entry<CSG, MeshHolder>> current = new ArrayList<>(getMeshes().entrySet());
		submit(() -> {
			for (Map.Entry<CSG, MeshHolder> entry : current) {
				if (!canBuildEdges(generation))
					return;
				CSG csg = entry.getKey();
				MeshHolder holder = entry.getValue();
				if (holder.edges == null)
					continue;
				List<FeatureEdgeExtractor.Edge> visibleEdges = FeatureEdgeExtractor.extract(csg,
						SceneStyleConfig.getDouble("edges.angleDegrees", 35.0),
						SceneStyleConfig.getDouble("edges.topologyPrecision", 0.00001),
						SceneStyleConfig.getDouble("edges.stitchTolerance", 0.002));
				if (!canBuildEdges(generation))
					return;
				BowlerStudio.runLater(() -> {
					if (!canBuildEdges(generation) || getMeshes().get(csg) != holder)
						return;
					javafx.scene.Group rebuilt = buildFeatureEdgeGroup(csg, visibleEdges, holder.edgeHighlighted,
							generation);
					if (!canBuildEdges(generation))
						return;
					holder.visibleEdges = visibleEdges;
					holder.edges.getChildren().setAll(rebuilt.getChildren());
					applyEdgeColorNow(holder, csg);
				});
			}
			BowlerStudio.runLater(() -> {
				if (canBuildEdges(generation))
					featureEdgeRefreshPending = false;
			});
		});
	}

	private void requestEdgeWidthRebuild(CSG csg, MeshHolder holder) {
		edgeWidthRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation) || !SceneStyleConfig.getBoolean("edges.enabled", true))
			return;
		submit(() -> {
			if (!canBuildEdges(generation) || holder.edges == null)
				return;
			List<FeatureEdgeExtractor.Edge> visibleEdges = holder.visibleEdges;
			if (visibleEdges == null)
				return;
			javafx.scene.Group rebuilt = buildFeatureEdgeGroup(csg, visibleEdges, holder.edgeHighlighted, generation);
			BowlerStudio.runLater(() -> {
				if (!canBuildEdges(generation) || getMeshes().get(csg) != holder || holder.edges == null)
					return;
				holder.edges.getChildren().setAll(rebuilt.getChildren());
				applyEdgeColorNow(holder, csg);
			});
		});
	}

	private void refreshFeatureEdgeWidths() {
		edgeWidthRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation) || !SceneStyleConfig.getBoolean("edges.enabled", true))
			return;
		List<Map.Entry<CSG, MeshHolder>> current = new ArrayList<>(getMeshes().entrySet());
		submit(() -> {
			List<Runnable> updates = new ArrayList<>();
			for (Map.Entry<CSG, MeshHolder> entry : current) {
				if (!canBuildEdges(generation))
					return;
				CSG csg = entry.getKey();
				MeshHolder holder = entry.getValue();
				if (holder.edges == null || holder.visibleEdges == null)
					continue;
				javafx.scene.Group rebuilt = buildFeatureEdgeGroup(csg, holder.visibleEdges, holder.edgeHighlighted,
						generation);
				updates.add(() -> {
					if (!canBuildEdges(generation) || getMeshes().get(csg) != holder || holder.edges == null)
						return;
					holder.edges.getChildren().setAll(rebuilt.getChildren());
					applyEdgeColorNow(holder, csg);
				});
			}
			BowlerStudio.runLater(() -> {
				if (!canBuildEdges(generation))
					return;
				for (Runnable update : updates)
					update.run();
				if (canBuildEdges(generation))
					edgeWidthRefreshPending = false;
			});
		});
	}

	private void displayCSG(CSG c, MeshHolder holder) {

		MeshView meshView = holder.getDisplay();
		MeshView halo = holder.getHalo();
		Bounds b = holder.bouds;

		javafx.scene.Group edges = new javafx.scene.Group();
		edges.setMouseTransparent(true);
		edges.setDepthTest(javafx.scene.DepthTest.ENABLE);
		holder.edges = edges;
		double haloDistance = 1;

		TransformNR wp = getWorkplane();
		TransformNR center = new TransformNR(b.getCenterX(), b.getCenterY(), b.getCenterZ());
		TransformNR wpCentered = wp.times(center);
		double cx = wpCentered.getX();
		double cy = wpCentered.getY();
		double cz = wpCentered.getZ();
		Affine manip = new Affine();
		if (c.hasManipulator()) {
			try {
				manip = c.getManipulator();
			} catch (MissingManipulatorException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		}
		if (halo != null) {
			setStandardHaloScale(holder);

			holder.haloScale.setPivotX(cx);
			holder.haloScale.setPivotY(cy);
			holder.haloScale.setPivotZ(cz);

			halo.getTransforms().setAll(holder.haloScale, manip);
			holder.applyPhysicsTransform(halo);
			halo.setMouseTransparent(true);
			PhongMaterial haloMat = (PhongMaterial) halo.getMaterial();

			Color value = new Color(0, 0.95, 0.95, 0.45);
			if (c.isLock())
				value = new Color(0, 0, 0.95, 0.45);
			haloMat.setDiffuseColor(value);
			haloMat.setSpecularColor(value);
			halo.setCullFace(CullFace.BACK);
			halo.setDrawMode(DrawMode.FILL);
			halo.setDepthTest(DepthTest.ENABLE);
			halo.setBlendMode(BlendMode.SRC_OVER);
			halo.setVisible(!isEditingControlsSuppressed() && isSelected(c));
		}
		// Seed the highlight gate so the first edge build uses the highlighted
		// width for already-selected or locked shapes
		holder.edgeHighlighted = isEdgeHighlighted(c);

		if (c.isHole()) {
			PhongMaterial pm = (PhongMaterial) meshView.getMaterial();
			pm.setDiffuseColor(new Color(0.25, 0.25, 0.25, 0.55));
			pm.setSpecularColor(new Color(0.55, 0.55, 0.55, 1));
			meshView.setCullFace(CullFace.BACK);
			meshView.setDrawMode(DrawMode.FILL);
			meshView.setDepthTest(DepthTest.ENABLE);
			meshView.setBlendMode(BlendMode.SRC_OVER);
		} else {
			PhongMaterial phongMaterial = (PhongMaterial) meshView.getMaterial();
			Color diffuseColor = phongMaterial.getDiffuseColor();
			diffuseColor = Color.color(diffuseColor.getRed(), diffuseColor.getGreen(), diffuseColor.getBlue(),
					diffuseColor.getOpacity());
			phongMaterial.setDiffuseColor(diffuseColor);
			double red = diffuseColor.getRed() + 0.1;
			double green = diffuseColor.getGreen() + 0.1;
			double blue = diffuseColor.getBlue() + 0.1;
			phongMaterial.setSpecularColor(Color.color(red > 1 ? 1 : red, green > 1 ? 1 : green, blue > 1 ? 1 : blue,
					diffuseColor.getOpacity()));
			meshView.setCullFace(CullFace.BACK);
		}
		if (c.isWireFrame())
			meshView.setDrawMode(DrawMode.LINE);
		else
			meshView.setDrawMode(DrawMode.FILL);
		// meshView.setViewOrder(0);
		engine.addUserNode(meshView);
		engine.addUserNode(edges);
		if (halo != null)
			engine.addUserNode(halo);
		getMeshes().put(c, holder);
		if (c.hasManipulator()) {
			CaDoodleFile file = ap.get();
			manipulatorBounds.track(manip, () -> {
				if (isPhysicsActive())
					return;
				final OptionalLong revision = limbBounds.preview();
				submit(() -> {
					if (isPhysicsActive() || !ap.isOpen() || ap.get() != file || getMeshes().get(c) != holder)
						return;
					file.getBoundsCache().remove(c.getName());
					if (revision.isPresent() && limbBounds.accepts(revision.getAsLong(), false))
						updateControls();
				});
			});
		}

		// Allow move on first click for unlocked meshes only
		if (!c.isLock() && !c.isMotionLock() && !c.isInGroup())
			meshView.addEventFilter(MouseEvent.ANY, lockableMouseMover);

		setUpControls(meshView, c);
	}

	private void setStandardHaloScale(MeshHolder holder) {
		holder.haloScale.setX(scaleX);
		holder.haloScale.setY(scaleY);
		holder.haloScale.setZ(scaleZ);
	}

	// Styles and attaches a lazily generated halo (settings re-enable path);
	// mirrors the inline block in displayCSG
	private void setUpHalo(MeshHolder holder, CSG c) {
		MeshView halo = holder.getHalo();
		Bounds b = holder.bouds;
		TransformNR wp = getWorkplane();
		TransformNR center = new TransformNR(b.getCenterX(), b.getCenterY(), b.getCenterZ());
		TransformNR wpCentered = wp.times(center);
		setStandardHaloScale(holder);
		holder.haloScale.setPivotX(wpCentered.getX());
		holder.haloScale.setPivotY(wpCentered.getY());
		holder.haloScale.setPivotZ(wpCentered.getZ());
		Affine manip = new Affine();
		if (c.hasManipulator()) {
			try {
				manip = c.getManipulator();
			} catch (MissingManipulatorException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		}
		halo.getTransforms().setAll(holder.haloScale, manip);
		holder.applyPhysicsTransform(halo);
		halo.setMouseTransparent(true);
		PhongMaterial haloMat = (PhongMaterial) halo.getMaterial();
		Color value = new Color(0, 0.95, 0.95, 0.45);
		if (c.isLock())
			value = new Color(0, 0, 0.95, 0.45);
		haloMat.setDiffuseColor(value);
		haloMat.setSpecularColor(value);
		halo.setCullFace(CullFace.BACK);
		halo.setDrawMode(DrawMode.FILL);
		halo.setDepthTest(DepthTest.ENABLE);
		halo.setBlendMode(BlendMode.SRC_OVER);
		halo.setVisible(!isEditingControlsSuppressed() && isSelected(c));
	}

	private void setUpControls(MeshView meshView, CSG name) {

		if (name == null)
			throw new RuntimeException("Name can not be null");

		meshView.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
			if (isPhysicsActive()) {
				MeshHolder displayed = meshes.get(name);
				if (event.getButton() == MouseButton.PRIMARY && displayed != null
						&& displayed.getDisplay() == meshView) {
					DisplayedMeshFocus.worldPoint(meshView, event.getPickResult()).ifPresent(point -> {
						screenPositionOfLatestMeshClick = new TransformNR(point.getX(), point.getY(), point.getZ());
						setKeyBindingFocus();
						event.consume();
					});
				}
				return;
			}
			screenPositionOfLatestMeshClick = null;
			if (workplane.isActive()) {
				workplane.doClickEvent(event);
				return;
			}
			if (event.getButton() == MouseButton.PRIMARY) {

				if (event.isShiftDown()) {
					if (isSelected(name))
						removeSelected(name);
					else
						addToSelected(name);
				} else if (!isSelected(name)) {
					clearInternalSelection();
					addToSelected(name);
				}

				fireSelectionChanged();
				if (getMode() != SpriteDisplayMode.Align)
					setMode(SpriteDisplayMode.Default);

				updateRobotLab.run();
				updateControlsDisplayOfSelected();

				javafx.scene.Node pickedNode = event.getPickResult().getIntersectedNode();
				if (pickedNode == meshView) {
					Log.debug("Setup Move Starting point");

					TransformNR wp = ap.get().getWorkplane();
					TransformNR screenLocation = poseFromMeshClick(event);
					// pickInteractionToPose returns world space and applies the
					// source CSG's manipulator exactly once; composing it again
					// here would double the manipulator's offset
					screenPositionOfLatestMeshClick = screenLocation;
					TransformNR wpLocal = wp.inverse().times(screenPositionOfLatestMeshClick);
					startingPosition3D = new Point3D(wpLocal.getX(), wpLocal.getY(), wpLocal.getZ());
					manipulation.setStartingWorkplanePosition(
							new Point3D(manipulation.snapToGrid(startingPosition3D.getX()),
									manipulation.snapToGrid(startingPosition3D.getY()),
									manipulation.snapToGrid(startingPosition3D.getZ())));
				} else {
					Log.debug("NOT Setup Move Starting point because " + pickedNode + " is not " + meshView);
				}

				List<CSG> heightSelection = getCurrentStateSelected();
				if (!heightSelection.isEmpty())
					submit(() -> {
						try {
							if (isPhysicsActive())
								return;
							double height = getSellectedBounds(heightSelection).getTotalZ();
							BowlerStudio.runLater(() -> {
								if (!isPhysicsActive() && heightSelection.equals(getCurrentStateSelected()))
									getControls().setObjectHeight(height);
							});
						} catch (BoundsComputFailure ex) {
							Log.error(ex);
						}
					});
				event.consume();
			}
		});
	}

	private void addToSelected(CSG name) {
		if (isPhysicsActive())
			return;
		if (name.isInGroup()) {
			Log.error(new Exception("Selected an object in a group"));
			return;
		}
		selected.add(name);
		MeshHolder meshHolder = meshes.get(name);
		if (meshHolder != null) {
			if (meshHolder.getHalo() != null)
				BowlerStudio.runLater(
						() -> meshHolder.getHalo().setVisible(!isEditingControlsSuppressed() && isSelected(name)));
			styleEdgesForStateChange(meshHolder, name);
		}
	}

	private boolean isSelected(CSG target) {
		if (target == null)
			return false;
		for (CSG selectedCsg : getSelected()) {
			if (selectedCsg.getName().contentEquals(target.getName()))
				return true;
		}
		return false;
	}

	private void removeSelected(CSG target) {
		if (isPhysicsActive())
			return;
		if (target == null)
			return;
		Iterator<CSG> iterator = getSelected().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().getName().contentEquals(target.getName()))
				iterator.remove();
		}
		MeshHolder meshHolder = meshes.get(target);
		if (meshHolder != null) {
			if (meshHolder.getHalo() != null)
				BowlerStudio.runLater(() -> meshHolder.getHalo().setVisible(false));
			styleEdgesForStateChange(meshHolder, target);
		}
	}

	public void updateControlsDisplayOfSelected() {
		if (isEditingControlsSuppressed())
			return;
		// submit(() -> {
		List<CSG> cs = getCurrentState();
		BowlerStudio.runLater(() -> UpdateUIControls(cs));
		// });
	}

	private void UpdateUIControls(List<CSG> cs) {
		if (isEditingControlsSuppressed())
			return;
		hideHalos();
		restyleAllEdges();
		resetSelectedCSGsFromCurrentState(cs);
		getControls().selectionChanged(getSelected());

		timeline.updateSelected(getSelected());
		TickToc.tic("Start UpdateUIControls");
		GridPane gp = new GridPane(5, 5);

		int line = 0;
		parametrics.getChildren().clear();
		parametrics.getChildren().add(gp);

		parametrics.setDisable(false);
		int width = 150;
		int c1Width = 80;
		gp.setPrefWidth(width + c1Width);
		// gp.setMaxWidth(width+c1Width);

		ColumnConstraints col0 = new ColumnConstraints();
		col0.setHgrow(Priority.NEVER);
		col0.setMinWidth(c1Width);
		col0.setPrefWidth(c1Width);
		col0.setMaxWidth(c1Width);
		ColumnConstraints col1 = new ColumnConstraints();
		col1.setMinWidth(width);
		col1.setHgrow(Priority.SOMETIMES);

		gp.getColumnConstraints().setAll(col0, col1);
		if (getSelected().size() > 0) {
			dropToWorkplane.setDisable(false);
			if (objectWorkplane != null)
				objectWorkplane.setDisable(getSelected().size() != 1);
			if (!com.commonwealthrobotics.MainController.isSuppressionMode())
				shapeConfiguration2.setExpanded(true);
			shapeConfigurationHolder.getChildren().clear();
			shapeConfigurationHolder.getChildren().add(shapeConfigurationBox);
			CSG set = ((CSG) getSelected().toArray()[0]);

			if (set == null)
				return;

			Color value = set.getColor();
			if (colorPaletteController != null) {
				colorPaletteController.setCurrentColor(value);
			}
			showButtons();
			updateShowHideButton();
			updateLockButton();

			for (CSG c : cs) {
				MeshHolder meshHolder = getMeshes().get(c);

				if (meshHolder != null) {
					MeshView meshView = meshHolder.getDisplay();
					meshView.getTransforms().remove(selection);
					meshView.getTransforms().remove(getControls().getViewRotation());

					if (meshHolder.edges != null) {
						meshHolder.edges.getTransforms().remove(selection);
						meshHolder.edges.getTransforms().remove(getControls().getViewRotation());
					}

					meshView.removeEventFilter(MouseEvent.ANY, mouseMover);
				}
			}

			TransformFactory.nrToAffine(new TransformNR(), selection);
			TransformFactory.nrToAffine(new TransformNR(), getControls().getViewRotation());
			boolean lockMove = moveLock();
			List<String> selectedSnapshot = selectedSnapshot();
			boolean controllerMove = controllerMoveMode.matches(selectedSnapshot);
			for (CSG c : getSelectedCSG(selectedSnapshot)) {
				MeshHolder meshHolder = getMeshes().get(c);
				if (meshHolder != null) {
					MeshView meshView = meshHolder.getDisplay();
					if (!robotBodyPreview.handles(c)) {
						ControllerMovePreview.attach(meshView, getControls().getViewRotation(), selection,
								controllerMove);
						if (meshHolder.edges != null)
							ControllerMovePreview.attach(meshHolder.edges, getControls().getViewRotation(), selection,
									controllerMove);
					}

					if (!c.isLock() && !c.isMotionLock() && !c.isInGroup())
						meshView.addEventFilter(MouseEvent.ANY, mouseMover);
				}
			}

			manipulation.setUnlocked(!lockMove);
			String name = ap.getTranslation("shapes") + " (" + getSelected().size() + ")";
			List<CSG> csgs = getSelectedCSG(selectedSnapshot);

			if (csgs.size() == 1) {
				name = csgs.get(0).getUserDefinedName();
				renameBtn.setVisible(ap.isAdvancedMode());
			} else
				renameBtn.setVisible(false);
			shapeConfiguration.setText(name);

			if ((selectedSnapshot.size() == 1) && (csgs.size() > 0)) {
				CSG sel = csgs.get(0);
				List<String> sortedList = new ArrayList<>(sel.getParameters(ap.get().getCsgDBinstance()));
				Collections.sort(sortedList);
				int numCadParaams = 0;
				for (String key : sortedList) {
					if (BezierLoftOperation.isSliceParameterKey(key) || Simplify.isParameterKey(key)
							|| (key.contains("CaDoodle") && key.contains(sel.getName().split("_")[0]))) {
						numCadParaams++;
						String[] parts = key.split("_");
						String text = parts[parts.length - 1];
						if (key.contains("CubeGeneration_Y"))
							text = "X";
						if (key.contains("CubeGeneration_X"))
							text = "Y";
						if (BezierLoftOperation.isSliceParameterKey(key))
							text = ap.getTranslation("bezier.slices");
						Label e = new Label(text);
						e.setMinWidth(40);
						gp.add(e, 0, line);

						Parameter para = ap.get().getCsgDBinstance().get(key);

						if (BezierLoftOperation.isSliceParameterKey(key)) {
							ComboBox<Integer> choices = BezierSliceControl.create(para, this::setKeyBindingFocus);
							choices.setMinWidth(width);
							choices.setAccessibleText(text);
							e.setLabelFor(choices);
							gp.add(choices, 1, line);
						} else if (StringParameter.class.isInstance(para)) {
							ArrayList<String> opts = para.getOptions();
							if (opts.size() > 0)
								setUpComboBoxParametrics(gp, line, text, para, opts, width);
							else {
								File file = new File(para.getStrValue());
								boolean exists = file.exists();
								if (exists)
									setUpFileBox(gp, line, text, para, width, file);
								else
									setUpTextBoxEnterData(gp, line, text, para, width);
							}
						} else {
							if (para != null)
								setUpNumberChoices(gp, line, text, para, width);
							else
								Log.error("Failed to set parameter in UI " + key);
						}
					}
					line++;
				}

				boolean nameInFrozenCache = ap.get().isNameInFrozenCache(selectedSnapshot.get(0));
				Log.debug("Object in frozen cache: " + nameInFrozenCache);
				parametrics.setDisable(nameInFrozenCache);
			}
		} else {
			for (CSG c : cs) {
				MeshHolder meshHolder = getMeshes().get(c);
				if (meshHolder != null) {
					MeshView meshView = meshHolder.getDisplay();
					meshView.getTransforms().remove(selection);
					meshView.getTransforms().remove(getControls().getViewRotation());

					if (meshHolder.edges != null) {
						meshHolder.edges.getTransforms().remove(selection);
						meshHolder.edges.getTransforms().remove(getControls().getViewRotation());
					}

					meshView.removeEventFilter(MouseEvent.ANY, mouseMover);
				}
			}
			// com.neuronrobotics.sdk.common.Log.error("None selected");
			shapeConfigurationHolder.getChildren().clear();
			hideButtons();
			getControls().clearSelection();
		}
		double volume = 0;
		double sa = 0;
		for (CSG c : getSelected()) {
			volume += c.getVolume();
			sa += c.getSurfaceArea();
			MeshHolder meshHolder = meshes.get(c);
			if (meshHolder != null && meshHolder.getHalo() != null)
				BowlerStudio.runLater(
						() -> meshHolder.getHalo().setVisible(!isEditingControlsSuppressed() && isSelected(c)));
		}
		if (ap.isAdvancedMode()) {
			// if (getSelected().size() == 1) {
			materialGrid.getChildren().clear();
			materialGrid.add(new Label(ap.getTranslation("mainwindow.material")), 0, line);
			Label massDisp = new Label("0.0");

			Button child = createPrintSettingsButton(getSelected(), massDisp, materialPanel);
			GridPane.setHalignment(child, HPos.RIGHT);
			materialGrid.add(child, 1, line);
			line++;

			materialGrid.add(new Label(ap.getTranslation("mainwindow.mass")), 0, line);
			GridPane.setHalignment(massDisp, HPos.RIGHT);
			materialGrid.add(massDisp, 1, line);
			line++;
			// }

			setUpTextBox(materialGrid, line++, ap.getTranslation("mainwindow.volume"),
					String.format(Locale.getDefault(), "%.4f cm^3", volume / 1000.0), width);
			if (getSelected().size() == 1) {
				setUpTextBox(materialGrid, line++, ap.getTranslation("mainwindow.area"),
						String.format(Locale.getDefault(), "%.4f cm^2", sa / 100), width);
			}
		}
		updateControls();
	}

	private void resetSelectedCSGsFromCurrentState(List<CSG> cs) {
		if (isPhysicsActive())
			return;
		Set<String> selectedBefore = new HashSet<>(selectedSnapshot());
		List<String> namesAddedInThisOperation = new ArrayList<String>();
		for (CSG c : getSelected()) {
			namesAddedInThisOperation.add(c.getName());
		}
		List<CSG> got = new ArrayList<CSG>();
		for (CSG c : cs) {
			for (String s : namesAddedInThisOperation) {
				if (c.getName().contentEquals(s))
					got.add(c);
			}
		}
		clearInternalSelection();
		for (CSG c : got)
			addToSelected(c);
		if (!selectedBefore.equals(new HashSet<>(selectedSnapshot())))
			fireSelectionChanged();
		else
			refreshRobotBodyPreview();
	}

	// public void clearBoundsCache(List<CSG> toclear) {
	// Log.debug("Clearing bounds cache " + toclear);
	// // Log.error(new Exception());
	// if (toclear == null)
	// ap.get().getBoundsCache().clear();
	// else
	// for (CSG c : toclear)
	// ap.get().getBoundsCache().remove(c);
	// }

	private void setUpNumberField(GridPane gp, int line, String text, Parameter para, int width) {
		ArrayList<String> options3 = para.getOptions();

		TextField options = new TextField();
		options.setEditable(true);
		options.setText(String.format(Locale.getDefault(), "%.3f", para.getMM()));
		options.setMinWidth(width);
		gp.add(options, 1, line);

		options.setOnAction(event -> {
			ArrayList<String> options2 = para.getOptions();
			String string = options.getText().toString().replace(',', '.');
			try {
				double parseDouble = Double.parseDouble(string);
				if (parseDouble > MAX_NUMBER_FILED) {
					parseDouble = MAX_NUMBER_FILED;
					options.setText(MAX_NUMBER_FILED + "");
				}

				if (parseDouble < -MAX_NUMBER_FILED) {
					parseDouble = -MAX_NUMBER_FILED;
					options.setText(-MAX_NUMBER_FILED + "");
				}
				com.neuronrobotics.sdk.common.Log.debug("Setting new value " + parseDouble);
				para.setMM(parseDouble);
				options2.clear();
			} catch (Throwable t) {
				com.neuronrobotics.sdk.common.Log.error(t);
				options.setText(para.getMM() + "");
			}
			BowlerStudio.runLater(() -> setKeyBindingFocus());

		});
	}

	private void setUpNumberChoices(GridPane gp, int line, String text, Parameter para, int width) {

		ArrayList<String> options2 = para.getOptions();
		boolean limited = false;
		if (options2.size() <= 2) {
			setUpNumberField(gp, line, text, para, width);
			return;
		} else
			limited = true;

		ComboBox<String> options = new ComboBox<String>();
		//options.setPrefWidth(100);
		String toSelect = null;
		for (String s : options2) {
			String t = s.replace(',', '.');
			double val = Double.parseDouble(t);
			String formatted3 = String.format(Locale.getDefault(), "%.3f", val);
			if (Math.abs(para.getMM() - val) < 0.001) {
				toSelect = formatted3;
			}
			options.getItems().add(formatted3);
		}
		if (toSelect == null) {
			toSelect = String.format(Locale.getDefault(), "%.3f", para.getMM());
			options.getItems().add(toSelect);
		}

		options.setEditable(true);
		options.getSelectionModel().select(toSelect);
		options.setMinWidth(width);
		gp.add(options, 1, line);

		boolean isLimit = limited;
		options.setOnAction(event -> {
			String string = options.getSelectionModel().getSelectedItem().toString().replace(',', '.');
			try {
				double parseDouble = Double.parseDouble(string);
				if (isLimit) {
					double top = Double.parseDouble(options2.get(options2.size() - 1));
					double bot = Double.parseDouble(options2.get(0));
					if (parseDouble > top)
						parseDouble = top;

					if (parseDouble < bot)
						parseDouble = bot;
				}
				com.neuronrobotics.sdk.common.Log.debug("Setting new value " + parseDouble);
				para.setMM(parseDouble);
			} catch (Throwable t) {
				com.neuronrobotics.sdk.common.Log.error(t);
				options.getSelectionModel().select(para.getMM() + "");
			}
			BowlerStudio.runLater(() -> setKeyBindingFocus());

		});
	}

	private void setUpTextBox(GridPane gp, int line, String label, String value, int width) {
		gp.add(new Label(label), 0, line);
		Label child = new Label(value);
		GridPane.setHalignment(child, HPos.RIGHT);
		gp.add(child, 1, line);
	}

	private Button createPrintSettingsButton(LinkedHashSet<CSG> linkedHashSet, Label massDisplay,
			TitledPane materialPanel2) {
		Button button = new Button("Print Settings");
		File f;
		try {
			f = ScriptingEngine.fileFromGit("https://github.com/madhephaestus/CaDoodle-Example-Objects.git",
					"materials_density.json");
			if (!f.exists())
				throw new Exception("Materials file must at leas exist!");
		} catch (Exception e) {
			Log.error(e);
			return button;
		}

		String defType = "FDM";
		String defMat = "PLA";
		String defInfil = 20 + "";
		// for (CSG c : linkedHashSet) {
		// Optional<String> materialType = c.getMaterialType();
		// if (materialType.isPresent())
		// defType = materialType.get();
		// Optional<String> material = c.getMaterial();
		// if (material.isPresent())
		// defMat = material.get();
		// Optional<Double> materiaInfillPercent = c.getMateriaInfillPercent();
		// if (materiaInfillPercent.isPresent())
		// defInfil = materiaInfillPercent.get() + "";
		// }

		// Mutable holders so the lambda can write back
		double[] density = {1.0};

		// --- Parse JSON with Gson ---
		Gson gson = new Gson();
		JsonObject root;
		try {
			FileReader reader = new FileReader(f);
			root = gson.fromJson(reader, JsonObject.class);
		} catch (Exception e) {
			Log.error(e);
			return new Button("Print Settings");
		}

		MaterialMassCalculator massCalculator = new MaterialMassCalculator(root);

		// --- Helper to build button label ---
		// Declared as an array so lambdas below can call it
		Runnable[] updateLabel = {null};
		// --- Label updater ---
		updateLabel[0] = () -> {
			double mass = 0;
			String label = "";
			double localDensity = 1.0;
			for (CSG c : linkedHashSet) {
				String type = c.getMaterialType().orElse("FDM"); // raw type, keep pristine
				String material = c.getMaterial().orElse("PLA");
				double infillPct = c.getMateriaInfillPercent().orElse(20.0);
				String infill = (int) infillPct + "";

				// Build display label separately — don't corrupt 'type'
				label = type + " / " + material;
				if ("FDM".equals(type))
					label += " / " + infill + "%";

				localDensity = massCalculator.densityKgPerCubicMeter(c) / 1000.0;
				mass += massCalculator.massKg(c) * 1000.0;
			}
			if (linkedHashSet.size() == 1)
				button.setText(label + " \n " + String.format(Locale.getDefault(), "%.4f g/cm^3", localDensity));
			else
				button.setText(ap.getTranslation("mainwindow.asorted"));
			String format = String.format(Locale.getDefault(), "%.4f g", mass);
			massDisplay.setText(format);
			materialPanel2.setText(ap.getTranslation("mainwindow.material") + "    ----   ( " + format + " )");
		};
		if (linkedHashSet.size() == 1) {
			CSG singleCSG = linkedHashSet.iterator().next();

			button.setOnAction(e -> showStagedMaterialPopup(button, singleCSG, root, updateLabel));
		}
		// 4. Set initial label
		updateLabel[0].run();

		if (linkedHashSet.size() > 1)
			button.setDisable(true);
		return button;

	}

	private void showStagedMaterialPopup(Button anchor, CSG csg, JsonObject root, Runnable[] updateLabel) {
		Popup popup = new Popup();
		popup.setAutoHide(true);
		showTypeStep(popup, anchor, csg, root, updateLabel);
		popup.show(anchor, anchor.localToScreen(0, 0).getX(), anchor.localToScreen(0, 0).getY() + anchor.getHeight());
	}

	private static class PopupShell {
		final GridPane buttonBar;
		final GridPane content;

		PopupShell(GridPane buttonBar, GridPane content) {
			this.buttonBar = buttonBar;
			this.content = content;
		}
	}

	private PopupShell makePopupShell(String title, Popup popup) {
		Label header = new Label(title);
		Button cancel = new Button("Cancel");
		cancel.setOnAction(e -> popup.hide());

		GridPane buttonBar = new GridPane();
		buttonBar.setHgap(4);
		buttonBar.setVgap(4);
		buttonBar.add(header, 0, 0, 2, 1); // span 2 cols
		buttonBar.add(new Separator(), 0, 1, 2, 1);
		buttonBar.add(cancel, 0, 2);
		ActiveProject.setStyleSheet(buttonBar);

		GridPane content = new GridPane();
		content.setHgap(4);
		content.setVgap(4);
		ActiveProject.setStyleSheet(content);

		ScrollPane scroll = new ScrollPane(content);
		scroll.setFitToWidth(true);
		scroll.setPrefHeight(300);
		ActiveProject.setStyleSheet(scroll);

		GridPane root = new GridPane();
		root.setVgap(4);
		root.add(buttonBar, 0, 0);
		root.add(scroll, 0, 1);
		ActiveProject.setStyleSheet(root);
		// root.setBackground(new Background(new BackgroundFill(Color.DARKGRAY,
		// CornerRadii.EMPTY, Insets.EMPTY)));
		root.getStyleClass().add("anchor-pane");
		popup.getContent().setAll(root);
		return new PopupShell(buttonBar, content);
	}

	private void showTypeStep(Popup popup, Button anchor, CSG csg, JsonObject root, Runnable[] updateLabel) {
		PopupShell shell = makePopupShell("Step 1 of 3 — Select Type", popup);

		ToggleGroup group = new ToggleGroup();
		String currentType = csg.getMaterialType().orElse("FDM");

		Button continueBtn = new Button("Continue");
		continueBtn.setOnAction(e -> {
			Toggle selected = group.getSelectedToggle();
			if (selected == null)
				return;
			String typeName = ((RadioButton) selected).getText();
			csg.setMaterialType(typeName);
			popup.getContent().clear();
			showMaterialStep(popup, anchor, csg, root, updateLabel, typeName);
		});
		// Continue goes in col 1, row 2 (next to Cancel)
		shell.buttonBar.add(continueBtn, 1, 2);

		int row = 0;
		for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
			RadioButton btn = new RadioButton(entry.getKey());
			btn.setToggleGroup(group);
			if (entry.getKey().equals(currentType))
				btn.setSelected(true);
			btn.setOnAction(e -> {
				String typeName = btn.getText();
				csg.setMaterialType(typeName);
				popup.getContent().clear();
				showMaterialStep(popup, anchor, csg, root, updateLabel, typeName);
			});
			shell.content.add(btn, 0, row++);
			boolean typeIsDefault = !csg.getMaterialType().isPresent();
			// ...
			if (typeIsDefault && entry.getKey().equals(currentType))
				btn.setSelected(true);
		}

	}

	private void showMaterialStep(Popup popup, Button anchor, CSG csg, JsonObject root, Runnable[] updateLabel,
			String typeName) {
		boolean isFDM = "FDM".equals(typeName);
		String stepLabel = isFDM ? "Step 2 of 3 — Select Material" : "Step 2 of 2 — Select Material";
		PopupShell shell = makePopupShell(stepLabel, popup);

		ToggleGroup group = new ToggleGroup();
		JsonObject section = root.get(typeName).getAsJsonObject();
		String currentMat = csg.getMaterial().orElse("PLA");

		Button back = new Button("← Back");
		back.setOnAction(e -> {
			popup.getContent().clear();
			showTypeStep(popup, anchor, csg, root, updateLabel);
		});

		Button continueBtn = new Button("Continue");
		continueBtn.setOnAction(e -> {
			Toggle selected = group.getSelectedToggle();
			if (selected == null)
				return;
			String material = ((RadioButton) selected).getText();
			csg.setMaterial(material);
			if (isFDM) {
				popup.getContent().clear();
				showInfillStep(popup, anchor, csg, root, updateLabel, typeName, material);
			} else {
				ap.addOp(
						new SetMaterial().setNames(selectedSnapshot()).setMaterialType(typeName).setMaterial(material));
				if (updateLabel[0] != null)
					updateLabel[0].run();
				popup.hide();
			}

		});

		// row 2: Cancel(col0) Back(col1) Continue(col2)
		shell.buttonBar.add(back, 2, 2);
		shell.buttonBar.add(continueBtn, 1, 2);
		// widen header and separator to 3 cols now
		GridPane.setColumnSpan(shell.buttonBar.getChildren().get(0), 3); // header
		GridPane.setColumnSpan(shell.buttonBar.getChildren().get(1), 3); // separator

		int row = 0;
		for (Map.Entry<String, JsonElement> entry : section.entrySet()) {
			if (!entry.getValue().getAsJsonObject().has("density_g_cm3"))
				continue;
			RadioButton btn = new RadioButton(entry.getKey());
			btn.setToggleGroup(group);
			if (entry.getKey().equals(currentMat))
				btn.setSelected(true);
			btn.setOnAction(e -> {
				String material = btn.getText();
				csg.setMaterial(material);
				if (isFDM) {
					popup.getContent().clear();
					showInfillStep(popup, anchor, csg, root, updateLabel, typeName, material);
				} else {
					ap.addOp(new SetMaterial().setNames(selectedSnapshot()).setMaterialType(typeName)
							.setMaterial(material));
					if (updateLabel[0] != null)
						updateLabel[0].run();
					popup.hide();
				}
			});
			shell.content.add(btn, 0, row++);
			boolean matIsDefault = !csg.getMaterial().isPresent();
			// ...
			if (matIsDefault && entry.getKey().equals(currentMat))
				btn.setSelected(true);

		}
	}

	private void showInfillStep(Popup popup, Button anchor, CSG csg, JsonObject root, Runnable[] updateLabel,
			String typeName, String materialName) {
		PopupShell shell = makePopupShell("Step 3 of 3 — Select Infill %", popup);

		ToggleGroup group = new ToggleGroup();
		JsonObject section = root.get(typeName).getAsJsonObject();

		List<String> infillKeys = new ArrayList<>();
		for (Map.Entry<String, JsonElement> entry : section.entrySet()) {
			try {
				int val = Integer.parseInt(entry.getKey());
				if (val >= 10 && val <= 100)
					infillKeys.add(entry.getKey());
			} catch (NumberFormatException ignored) {
			}
		}
		Collections.sort(infillKeys, Comparator.comparingInt(Integer::parseInt));

		int currentInfill = csg.getMateriaInfillPercent().map(v -> (int) v.doubleValue()).orElse(20);

		Button back = new Button("← Back");
		back.setOnAction(e -> {
			popup.getContent().clear();
			showMaterialStep(popup, anchor, csg, root, updateLabel, typeName);
		});

		Button continueBtn = new Button("Continue");
		continueBtn.setOnAction(e -> {
			Toggle selected = group.getSelectedToggle();
			if (selected == null)
				return;
			int val = Integer.parseInt(((RadioButton) selected).getText().replace("%", ""));
			csg.setMaterialInfillPercent(val);
			ap.addOp(new SetMaterial().setNames(selectedSnapshot()).setMaterialType(typeName).setMaterial(materialName)
					.setInfillPercent(val));
			if (updateLabel[0] != null)
				updateLabel[0].run();
			popup.hide();
		});

		// row 2: Cancel(col0) Back(col1) Continue(col2)
		shell.buttonBar.add(back, 2, 2);
		shell.buttonBar.add(continueBtn, 1, 2);
		GridPane.setColumnSpan(shell.buttonBar.getChildren().get(0), 3); // header
		GridPane.setColumnSpan(shell.buttonBar.getChildren().get(1), 3); // separator

		int row = 0;
		for (String pct : infillKeys) {
			RadioButton btn = new RadioButton(pct + "%");
			btn.setToggleGroup(group);
			if (Integer.parseInt(pct) == currentInfill)
				btn.setSelected(true);
			btn.setOnAction(e -> {
				int val = Integer.parseInt(btn.getText().replace("%", ""));
				csg.setMaterialInfillPercent(val);
				ap.addOp(new SetMaterial().setNames(selectedSnapshot()).setMaterialType(typeName)
						.setMaterial(materialName).setInfillPercent(val));
				if (updateLabel[0] != null)
					updateLabel[0].run();
				popup.hide();
			});
			shell.content.add(btn, 0, row++);
			boolean infillIsDefault = !csg.getMateriaInfillPercent().isPresent();
			// int currentInfill = csg.getMateriaInfillPercent().orElse(20.0).intValue();
			// ...
			if (infillIsDefault && Integer.parseInt(pct) == currentInfill)
				btn.setSelected(true);
		}
	}

	/**
	 * setUpTextBoxEnterData
	 *
	 * @param gp
	 * @param line
	 * @param text
	 * @param para
	 * @param width
	 */
	private void setUpTextBoxEnterData(GridPane gp, int line, String text, Parameter para, int width) {
		TextField tf = new TextField(para.getStrValue());
		tf.setOnAction(event -> {
			String text2 = tf.getText();
			if (text2.length() > 0)
				para.setStrValue(text2);
			else {
				tf.setText(para.getStrValue());
			}
			BowlerStudio.runLater(() -> setKeyBindingFocus());
		});

		gp.add(tf, 1, line);
	}

	private void setUpFileBox(GridPane gp, int line, String text, Parameter para, int width, File file) {
		// Button tf = new Button(new File(para.getStrValue()).getName());
		ExternalEditorController ec = new ExternalEditorController(file, new CheckBox(), () -> {
			if (file.getName().endsWith("doodle")) {
				ConfigurationDatabase.put("CaDoodle", "CaDoodleActiveFile", ap.get().getSelf().getAbsolutePath());
				ConfigurationDatabase.save();
			} else {
				// Force an update when the parameters are loaded,
				// this should also switch from STL to blender file loading if the blend is
				// generated
				CopyOnWriteArrayList<IParameterChanged> listeners = para.getInstance()
						.getParamListeners(para.getName());
				for (IParameterChanged l : listeners)
					l.parameterChanged(para.getName(), para);

			}
			BowlerStudio.runLater(() -> setKeyBindingFocus());
		});

		Node tf = ec.getControl();
		gp.add(tf, 1, line);
	}

	private void setUpComboBoxParametrics(GridPane gp, int line, String text, Parameter para, ArrayList<String> opts,
			int width) {

		ComboBox<String> options = new ComboBox<String>();

		if (para.getName().toLowerCase().endsWith("font")) {

			javafx.util.Callback<ListView<String>, ListCell<String>> cellFactory = lv -> new javafx.scene.control.ListCell<String>() {
				@Override
				protected void updateItem(String item, boolean empty) {
					super.updateItem(item, empty);
					if (empty || item == null) {
						setText(null);
						setFont(Font.getDefault());
					} else {
						setFont(new Font(item, FontSizeManager.getDefaultSize()));
						setText(item);
					}
				}
			};

			options.setCellFactory(cellFactory);

			options.setButtonCell(new javafx.scene.control.ListCell<String>() {
				@Override
				protected void updateItem(String item, boolean empty) {
					super.updateItem(item, empty);
					if (empty || item == null) {
						setText(null);
						setFont(Font.getDefault());
					} else {
						setFont(new Font(item, FontSizeManager.getDefaultSize()));
						setText(item);
					}
				}
			});

			opts = new ArrayList<String>(Font.getFontNames());

		}

		for (String s : opts) {
			options.getItems().add(s);
		}
		BowlerStudio.runLater(() -> {
			options.getSelectionModel().select(para.getStrValue());
			gp.add(options, 1, line);
			options.setMinWidth(width);
			options.setOnAction(event -> {
				com.neuronrobotics.sdk.common.Log.debug(System.currentTimeMillis() + " Event " + event);
				para.setStrValue(options.getSelectionModel().getSelectedItem());
				BowlerStudio.runLater(() -> setKeyBindingFocus());
			});
		});
	}

	private CSG getSelectedCSG(String string) {
		// Reading the frozen selection is independent of permission to pick new objects;
		Iterable<CSG> candidates = isPhysicsActive() ? getSelected() : getSelectable();
		for (CSG c : candidates)
			if (c.getName().contentEquals(string))
				return c;

		return null;
	}

	public void set(Label shapeConfiguration, TitledPane shapeConfiguration2, Accordion shapeConfigurationBox,
			AnchorPane shapeConfigurationHolder, GridPane configurationGrid, AnchorPane control3d,
			BowlerStudio3dEngine engine, AnchorPane colorPickerHolder, ColorPaletteController colorPaletteController,
			ComboBox<String> snapGrid, VBox parametrics, Button lockButton, ImageView lockImage, Button intersectButton,
			Button xorButton, TimelineManager tm, Button objectWorkplane, Button dropToWorkplane,
			ProgressIndicator memUsage, Button renameBtn, GridPane MaterialGrid, TitledPane materialPanel) {
		this.shapeConfiguration = shapeConfiguration;
		this.shapeConfiguration2 = shapeConfiguration2;
		this.shapeConfigurationBox = shapeConfigurationBox;
		this.shapeConfigurationHolder = shapeConfigurationHolder;
		this.configurationGrid = configurationGrid;
		this.control3d = control3d;
		this.engine = engine;
		this.colorPickerHolder = colorPickerHolder;
		this.colorPaletteController = colorPaletteController;
		this.snapGrid = snapGrid;
		this.parametrics = parametrics;
		this.lockButton = lockButton;
		this.lockImage = lockImage;
		this.intersectButton = intersectButton;
		this.xorButton = xorButton;
		this.timeline = tm;
		if (objectWorkplane == null)
			throw new RuntimeException("Can not be null workplane button");
		this.objectWorkplane = objectWorkplane;
		this.dropToWorkplane = dropToWorkplane;
		this.memUsage = memUsage;
		this.renameBtn = renameBtn;
		materialGrid = MaterialGrid;
		this.materialPanel = materialPanel;
		setupSnapGrid();

	}

	public void clearAlignObjectCache() {
		getControls().clearAlign(ap.get().getBoundsCache());
	}

	private void setupSnapGrid() {
		double inch = 25.4; // 1 inch is 25.4mm
		List<String> grids = Arrays.asList(String.format(Locale.US, "%.4f mm", 0.1000),
				String.format(Locale.US, "%.4f mm", 0.2500), String.format(Locale.US, "%.4f mm", 0.5000),
				String.format(Locale.US, "%.4f mm", 1.0000), String.format(Locale.US, "%.4f mm 1/16 inch", inch / 16.0),
				String.format(Locale.US, "%.4f mm", 2.0000), String.format(Locale.US, "%.4f mm Pi", 3.1416),
				String.format(Locale.US, "%.4f mm 1/8 inch", inch / 8.0), String.format(Locale.US, "%.4f mm", 5.0000),
				String.format(Locale.US, "%.4f mm 1/4 inch", inch / 4.0),
				String.format(Locale.US, "%.4f mm Brick", 8.0000), String.format(Locale.US, "%.4f mm", 10.000),
				String.format(Locale.US, "%.4f mm 1/2 inch", inch / 2.0), String.format(Locale.US, "%.4f mm", 20.000),
				String.format(Locale.US, "%.4f mm 1 inch", inch));

		HashMap<String, Double> map = new HashMap<>();
		map.put("Off", 0.001);
		this.snapGrid.getItems().add("Off");
		for (String s : grids) {
			Number n = Double.parseDouble(s.split(" ")[0]);
			String key = s;
			map.put(key, n.doubleValue());
			this.snapGrid.getItems().add(key);
		}

		for (String key : map.keySet()) {
			Double num = map.get(key);
			if (Math.abs(getSnapGridValue() - num.doubleValue()) < 0.001) {
				snapGrid.getSelectionModel().select(key);
				setSnapGrid(num);
				break;
			}
		}

		this.snapGrid.setOnAction(event -> {
			String selected = this.snapGrid.getSelectionModel().getSelectedItem();
			Double num = map.get(selected);
			if (num != null) {
				setSnapGrid(num);
				com.neuronrobotics.sdk.common.Log.debug("Snap Grid Set to " + num);
				setKeyBindingFocus();
			}
		});
	}

	public void addOperationStartListener(Runnable listener) {
		operationStartListeners.add(listener);
	}

	public boolean isRobotBodyMoveActive() {
		return robotBodyPreview.bounds().isPresent();
	}

	public void addRobotBodyMoveListener(Runnable listener) {
		robotBodyMoveListeners.add(listener);
	}

	public void addSelectionListener(Runnable listener) {
		selectionListeners.add(listener);
	}

	/** Toggle a one-shot geometry move; called synchronously on the FX thread. */
	public void toggleControllerMoveMode(Object source, List<String> names) {
		if (!javafx.application.Platform.isFxApplicationThread())
			throw new IllegalStateException("Controller move mode requires the FX thread");
		java.util.Objects.requireNonNull(source, "source");
		if (isControllerMoveModeActive(source)) {
			cancelControllerMoveMode();
			return;
		}
		if (isPhysicsActive() || !ap.isOpen() || ap.get().isOperationRunning())
			return;
		List<String> requested = new ArrayList<>(names);
		if (requested.isEmpty())
			return;
		Set<String> available = new HashSet<>();
		for (CSG part : getCurrentState())
			if (!part.isHide() && !part.isInGroup())
				available.add(part.getName());
		if (!available.containsAll(requested))
			return;
		cancelOperationModes();
		synchronized (moveGate) {
			resetPendingMove();
			controllerMoveMode.activate(source, requested);
		}
		selectAllFromCurrentState(requested);
	}

	public boolean isControllerMoveModeActive(Object source) {
		return controllerMoveMode.isActive(source);
	}

	public void cancelControllerMoveMode() {
		if (!invalidateControllerMove())
			return;
		fireSelectionChanged();
		updateControlsDisplayOfSelected();
		updateRobotLab.run();
	}

	private boolean invalidateControllerMove() {
		synchronized (moveGate) {
			if (!controllerMoveMode.isActive())
				return false;
			controllerMoveMode.cancel();
			resetPendingMove();
			return true;
		}
	}

	/** Called with moveGate held; submitted operations retain their worker ownership. */
	private void resetPendingMove() {
		if (!applyingMoveOperation) {
			timeoutMoveThread = null;
			sessionDeltaX = 0;
			sessionDeltaY = 0;
			sessionDeltaZ = 0;
			robotBodyPreview.restore();
			manipulation.reset();
		}
	}

	private void refreshRobotBodyPreview() {
		if (ap.isOpen() && !controllerMoveMode.isActive())
			robotBodyPreview.select(ap.get(), selectedSnapshot());
		else
			robotBodyPreview.clear();
	}

	private void fireSelectionChanged() {
		if (isPhysicsActive())
			return;
		synchronized (moveGate) {
			if (!controllerMoveMode.matches(selectedSnapshot()))
				invalidateControllerMove();
		}
		refreshRobotBodyPreview();
		conversionButtonsAwaitSelection = false;
		refreshBezierSelection();
		if (getControls() != null)
			getControls().selectionChanged(getSelected());
		for (Runnable r : selectionListeners)
			r.run();
	}

	public void clearSelection() {
		if (isPhysicsActive())
			return;
		cancelOperationModes();
		clearInternalSelection();

		fireSelectionChanged();
		updateControlsDisplayOfSelected();
		updateRobotLab.run();
		setKeyBindingFocus();
	}

	public void selectAll(Iterable<String> names) {
		if (isPhysicsActive())
			return;
		// Log.error(new Exception("selectAll"));
		submit(() -> {
			selectAllFromCurrentState(names);
			setKeyBindingFocus();
		});
	}

	public void selectAllFromCurrentState(Iterable<String> names) {
		if (isPhysicsActive())
			return;
		clearInternalSelection();
		for (CSG c : getCurrentState()) {

			if ((c.isInGroup() && !c.isAlwaysShow()))
				continue;

			if (c.isHide())
				continue;

			for (String s : names)
				if (s.contentEquals(c.getName())) {
					addToSelected(c);
					break;
				}
		}

		fireSelectionChanged();
		// Log.error(new Exception("selectAllFromCurrentState"));
		if (getSelected().size() > 0) {
			BowlerStudio.runLater(() -> {
				updateControlsDisplayOfSelected();
				setKeyBindingFocus();
			});
		} else {
			controls.clearSelection();
		}
		updateRobotLab.run();
	}

	public void selectAll() {
		if (isPhysicsActive())
			return;
		submit(() -> {
			if (isPhysicsActive())
				return;
			clearInternalSelection();

			for (CSG c : getCurrentState()) {

				if (c.isInGroup() && !c.isAlwaysShow())
					continue;

				if (c.isHide())
					continue;

				addToSelected(c);
			}

			fireSelectionChanged();
			BowlerStudio.runLater(() -> {
				updateControlsDisplayOfSelected();
			});
			updateRobotLab.run();
		});
	}

	public boolean setKeyBindingFocus() {
		if (!SplashManager.isVisibleSplash() && (engine != null)) {
			// new Exception("KB Focused here").printStackTrace();
			com.neuronrobotics.sdk.common.Log.debug("Setting KeyBindingFocus");
			BowlerStudio.runLater(() -> engine.requestFocus());
			return true;
		} else {
			com.neuronrobotics.sdk.common.Log.debug("Rejecting focus KeyBindingFocus"
					+ (SplashManager.isVisibleSplash() ? " Splash open" : "") + (engine == null ? " Engine null" : ""));
		}
		return false;
	}

	public void setToHole() {
		if (isPhysicsActive())
			return;
		submit(() -> {
			LinkedHashSet<CSG> selected2 = getSelected();
			if (selected2.size() == 0)
				return;

			boolean isSolid = false;
			for (CSG s : selected2) {
				if (!s.isHole()) {
					isSolid = true;
					break;
				}
			}

			if (isSolid) { // some solid
				ToHole h = new ToHole().setNames(selectedSnapshot());
				try {
					addOp(h).join();
				} catch (InterruptedException e) {
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
			}
		});
	}

	public void setToSolid() {
		if (isPhysicsActive())
			return;

		submit(() -> {

			if (getSelected().size() == 0)
				return;

			boolean isSolid = true;
			for (CSG s : getSelected()) {
				CSG selectedCSG = s;

				if ((selectedCSG != null) && (selectedCSG.isHole())) {
					isSolid = false;
					break;
				}
			}

			if (isSolid)
				return; // all solid

			ToSolid h = new ToSolid().setNames(selectedSnapshot());
			try {
				addOp(h).join();
			} catch (InterruptedException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		});

	}

	public void toggleTransparent() {
		if (isPhysicsActive())
			return;
		submit(() -> {
			com.neuronrobotics.sdk.common.Log.debug("Toggel transparent");
			ArrayList<ToSolid> toChange = new ArrayList<>();

			for (Iterator<CSG> iterator = getSelected().iterator(); iterator.hasNext();) {
				CSG s = iterator.next();
				CSG c = s;

				if (!c.isHole()) {
					MeshHolder meshHolder = getMeshes().get(c);
					if (meshHolder == null)
						continue;
					MeshView mesh = meshHolder.getDisplay();

					PhongMaterial phongMaterial = (PhongMaterial) mesh.getMaterial();
					Color diffuseColor = phongMaterial.getDiffuseColor();
					double opacity = diffuseColor.getOpacity();

					if (opacity < 1)
						opacity = 1;
					else
						opacity = 0.35;

					final Color newColor = Color.color(diffuseColor.getRed(), diffuseColor.getGreen(),
							diffuseColor.getBlue(), opacity);
					BowlerStudio.runLater(() -> {
						phongMaterial.setDiffuseColor(newColor);
						mesh.setMaterial(phongMaterial);
					});
					ToSolid solid = new ToSolid().setNames(Arrays.asList(c.getName())).setColor(newColor);
					toChange.add(solid);
				}
			}

			for (ToSolid solid : toChange) {
				try {
					addOp(solid).join();
				} catch (InterruptedException e) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				}
			}
		});
	}

	public boolean isSelectedTransparent() {
		double opacity = 0;
		for (CSG c : getSelected())
			if (!c.isHole())
				opacity += ((PhongMaterial) c.getMesh().getMaterial()).getDiffuseColor().getOpacity();

		return (opacity / (double) getSelected().size()) < 0.999;
	}

	public void setColor(Color value) {
		if (isPhysicsActive())
			return;
		ToSolid solid = new ToSolid().setNames(selectedSnapshot()).setColor(value);
		addOp(solid);
	}

	public TransformNR getFocusCenter() {
		TransformNR clickedPoint = screenPositionOfLatestMeshClick;
		if (isPhysicsActive() && clickedPoint != null)
			return clickedPoint;
		if (getSelected().size() == 0)
			return new TransformNR();
		if (clickedPoint != null)
			return clickedPoint;
		Bounds b;
		try {
			b = getSellectedBounds();
			TransformNR tf = new TransformNR(b.getCenterX(), b.getCenterY(), b.getCenterZ());
			TransformNR wp = ap.get().getWorkplane();
			return wp.times(tf);
		} catch (BoundsComputFailure e) {
			Log.error(e);
		}
		return new TransformNR();
	}

	/** Restore the drag baseline before the history operation applies its world delta. */
	public Thread commitMove(TransformNR delta, List<String> names) throws InvalidLocationMove {
		synchronized (moveGate) {
			robotBodyPreview.clear();
			MoveCenter move = new MoveCenter().setLocation(delta).setNames(names, ap.get());
			if (controllerMoveMode.matches(names))
				move.setGeometryOnly();
			return ap.addOp(move);
		}
	}

	public Thread addOp(CaDoodleOperation h) {
		if (ap.get() == null)
			return null;

		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return null;
		}
		// com.neuronrobotics.sdk.common.Log.error("Adding " + h.getType());
		return ap.addOp(h);
	}

	public void setButtons(Button... buttonsList) {
		buttons = Arrays.asList(buttonsList);
		hideButtons();
	}

	private void hideButtons() {

		BowlerStudio.runLater(() -> {
			for (Button b : buttons)
				b.setDisable(true);

			if ((robotLabDrawer != null) && !robotLabOpen)
				robotLabDrawer.setDisable(true);

			if (ungroupButton != null)
				ungroupButton.setDisable(true);

			if (groupButton != null)
				groupButton.setDisable(true);

			if (alignButton != null)
				alignButton.setDisable(true);

			if (intersectButton != null)
				intersectButton.setDisable(true);

			if (xorButton != null)
				xorButton.setDisable(true);

			if (dropToWorkplane != null)
				dropToWorkplane.setDisable(true);

			if (objectWorkplane != null)
				objectWorkplane.setDisable(true);
			if (hexDistributeButton != null)
				hexDistributeButton.setDisable(true);
			if (filletButton != null)
				filletButton.setDisable(true);
			if (extrudeButton != null)
				extrudeButton.setDisable(true);
			if (boltHoleButton != null)
				boltHoleButton.setDisable(true);
			if (bendButton != null)
				bendButton.setDisable(true);
			if (hullButton != null)
				hullButton.setDisable(true);
			if (convertToBlenderButton != null)
				convertToBlenderButton.setDisable(true);
			if (convertToFreeCADButton != null)
				convertToFreeCADButton.setDisable(true);
			if (convertToOpenSCADButton != null)
				convertToOpenSCADButton.setDisable(true);
			if (convertToBowlerScriptButton != null)
				convertToBowlerScriptButton.setDisable(true);
		});
	}

	private void showButtons() {

		BowlerStudio.runLater(() -> {

			for (Button b : buttons)
				b.setDisable(false);

			boolean alignEnabled = canAlign(getSelected());
			if (alignButton != null)
				alignButton.setDisable(!alignEnabled);
			if (alignEnabled) {
				groupButton.setDisable(false);
				intersectButton.setDisable(false);
				xorButton.setDisable(false);
			}

			if ((getSelected().size() > 0) && advanced) {
				robotLabDrawer.setDisable(false);
				hexDistributeButton.setDisable(false);
				filletButton.setDisable(false);
				extrudeButton.setDisable(false);
				boltHoleButton.setDisable(false);
				bendButton.setDisable(false);
				hullButton.setDisable(false);
			}

			if (breakUpButton != null)
				breakUpButton.setDisable(conversionButtonsAwaitSelection);
			if (simplifyButton != null)
				simplifyButton.setDisable(conversionButtonsAwaitSelection);

			// converting to a file the object already lives in is a no-op
			if (convertToBlenderButton != null)
				convertToBlenderButton.setDisable(conversionButtonsAwaitSelection
						|| isPluginMissing(blenderPluginInstalled) || allSelectedAreAlreadyInFile("blend"));
			if (convertToFreeCADButton != null)
				convertToFreeCADButton.setDisable(conversionButtonsAwaitSelection
						|| isPluginMissing(freecadPluginInstalled) || allSelectedAreAlreadyInFile("FCStd"));
			if (convertToOpenSCADButton != null)
				convertToOpenSCADButton.setDisable(conversionButtonsAwaitSelection
						|| isPluginMissing(openscadPluginInstalled) || allSelectedAreAlreadyInFile("scad"));

			if (convertToBowlerScriptButton != null)
				convertToBowlerScriptButton
						.setDisable(conversionButtonsAwaitSelection || allSelectedAreAlreadyInFile("groovy"));

			if (isAGroupSelected())
				ungroupButton.setDisable(false);

		});
	}

	private boolean isAGroupSelected() {

		for (CSG c : getSelected())
			if ((c != null) && c.isGroupResult())
				return true;

		return false;
	}

	public void setUngroup(Button ungroupButton) {
		this.ungroupButton = ungroupButton;
	}

	public void setGroup(Button groupButton) {
		this.groupButton = groupButton;
	}

	public void onDelete() {
		if (isPhysicsActive())
			return;

		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		com.neuronrobotics.sdk.common.Log.error("Delete");
		ap.addOp(new Delete().setNames(selectedSnapshot()));
	}

	public void setCopyListToCurrentSelected() {
		if (isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("Copy Called");
		copySetinternal = selectedSnapshot();
	}

	public void Duplicate() {
		if (isPhysicsActive())
			return;
		Paste paste = new Paste().setNames(selectedSnapshot());
		paste.setLocation(new TransformNR(0, 0, 0));
		com.neuronrobotics.sdk.common.Log.debug("Duplicate called ");
		submit(() -> performPaste(paste));
	}

	public void onPaste() {
		if (isPhysicsActive())
			return;
		Paste paste = new Paste().setNames(copySetinternal);
		paste.setLocation(new TransformNR(20, 0, 0));
		com.neuronrobotics.sdk.common.Log.debug("Paste called");
		submit(() -> performPaste(paste));
	}

	public void runBoltHole() {
		if (isPhysicsActive())
			return;
		RadialDistribution dist = new RadialDistribution().setWorkplane(getWorkplane()).setNames(selectedSnapshot());

		submit(() -> performPaste(dist));
	}

	public void runHexDistribute() {
		if (isPhysicsActive())
			return;
		LinearDistribution dist = new LinearDistribution().setWorkplane(getWorkplane()).setNames(selectedSnapshot());

		submit(() -> performPaste(dist));
	}

	public void runBreakUp() {
		if (isPhysicsActive())
			return;
		disableConversionButtons();
		List<String> names = selectedSnapshot();
		if (names.isEmpty())
			return;
		BreakUp operation = new BreakUp().setNames(names);
		submit(() -> {
			Thread worker = addOp(operation);
			if (worker == null)
				return;
			OperationCompletion.await(worker);
			selectAllFromCurrentState(operation.getNamesAddedInThisOperation());
			setCopyListToCurrentSelected();
			setKeyBindingFocus();
		});
	}

	public void runSimplify() {
		if (isPhysicsActive())
			return;
		disableConversionButtons();
		List<String> names = selectedSnapshot();
		if (names.isEmpty())
			return;
		Simplify operation = new Simplify().setNames(names);
		submit(() -> {
			Thread worker = addOp(operation);
			if (worker == null)
				return;
			OperationCompletion.await(worker);
			selectAllFromCurrentState(operation.getNamesAddedInThisOperation());
			setCopyListToCurrentSelected();
			setKeyBindingFocus();
		});
	}

	public void runConvertToBlender() {
		if (isPhysicsActive())
			return;
		disableConversionButtons();
		ConvertToBlender op = new ConvertToBlender().setNames(selectedSnapshot());
		performConvert(op);
	}

	public void runConvertToFreeCAD() {
		if (isPhysicsActive())
			return;
		disableConversionButtons();

		ConvertToFreeCAD op = new ConvertToFreeCAD().setNames(selectedSnapshot());
		performConvert(op);
	}

	public void runConvertToOpenSCAD() {
		if (isPhysicsActive())
			return;
		disableConversionButtons();
		ConvertToOpenSCAD op = new ConvertToOpenSCAD().setNames(selectedSnapshot());
		performConvert(op);
	}

	public void runConvertToBowlerScript() {
		if (isPhysicsActive())
			return;
		disableConversionButtons();
		ConvertToBowlerScript op = new ConvertToBowlerScript().setNames(selectedSnapshot());
		performConvert(op);
	}

	private void performConvert(ConvertToFileOperation op) {
		if (op.getNames().isEmpty())
			return;
		submit(() -> {
			try {
				Thread worker = addOp(op);
				if (worker == null)
					return;
				OperationCompletion.await(worker);
				selectAllFromCurrentState(op.getNamesAddedInThisOperation());
				setCopyListToCurrentSelected();
			} catch (CadoodleConcurrencyException e) {
				com.neuronrobotics.sdk.common.Log.error(e);
			} finally {
				setKeyBindingFocus();
			}
		});
	}

	private void performPaste(AbstractAddFrom op) {
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		try {

			ap.addOp(op).join();
			List<String> namesAdded = op.getNamesAddedInThisOperation();
			ArrayList<String> namesBack = new ArrayList<String>();
			for (CSG c : getSelectedCSG(namesBack)) {
				if (c.isInGroup())
					continue;
				namesBack.add(c.getName());
			}

			selectAll(namesAdded);
			setCopyListToCurrentSelected();
			BowlerStudio.runLater(() -> updateControlsDisplayOfSelected());
			updateRobotLab.run();
		} catch (CadoodleConcurrencyException | InterruptedException e) {
			// Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}

	}

	public void onCruise() {
		if (isPhysicsActive())
			return;
		TransformNR wp = ap.get().getWorkplane();
		List<String> selectedSnapshot = selectedSnapshot();
		if (selectedSnapshot.size() == 0) {
			// new RuntimeException("Cruise called with nothing
			// selected").printStackTrace();
			return;
		}

		submit(() -> {
			List<CSG> selectedCSG = getSelectedCSG(selectedSnapshot);
			if (selectedCSG.isEmpty() || moveLock())
				return;
			TransformNR orientation = new TransformNR(RotationNR.getRotationZ(90)).times(wp.inverse());
			Bounds bounds = selectedCSG.get(0).transformed(TransformFactory.nrToCSG(orientation)).getBounds();
			Vector3d center = bounds.getCenter();
			TransformNR copy = new TransformNR(-center.x, -center.y, -bounds.getMin().z).times(orientation);
			BowlerStudio.runLater(() -> {

				if (!moveLock()) {
					List<String> seleectedNames = selectedSnapshot;
					Affine gemoAffine = new Affine();
					TransformFactory.nrToAffine(copy, gemoAffine);

					for (CSG c : selectedCSG) {
						MeshHolder meshHolder = getMeshes().get(c);

						if (meshHolder != null)
							BowlerKernel.runLater(() -> {
								MeshView meshView = meshHolder.getDisplay();
								if (!isResizeLiveMode())
									meshView.setVisible(false);
							});
					}

					workplane.setIndicator(selectedCSG, gemoAffine);

					workplane.setOnSelectEvent(() -> {
						controls.setMode(SpriteDisplayMode.Default);
						for (CSG c : selectedCSG) {
							MeshHolder holder = getMeshes().get(c);
							if (holder != null) {
								MeshView meshView = holder.getDisplay();
								if (meshView != null)
									BowlerKernel.runLater(() -> meshView.setVisible(true));
							}
						}

						if (workplane.isClicked()) {
							// Move the workplane down from the surface to ensure a solid overlap between
							// the object and the surface
							TransformNR downset = new TransformNR(0, 0, -Plane.getEPSILON() * 100);
							TransformNR currentAbsolutePose = workplane.getCurrentAbsolutePose().times(downset);

							TransformNR finalLocation = currentAbsolutePose.times(copy);
							try {
								ap.addOp(
										new MoveCenter().setNames(seleectedNames, ap.get()).setLocation(finalLocation));
							} catch (InvalidLocationMove e) {
								Log.error(e);
							}
						}
					});
					controls.setMode(SpriteDisplayMode.PLACING);

					workplane.setCurrentAbsolutePose(copy.inverse());
					workplane.activate();
				}
			});
		});

	}

	public void lockToggle() {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		List<String> selectedSnapshot = selectedSnapshot();
		if (!isLocked(selectedSnapshot))
			ap.addOp(new Lock().setNames(selectedSnapshot));
		else
			ap.addOp(new UnLock().setNames(selectedSnapshot));

	}

	public void wireMeshModeToggle() {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		List<String> selectedSnapshot = selectedSnapshot();

		ap.addOp(new WireMeshView().setNames(selectedSnapshot).setToMesh(!isWireMesh(selectedSnapshot)));

	}

	private boolean isLocked(List<String> s) {
		for (String name : s) {
			CSG c = getSelectedCSG(name);
			if ((c != null) && c.isLock())
				return true;
		}
		return false;
	}

	private boolean isWireMesh(List<String> s) {
		for (String name : s) {
			CSG c = getSelectedCSG(name);
			if ((c != null) && c.isWireFrame())
				return true;
		}
		return false;
	}

	public boolean isLocked() {
		return isLocked(selectedSnapshot());
	}

	public void showAll() {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		ArrayList<String> toShow = new ArrayList<String>();
		for (CSG c : getCurrentState())
			if (c.isHide())
				toShow.add(c.getName());

		if (toShow.size() > 0)
			ap.addOp(new Show().setNames(toShow));

	}

	public void onXor() {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		if (getSelected().size() > 1) {
			submit(() -> {
				try {
					Xor xor = new Xor().setNames(selectedSnapshot());
					ap.addOp(xor).join();
					clearInternalSelection();
					for (String c : xor.getNamesAddedInThisOperation())
						try {
							addToSelected(CaDoodleFile.getByName(ap.get().getCurrentState(), c));
						} catch (NameMissingException e) {
							// TODO Auto-generated catch block
							e.printStackTrace();
						}
					fireSelectionChanged();
					BowlerStudio.runLater(() -> updateControlsDisplayOfSelected());
					updateRobotLab.run();
				} catch (CadoodleConcurrencyException e) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				} catch (InterruptedException e) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				}
			});
		} else {
			updateControlsDisplayOfSelected();
			updateRobotLab.run();
		}

	}

	public void onGroup(boolean hull, boolean intersect) {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous has not finished!");
			return;
		}

		if ((getSelected().size() > 1) || hull) {

			submit(() -> {
				Group groups = new Group().setNames(selectedSnapshot());
				groups.setHull(hull);
				groups.setIntersect(intersect);
				try {
					ap.addOp(groups).join();
					List<String> namesAddedInThisOperation = groups.getNamesAddedInThisOperation();
					List<CSG> got = new ArrayList<CSG>();
					for (CSG c : ap.get().getCurrentState()) {
						for (String s : namesAddedInThisOperation) {
							if (c.getName().contentEquals(s) && !c.isInGroup())
								got.add(c);
						}
					}
					clearInternalSelection();
					for (CSG c : got)
						addToSelected(c);
					fireSelectionChanged();
					BowlerStudio.runLater(java.time.Duration.ofMinutes(100), () -> {
						updateControlsDisplayOfSelected();
					});
					updateRobotLab.run();
				} catch (CadoodleConcurrencyException e) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				} catch (InterruptedException e) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				}
			});

		} else {
			updateControlsDisplayOfSelected();
			updateRobotLab.run();
		}

	}

	public void onUngroup() {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous has not finished!");
			return;
		}
		submit(() -> {
			ArrayList<CSG> toSelect = new ArrayList<>();
			for (CSG c : getSelectedCSG(selectedSnapshot())) {
				if (c.isGroupResult()) {
					String name = c.getName();
					for (CSG inG : getCurrentState())
						if (inG.isInGroup() && inG.checkGroupMembership(name))
							toSelect.add(inG);

				}
			}

			List<String> selectedSnapshot = selectedSnapshot();

			if (isAGroupSelected()) {
				clearInternalSelection();
				// for (CSG c : toSelect)
				// addToSelected(c);
				// fireSelectionChanged();
				try {
					UnGroup setNames = new UnGroup().setNames(selectedSnapshot);
					ap.addOp(setNames).join();
					List<CSG> currentState = ap.get().getCurrentState();
					BowlerKernel.runLater(() -> {
						updateControlsDisplayOfSelected();
						updateRobotLab.run();
						submit(() -> {
							try {
								List<String> namesAddedInThisOperation = setNames.getNamesAddedInThisOperation();
								for (String s : namesAddedInThisOperation) {
									CSG selectedCSG = getSelectedCSG(s);
									addToSelected(selectedCSG);
								}
								fireSelectionChanged();
								BowlerKernel.runLater(() -> {
									updateControlsDisplayOfSelected();
								});
							} catch (Throwable t) {
								Log.error(t);
							}
						});
					});
				} catch (InterruptedException e) {
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
			}

		});

	}

	private void clearInternalSelection() {
		if (isPhysicsActive())
			return;
		robotBodyPreview.clear();
		screenPositionOfLatestMeshClick = null;
		getSelected().clear();
	}

	public void onHideShowOperation() {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning()) {
			com.neuronrobotics.sdk.common.Log.error("Ignoring operation because previous had not finished!");
			return;
		}

		CaDoodleOperation op;
		if (isSelectedHidden())
			op = new Show().setNames(selectedSnapshot());
		else
			op = new Hide().setNames(selectedSnapshot());

		ap.addOp(op);
		updateShowHideButton();
	}

	private void updateShowHideButton() {
		ObservableList<String> c = showHideImage.getStyleClass();
		c.clear();
		if (isSelectedHidden())
			c.add("lit-bulb-icon");
		else
			c.add("dark-bulb-icon");
	}

	private void updateLockButton() {
		ObservableList<String> c = lockImage.getStyleClass();
		c.clear();
		if (isLocked())
			c.add("lock-icon");
		else
			c.add("unlock-icon");
	}

	public boolean isAnyHidden() {
		for (CSG c : getCurrentState())
			if (c.isHide())
				return true;

		return false;
	}

	public boolean isSelectedHidden() {

		for (CSG c : getSelectedCSG(selectedSnapshot()))
			if (!c.isHide())
				return false;

		return true;
	}

	public List<CSG> getSelectedCSG(Iterable<String> sele) {

		ArrayList<CSG> back = new ArrayList<CSG>();
		for (String sel : sele) {
			CSG t = getSelectedCSG(sel);
			if (t != null)
				back.add(t);

		}
		return back;
	}

	public void setShowHideImage(ImageView showHideImage) {
		this.showHideImage = showHideImage;
	}

	static boolean canAlign(Iterable<CSG> selected) {
		int unlocked = 0;
		for (CSG object : selected) {
			if (!object.isLock() && ++unlocked > 1)
				return true;
		}
		return false;
	}

	public void onAlign() {
		if (isPhysicsActive())
			return;
		if (getControls() == null)
			return;

		List<String> selectedNames = selectedSnapshot();
		List<CSG> selectedObjects = getSelectedCSG(selectedNames);
		if (!canAlign(selectedObjects))
			return;
		if (isMirrorActive())
			cancelOperationModes();
		getControls().setMode(SpriteDisplayMode.Align);
		submit(() -> {
			HashMap<String, Bounds> cache = ap.get().getBoundsCache();
			BowlerStudio.runLater(() -> {
				if (getMode() != SpriteDisplayMode.Align)
					return;
				updateControlsDisplayOfSelected();
				if (getMode() == SpriteDisplayMode.Align)
					getControls().initializeAlign(selectedObjects, selectedNames, getMeshes(), cache);
			});
		});
	}

	public void onMirror() {
		if (isPhysicsActive())
			return;
		if (getControls() == null)
			return;

		if (getMode() == SpriteDisplayMode.Align)
			cancelOperationModes();
		getControls().setMode(SpriteDisplayMode.Mirror);
		submit(() -> {
			List<CSG> selectedCSG = getSelectedCSG(selectedSnapshot());
			Bounds b;
			try {
				b = getSellectedBounds(selectedCSG);
			} catch (BoundsComputFailure e) {
				Log.error(e);
				return;
			}
			// initializeMirror mutates the scene graph so it runs on the UI thread.
			BowlerStudio.runLater(() -> {
				if (getMode() == SpriteDisplayMode.Mirror)
					getControls().initializeMirror(selectedCSG, b, getMeshes());
			});
		});
	}

	public boolean isFocused() {
		return getControls().isFocused();
	}

	public void cancelOperationModes() {
		if (isPhysicsActive())
			return;
		cancelControllerMoveMode();
		BowlerStudio.runLater(bezierHandleControllers::cancelDrag);
		bezierLoftPicking.cancel(workplane);
		if (getControls() == null)
			return;

		if (isAlignActive() || isMirrorActive())
			getControls().setMode(SpriteDisplayMode.Default);

		getControls().cancelOperationMode();
	}

	public void setAlignButton(Button alignButton) {
		this.alignButton = alignButton;
	}

	public List<CSG> getCurrentState() {
		if (!ap.isOpen())
			return new ArrayList<CSG>();
		CaDoodleFile caDoodleFile = ap.get();
		return caDoodleFile.getCurrentState();
	}

	public List<CSG> getCurrentStateSelected() {
		ArrayList<CSG> back = new ArrayList<CSG>(getSelected());

		return back;
	}

	public Bounds getSellectedBounds() throws BoundsComputFailure {
		return getSellectedBounds(getCurrentStateSelected());
	}

	public Bounds getSellectedBounds(List<CSG> incoming) throws BoundsComputFailure {
		return ap.get().getBounds(incoming);
	}

	public Bounds getSellectedBounds(CSG incoming) throws BoundsComputFailure {
		return ap.get().getBounds(Arrays.asList(incoming));
	}

	public Bounds getBounds(DHParameterKinematics limb) throws BoundsComputFailure {
		ArrayList<CSG> parts = getLimbParts(limb);

		return getSellectedBounds(parts);
	}

	public ArrayList<CSG> getLimbParts(DHParameterKinematics limb) {
		ArrayList<CSG> parts = new ArrayList<CSG>();
		for (CSG c : getCurrentState()) {
			if (c.getLimbName().isPresent() && c.getLimbName().get().contentEquals(limb.getScriptingName()))
				parts.add(c);

		}
		return parts;
	}

	public void objectWorkplane() {
		if (isPhysicsActive())
			return;
		submit(() -> {
			if (isPhysicsActive())
				return;
			if ((getSelected().size() != 1) && !isObjectWorkplane)
				return;

			isObjectWorkplane = !isObjectWorkplane;
			final String workplaneButtonClass = isObjectWorkplane ? "image-button-focus" : "image-button";
			if (objectWorkplane != null) {
				com.neuronrobotics.sdk.common.Log.debug("Setting Object Workplane " + isObjectWorkplane);

			}
			if (isObjectWorkplane) {
				CSG c = getSelectedCSG(selectedSnapshot().get(0));
				TransformNR nrToCSG = TransformFactory.csgToNR(MoveCenter.getTotalOffset(c));
				nrToCSG.times(nrToCSG);// test teh transform validity
				previousWP = ap.get().getWorkplane();
				ap.get().setWorkplane(nrToCSG);
				// workplane.placeWorkplaneVisualization();
			} else {
				ap.get().setWorkplane(previousWP);
				// workplane.placeWorkplaneVisualization();
			}
			updateControls();
			BowlerStudio.runLater(() -> {
				objectWorkplane.getStyleClass().clear();
				objectWorkplane.getStyleClass().add(workplaneButtonClass);
			});
		});
	}

	public void onDrop() {
		if (isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("Drop to Workplane");
		submit(() -> {
			List<CSG> sel = ap.get().getSelect(selectedSnapshot());

			if (moveLock())
				return;

			List<CSG> cur = getCurrentStateSelected();
			TransformNR wp = ap.get().getWorkplane();

			// Run a down move for each object, since each will move a different amount
			// based on its own bottom
			for (CSG c : sel) {
				Thread op;
				op = ap.addOp(new MoveCenter().setDropMode(wp).setNames(Arrays.asList(c.getName()), ap.get()));
				try {
					op.join(); // wait for the move of this object to finish
				} catch (InterruptedException e) {
					// Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);

				}

			}
		});

	}

	public void updateHandleOrientations(TransformNR cameraFrame) {
		if (isEditingControlsSuppressed())
			return;
		if (controls != null)
			controls.updateHandleOrientations(cameraFrame);

	}

	public void moveInCameraFrame(TransformNR stateUnitVectorTmp) {
		if (isPhysicsActive())
			return;

		TickToc.tic("Start Move Request");
		if (getSelected().size() == 0)
			return;
		if (applyingMoveOperation)
			return;
		final long moveGeneration;
		synchronized (moveGate) {
			moveGeneration = controllerMoveMode.generation();
		}
		submit(() -> {
			if (isPhysicsActive())
				return;
			try {
				// The manipulator, the session deltas and the pending-apply
				// bookkeeping are shared with the move-commit thread and with
				// onUpdate's manipulator reset, so the whole request must be
				// serialized against them.
				synchronized (moveGate) {
					if (applyingMoveOperation || !controllerMoveMode.isCurrent(moveGeneration))
						return;
					if (moveLock())
						return;

					if (ap.get().isOperationRunning()) {
						TickToc.tic("Process running, bailing on new update");
						return;
					}

					timeSinceLastMove = System.currentTimeMillis();
					// TickToc.setEnabled(true);
					TickToc.tic("Start");
					TransformNR wp = ap.get().getWorkplane();

					// Get camera orientation for screen-aligned movement
					TransformNR camerFrame = engine.getFlyingCamera().getCamerFrame();
					double camAz = Math.toDegrees(camerFrame.getRotation().getRotationAzimuthRadians()
							- wp.getRotation().getRotationAzimuthRadians());
					Quadrant quad = Quadrant.getQuad(camAz);
					double currentRotZ = Quadrant.QuadrantToAngle(quad);

					// Rotate input vector by camera yaw (screen-space to world-space)
					double yawRad = Math.toRadians(currentRotZ - 90);
					double cos = Math.cos(yawRad);
					double sin = Math.sin(yawRad);
					// com.neuronrobotics.sdk.common.Log.error("\n\n\nKey
					// "+stateUnitVectorTmp.toSimpleString());

					double inX = stateUnitVectorTmp.getX();
					double inY = stateUnitVectorTmp.getY();

					TransformNR stateUnitVector = new TransformNR(inX * cos - inY * sin, inX * sin + inY * cos,
							stateUnitVectorTmp.getZ());
					// com.neuronrobotics.sdk.common.Log.error("\nState
					// "+stateUnitVector.toSimpleString());
					double incement = getSnapGridValue();

					boolean updateTrig = false;
					double bound = 0.5;
					if (Math.abs(stateUnitVector.getX()) > bound || Math.abs(stateUnitVector.getY()) > bound
							|| Math.abs(stateUnitVector.getZ()) > bound)
						updateTrig = true;

					if (!updateTrig) {
						TickToc.tic("No Update");
						TickToc.toc();
						TickToc.setEnabled(false);
						return;
					}

					stateUnitVector = new TransformNR(roundToNearest(stateUnitVector.getX() * incement, incement),
							roundToNearest(stateUnitVector.getY() * incement, incement),
							roundToNearest(stateUnitVector.getZ() * incement, incement));

					// Convert world delta to workplane-local delta

					Quadrant wpQu = Quadrant.getQuad(wp.getRotation().getRotationAzimuthRadians());
					double wpz = Quadrant.QuadrantToAngle(wpQu);
					double rad = Math.toRadians(-wpz);
					cos = Math.cos(rad);
					sin = Math.sin(rad);

					double deltaX = stateUnitVector.getX();
					double deltaY = stateUnitVector.getY();

					double localDeltaX = deltaX * cos - deltaY * sin;
					double localDeltaY = deltaX * sin + deltaY * cos;
					sessionDeltaX += localDeltaX;
					sessionDeltaY += localDeltaY;
					sessionDeltaZ += stateUnitVector.getZ();
					TransformNR sessionDelta = new TransformNR(sessionDeltaX, sessionDeltaY, sessionDeltaZ);

					List<String> selectedSnapshot = selectedSnapshot();

					CaDoodleOperation op = ap.get().getCurrentOperation();

					if (timeoutMoveThread == null) {
						timeoutMoveThread = new Thread(() -> {
							try {
								// Debounce outside the gate: new requests must keep
								// refreshing timeSinceLastMove and the manipulator
								// until the user stops pressing keys.
								while ((System.currentTimeMillis() - timeSinceLastMove) < 800) {
									if (!controllerMoveMode.isCurrent(moveGeneration))
										return;
									try {
										Thread.sleep(100);
										// com.neuronrobotics.sdk.common.Log.debug("Waiting to apply move...");
									} catch (InterruptedException e) {
										// keep waiting for the debounce window
									}
								}
								// Snapshot the accumulated pose and hand it to the
								// process thread while holding the gate, so a queued
								// arrow-key request can not overwrite the manipulator
								// or the deltas between the snapshot and the commit.
								java.util.Optional<Thread> operation = commitPendingMove(moveGeneration,
										Thread.currentThread());
								if (!operation.isPresent())
									return;
								try {
									operation.get().join();
									TickToc.tic("save");
								} catch (InterruptedException e) {
									com.neuronrobotics.sdk.common.Log.error(e);
								} catch (Throwable t) {
									Log.error(t);
								}
								save();
							} catch (Throwable t) {
								Log.error(t);
							} finally {
								finishPendingMove(Thread.currentThread());
							}
						});
						timeoutMoveThread.start();
					}
					manipulation.setInReferenceFrame(sessionDelta);
					// Log.debug("New Manipulator pose update \n" + manipulation.getGlobalPose());

					TickToc.setEnabled(false);
				}
			} catch (Throwable t) {
				Log.error(t);
			}
		});
	}

	java.util.Optional<Thread> commitPendingMove(long generation, Thread worker) throws InvalidLocationMove {
		synchronized (moveGate) {
			if (!controllerMoveMode.isCurrent(generation) || timeoutMoveThread != worker)
				return java.util.Optional.empty();
			applyingMoveOperation = true;
			sessionDeltaX = 0;
			sessionDeltaY = 0;
			sessionDeltaZ = 0;
			return java.util.Optional.of(commitMove(manipulation.getInLocal().copy(), selectedSnapshot()));
		}
	}

	void finishPendingMove(Thread worker) {
		synchronized (moveGate) {
			if (timeoutMoveThread == worker) {
				applyingMoveOperation = false;
				timeoutMoveThread = null;
			}
		}
	}

	private void resetManipulator() {
		// Log.error(new Exception("Manipulation reset here"));
		synchronized (moveGate) {
			robotBodyPreview.restore();
			manipulation.reset();
		}
	}

	public void save() {
		ap.save();
	}

	public boolean compareLists(List<String> list1, List<String> list2) {
		if ((list1 == null) || (list2 == null))
			return (list1 == list2);

		if (list1.size() != list2.size())
			return false;

		HashSet<String> set1 = new HashSet<>(list1);
		HashSet<String> set2 = new HashSet<>(list2);

		return set1.equals(set2);
	}

	private MoveCenter getActiveMove() {
		CaDoodleOperation op = ap.get().getCurrentOperation();
		if (MoveCenter.class.isInstance(op)) {
			MoveCenter active = (MoveCenter) op;

			if (compareLists(selectedSnapshot(), active.getNamesAddedInThisOperation()))
				return active;

		}
		return null;
	}

	public static double roundToNearest(double incoming, double modulo) {
		return modulo * (Math.round(incoming / modulo));
	}

	public boolean isEditingControlsSuppressed() {
		return physicsActive || editingControlsVisibility.isSuppressed();
	}

	public long editingControlsRevision() {
		return editingControlsVisibility.revision();
	}

	public boolean isPhysicsActive() {
		return physicsActive;
	}

	/** Publish input gating immediately; change scene-graph visibility on FX. */
	public void setPhysicsActive(boolean active) {
		boolean starting = active && !physicsActive;
		physicsActive = active;
		if (starting)
			edgeBuildGeneration++;
		Runnable refresh = () -> {
			if (physicsActive) {
				if (edgeRebuildTimer != null)
					edgeRebuildTimer.stop();
				if (cameraSettleTimer != null)
					cameraSettleTimer.stop();
			} else if (featureEdgeRefreshPending || edgeWidthRefreshPending) {
				boolean rebuild = featureEdgeRefreshPending;
				featureEdgeRefreshPending = false;
				edgeWidthRefreshPending = false;
				if (!SceneStyleConfig.getBoolean("edges.enabled", true))
					clearFeatureEdges();
				else if (rebuild)
					requestFeatureEdgeRebuild();
				else
					requestCameraSettleUpdate();
			}

			if (physicsActive)
				physicsObjectVisibility.hide(getMeshes());
			if (!physicsActive && physicsHaloRefreshPending) {
				physicsHaloRefreshPending = false;
				setHalosEnabled(halosEnabled);
			}
			applyEditingControlsSuppression();
			if (!physicsActive)
				physicsObjectVisibility.restore();
			for (Runnable listener : physicsModeListeners)
				listener.run();
			if (!physicsActive && physicsDisplayRefreshPending) {
				physicsDisplayRefreshPending = false;
				submit(() -> {
					if (ap.isOpen())
						onUpdate(getCurrentState(), source, ap.get());
				});
			}
		};
		if (Platform.isFxApplicationThread())
			refresh.run();
		else
			Platform.runLater(refresh);
	}

	/** Listeners run on FX and read the current state rather than a queued snapshot. */
	public void addPhysicsModeListener(Runnable listener) {
		physicsModeListeners.add(listener);
	}

	/** Called on FX; preserve the current selection and editing mode. */
	public boolean setEditingControlsSuppressed(boolean suppressed) {
		editingSuppressionRequested = suppressed;
		return applyEditingControlsSuppression();
	}

	private boolean applyEditingControlsSuppression() {
		boolean suppressed = physicsActive || editingSuppressionRequested;
		if (!editingControlsVisibility.setSuppressed(suppressed))
			return false;
		if (suppressed || !ap.isOpen() || getSelected().isEmpty()) {
			if (getControls() != null)
				getControls().hideEditingControls();
			if (getLimbs() != null)
				getLimbs().hideEditingControls();
			if (physicsActive)
				bezierHandleControllers.hideEditingControls();
			else if (suppressed)
				bezierHandleControllers.updateControls();
			else
				bezierHandleControllers.hide();
			hideHalos();
		} else {
			ap.get().getBoundsCache().clear();
			if (getControls() != null)
				getControls().refreshDisplayMode();
			refreshBezierSelection();
			showHalos();
			updateControls();
		}
		return true;
	}

	public void beginLimbMove() {
		if (isPhysicsActive())
			return;
		limbBounds.begin();
		if (getControls() != null)
			getControls().hideForLimbMove();
	}

	public boolean isLimbMoveActive() {
		return limbBounds.active();
	}

	public long limbBoundsRevision() {
		return limbBounds.revision();
	}

	public void finishLimbMove() {
		if (isPhysicsActive())
			return;
		OptionalLong refresh = limbBounds.finish();
		if (!refresh.isPresent())
			return;
		long revision = refresh.getAsLong();
		if (!ap.isOpen() || getSelected().isEmpty()) {
			finishLimbMoveWithoutDisplay(revision);
			return;
		}
		VirtualCameraMobileBase camera = engine.getFlyingCamera();
		refreshControls(engine.getWidth(), engine.getHeight(), camera.getZoomDepth(), camera.getPanAngle(),
				camera.getTiltAngle(), camera.getGlobalX(), camera.getGlobalY(), camera.getGlobalZ(),
				camera.getCamera().getFieldOfView(), revision, true);
	}

	private void finishLimbMoveWithoutDisplay(long revision) {
		if (limbBounds.abandon(revision) && getControls() != null)
			getControls().hideLimbBounds();
	}

	public void updateControls() {
		if (isEditingControlsSuppressed())
			return;
		onCameraChange(engine.getFlyingCamera());
	}

	public void onCameraChange(VirtualCameraMobileBase camera) {
		if (isEditingControlsSuppressed())
			return;
		double zoom = camera.getZoomDepth();
		double az = camera.getPanAngle();
		double el = camera.getTiltAngle();
		double x = camera.getGlobalX();
		double y = camera.getGlobalY();
		double z = camera.getGlobalZ();
		double screenW = engine.getWidth();
		double screenH = engine.getHeight();
		onCameraChange(screenW, screenH, zoom, az, el, x, y, z, camera.getCamera().getFieldOfView());
	}

	public void onCameraChange(double screenW, double screenH, double zoom, double az, double el, double x, double y,
			double z, double cameraFovDegrees) {
		if (isEditingControlsSuppressed())
			return;
		long controlsRevision = editingControlsRevision();
		OptionalLong preview = limbBounds.preview();
		if (!preview.isPresent()) {
			BowlerStudio.runLater(() -> {
				if (!isPhysicsActive() && ap.isOpen() && getControls() != null
						&& editingControlsVisibility.accepts(controlsRevision))
					getControls().updateLimbCamera(screenW, screenH, zoom);
			});
			return;
		}
		refreshControls(screenW, screenH, zoom, az, el, x, y, z, cameraFovDegrees, preview.getAsLong(), false);
	}

	private boolean acceptsControlRefresh(long controlsRevision, long limbRevision, boolean finalRefresh) {
		if (isPhysicsActive())
			return false;
		if (!limbBounds.accepts(limbRevision, finalRefresh))
			return false;
		if (editingControlsVisibility.accepts(controlsRevision))
			return true;
		if (finalRefresh) {
			// Finish the limb transaction even when joystick motion invalidates its queued layout;
			BowlerStudio.runLater(() -> {
				if (limbBounds.complete(limbRevision)) {
					getControls().setMode(SpriteDisplayMode.Default);
					if (!isEditingControlsSuppressed())
						updateControls();
				}
			});
		}
		return false;
	}

	private void refreshControls(double screenW, double screenH, double zoom, double az, double el, double x, double y,
			double z, double cameraFovDegrees, long revision, boolean finalRefresh) {
		long controlsRevision = editingControlsRevision();
		submit(() -> {
			if (!acceptsControlRefresh(controlsRevision, revision, finalRefresh))
				return;
			this.screenW = screenW;
			this.screenH = screenH;
			this.zoom = zoom;
			this.az = az;
			this.el = el;
			this.x = x;
			this.y = y;
			this.z = z;

			if ((!ap.isOpen()) || (getControls() == null)) {
				if (finalRefresh)
					finishLimbMoveWithoutDisplay(revision);
				return;
			}

			List<String> selectedSnapshot = selectedSnapshot();

			// submit(() -> {
			List<CSG> selectedCSG = new ArrayList<CSG>(getSelected());

			if (selectedCSG.size() == 0) {
				if (finalRefresh)
					finishLimbMoveWithoutDisplay(revision);
				return;
			}
			CaDoodleFile boundsFile = ap.get();
			Bounds sellectedBounds;
			if (selectedCSG.size() > 0) {
				try {
					if (finalRefresh) {
						for (CSG selected : selectedCSG)
							boundsFile.getBoundsCache().remove(selected.getName());
					}
					Optional<Bounds> bodyBounds = robotBodyPreview.bounds();
					sellectedBounds = bodyBounds.isPresent() ? bodyBounds.get() : getSellectedBounds();
					double zoomScale = 1.0 / engine.getFlyingCamera().getZoomScale();
					double numberOffset = -zoom / 1600 * zoomScale / 1.5;
					double value = (numberOffset);
					value = 50 * Math.max(-0.1, Math.min(0.5, value));
					// Log.debug("Halo scale " + value + " from " + numberOffset);
					final double lineWidth = 0.25 * (1.0 + value);
					final boolean wpNotOrigin = CaDoodleFile.isWorkplaneNotOrigin(getWorkplane());
					// Compute the per-mesh halo scale off the UI thread (bounds
					// recomputation is expensive), then apply it on the FX thread:
					// haloScale is a live scene-graph transform and mutating it from a
					// background thread corrupts JavaFX's parent bounds bookkeeping.
					final List<Runnable> haloUpdates = new ArrayList<>();
					// Halos disabled: skip the rescale entirely, it would only
					// touch detached shells and recompute bounds for nothing
					if (halosEnabled) {
						for (CSG key : meshes.keySet()) {
							MeshHolder holder = meshes.get(key);
							Bounds b = getSellectedBounds(key);
							if (wpNotOrigin) {
								haloUpdates.add(() -> setStandardHaloScale(holder));
							} else {
								final double sx = 1.0 / (b.getTotalX() / (b.getTotalX() + lineWidth));
								final double sy = 1.0 / (b.getTotalY() / (b.getTotalY() + lineWidth));
								final double sz = 1.0 / (b.getTotalZ() / (b.getTotalZ() + lineWidth));
								haloUpdates.add(() -> {
									holder.haloScale.setX(sx);
									holder.haloScale.setY(sy);
									holder.haloScale.setZ(sz);
								});
							}
						}
					}
					BowlerStudio.runLater(() -> {
						if (!acceptsControlRefresh(controlsRevision, revision, finalRefresh))
							return;
						if (!ap.isOpen() || ap.get() != boundsFile || getSelected().isEmpty()) {
							if (finalRefresh)
								finishLimbMoveWithoutDisplay(revision);
							return;
						}
						if (!selectedSnapshot.equals(selectedSnapshot())) {
							if (finalRefresh)
								refreshControls(screenW, screenH, zoom, az, el, x, y, z, cameraFovDegrees, revision,
										true);
							return;
						}
						if (finalRefresh) {
							limbBounds.complete(revision);
							getControls().setMode(SpriteDisplayMode.Default);
						}
						for (Runnable r : haloUpdates)
							r.run();
						haloUpdates.clear();
						// Apply the current workplane before layout computes camera-facing handle transforms
						getControls().updateHandleOrientations(engine.getFlyingCamera().getCamerFrame());
						getControls().updateControls(screenW, screenH, zoom, az, el, x, y, z, selectedSnapshot,
								sellectedBounds, ap.get().getBoundsCache(), cameraFovDegrees);
					});
				} catch (BoundsComputFailure e) {
					Log.error(e);
					if (finalRefresh)
						BowlerStudio.runLater(() -> finishLimbMoveWithoutDisplay(revision));
				}
			}
		});
	}

	// public void setCadoodle(ActiveProject ap) {
	//
	// }

	public void setSnapGrid(double snapGridValue) {
		this.setSnapGridValue(snapGridValue);
		manipulation.setIncrement(snapGridValue);
		engine.setIncrement(snapGridValue);
		if (getControls() != null)
			getControls().setSnapGrid(snapGridValue);

		workplane.setIncrement(snapGridValue);
	}

	@Override
	public void onSaveSuggestion() {
		// The Main Controller triggers this
	}

	public TransformNR getWorkplane() {
		return ap.get().getWorkplane();
	}

	public void setActiveProject(ActiveProject ap, WorkplaneManager workplane) {
		invalidateControllerMove();
		robotBodyPreview.clear();
		bezierLoftPicking.cancel(this.workplane);
		bezierSliceBindings.clear();
		bezierSourceChanges.clear();
		BowlerStudio.runLater(bezierHandleControllers::clear);
		if (this.ap == null) {
			setControls(new ControlSprites(this, engine, selection, manipulation, ap, ruler, workplane));
			getControls().setSnapGrid(getSnapGridValue());
		}
		if (this.ap != ap || !robotCadScripts.isPresent()) {
			robotCadScripts.ifPresent(RobotCadScriptSession::close);
			robotCadScripts = Optional.of(new RobotCadScriptSession(ap));
		}
		this.ap = ap;
	}

	public CaDoodleOperation getCurrentOperation() {
		return ap.get().getCurrentOperation();
	}

	public void regenerateCurrent() {
		try {
			ap.get().regenerateCurrent();
		} catch (FailedToApplyOperation e) {
			Log.error(e);
		}
	}

	@Override
	public void onInitializationDone() {
		TransformNR workplane2 = ap.get().getWorkplane();
		ap.get().setWorkplane(workplane2);
		requestFeatureEdgeRebuild();
		refreshBezierSelection();
	}

	@Override
	public void onInitializationStart() {
		stopRobotControl();
		bezierLoftPicking.cancel(workplane);
		bezierSliceBindings.clear();
		bezierSourceChanges.clear();
		BowlerStudio.runLater(bezierHandleControllers::clear);
	}

	@Override
	public void onRegenerateDone() {
		refreshBezierSelection();
		// com.neuronrobotics.sdk.common.Log.debug("Enable parametrics ");
		BowlerStudio.runLater(() -> parametrics.setDisable(false));
	}

	@Override
	public void onOperationStart(CaDoodleOperation source) {
		stopRobotControl();
	}

	private void stopRobotControl() {
		invalidateControllerMove();
		for (Runnable listener : operationStartListeners)
			listener.run();
		robotBodyPreview.clear();
	}

	@Override
	public void onRegenerateStart(CaDoodleOperation source) {
		invalidateControllerMove();
		robotBodyPreview.clear();
		BowlerStudio.runLater(bezierHandleControllers::hide);
		// com.neuronrobotics.sdk.common.Log.debug("Disable parametrics ");
		BowlerStudio.runLater(() -> parametrics.setDisable(true));
	}

	public SpriteDisplayMode getMode() {
		return getControls().getMode();
	}

	public void setMode(SpriteDisplayMode placing) {
		if (isPhysicsActive())
			return;
		getControls().setMode(placing);
	}

	public ArrayList<CSG> getAllVisible() {
		ArrayList<CSG> back = new ArrayList<CSG>();

		for (CSG c : getCurrentState()) {

			if (c.isHide() || c.isHole() || (c.isInGroup() && !c.isAlwaysShow()))
				continue;

			back.add(c.clone().syncProperties(getDb(), c));
		}
		return back;
	}

	private CSGDatabaseInstance getDb() {
		return ap.get().getCsgDBinstance();
	}

	public ArrayList<CSG> getSelectable() {
		if (isPhysicsActive())
			return new ArrayList<>();
		ArrayList<CSG> back = new ArrayList<CSG>();

		for (CSG c : getCurrentState()) {
			if (c.isHide() || (c.isInGroup() && !c.isAlwaysShow()))
				continue;

			back.add(c);
		}

		return back;
	}

	@Override
	public void onWorkplaneChange(TransformNR newWP) {
		if (isPhysicsActive())
			return;
		if (Platform.isFxApplicationThread()) {
			Log.error(new Exception("SetWorking plane recaluclates baounds and can not be in ui thread"));
		}
		if (!workplane.isWorkplaneNotOrigin()) {
			if (objectWorkplane != null) {
				BowlerStudio.runLater(() -> {
					objectWorkplane.getStyleClass().clear();
					objectWorkplane.getStyleClass().add("image-button");
				});
			}
			isObjectWorkplane = false;
		}
		workplane.placeWorkplaneVisualization();
		CountDownLatch latch = new CountDownLatch(1);
		BowlerStudio.runLater(() -> {
			updateControls();
			latch.countDown();
		});
		try {
			latch.await(5, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}

	}

	public boolean isShowConstituants() {
		return showConstituants;
	}

	public void setShowConstituants(boolean showConstituants) {
		this.showConstituants = showConstituants;
	}

	public boolean isInOperationMode() {
		return isAlignActive() || isMirrorActive();
	}

	public boolean isMirrorActive() {
		return getControls().mirrorIsActive();
	}

	public boolean isAlignActive() {
		return getControls().alignIsActive();
	}

	public HashMap<CSG, MeshHolder> getMeshes() {
		return meshes;
	}

	@Override
	public void onTimelineUpdate(int num, WritableImage image) {
	}

	public void setAdvancedMode(boolean advanced) {
		this.advanced = advanced;
	}

	public boolean isRobotLabOpen() {
		return robotLabOpen;
	}

	public void setRobotLabOpen(boolean robotLabOpen) {
		this.robotLabOpen = robotLabOpen;
	}

	public void setRobotLabButton(Button robotLabDrawer) {
		this.robotLabDrawer = robotLabDrawer;
	}

	public int numberSelected() {
		return getSelected().size();
	}

	/**
	 * @return the updateRobotLab
	 */
	public Runnable getUpdateRobotLab() {
		return updateRobotLab;
	}

	/**
	 * @param updateRobotLab the updateRobotLab to set
	 */
	public void setUpdateRobotLab(Runnable updateRobotLab) {
		this.updateRobotLab = updateRobotLab;
	}

	/**
	 * @return the controls
	 */
	public ControlSprites getControls() {
		return controls;
	}

	/**
	 * @param controls the controls to set
	 */
	public void setControls(ControlSprites controls) {
		this.controls = controls;
	}

	/**
	 * @return the limbs
	 */
	public LimbControlManager getLimbs() {
		return limbs;
	}

	/**
	 * @param limbs the limbs to set
	 */
	public void setLimbs(LimbControlManager limbs) {
		this.limbs = limbs;
	}

	public TransformNR poseFromMeshClick(MouseEvent event) {
		return workplane.pickInteractionToPose(event);
	}

	public void submit(Runnable r) {
		executor.submit(() -> {
			try {
				r.run();
			} catch (Throwable t) {
				Log.error(t);
			}
		});
	}

	public LinkedHashSet<CSG> getSelected() {
		return selected;
	}

	public void setSelected(LinkedHashSet<CSG> selected) {
		if (isPhysicsActive())
			return;
		this.selected = selected;
	}

	public void runFillet() {
		if (isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("on Fillet");
		filletTool.run(selected, ap, this, workplane, ruler);
	}

	public void runBezierLoft() {
		if (isPhysicsActive())
			return;
		BezierLoftDiagnostics.log("runBezierLoft requested");
		BowlerKernel.runLater(() -> {
			if (!ap.isOpen() || ap.get().isOperationRunning()) {
				BezierLoftDiagnostics.log("runBezierLoft rejected: project closed or operation running");
				return;
			}
			cancelOperationModes();
			bezierLoftPicking.start(ap, this, workplane);
		});
	}

	public void runExtrude(boolean sweep) {
		if (isPhysicsActive())
			return;
		if (selected.size() == 0)
			return;
		com.neuronrobotics.sdk.common.Log.debug("on Extrude");
		extrudeManager.run(selected, ap, this, workplane, ruler, sweep);
	}

	public void setUserDefinedName(String newText) {
		if (isPhysicsActive())
			return;
		if (ap.get().isOperationRunning())
			return;
		List<CSG> currentStateSelected = getCurrentStateSelected();
		if (currentStateSelected == null)
			return;
		if (currentStateSelected.size() == 0)
			return;
		CSG csg = currentStateSelected.get(0);
		if (csg.getUserDefinedName().contentEquals(newText))
			return;
		SetUserDefinedName ns = new SetUserDefinedName().setTarget(csg.getName()).setNewUserDefinedName(newText);
		ap.addOp(ns);
	}

	public void setAdvancedButtons(Button filletButton, Button extrudeButton, Button hexDistributeButton,
			Button boltHoleButton, Button hullButton, Button bendButton) {
		this.filletButton = filletButton;
		this.extrudeButton = extrudeButton;
		this.hexDistributeButton = hexDistributeButton;
		this.boltHoleButton = boltHoleButton;
		this.hullButton = hullButton;
		this.bendButton = bendButton;
	}

	void disableConversionButtons() {
		conversionButtonsAwaitSelection = true;
		Platform.runLater(() -> {

			for (Button button : convertButtons) {
				if (button != null)
					button.setDisable(true);
			}
		});
	}

	public void setConvertButtons(Button convertToBlenderButton, Button convertToFreeCADButton,
			Button convertToOpenSCADButton, Button convertToBowlerScriptButton, Button breakUpButton,
			Button simplifyButton) {
		this.convertToBlenderButton = convertToBlenderButton;
		this.convertToFreeCADButton = convertToFreeCADButton;
		this.convertToOpenSCADButton = convertToOpenSCADButton;
		this.convertToBowlerScriptButton = convertToBowlerScriptButton;
		this.breakUpButton = breakUpButton;
		this.simplifyButton = simplifyButton;
		convertButtons = Arrays.asList(breakUpButton, simplifyButton, convertToBlenderButton, convertToFreeCADButton,
				convertToOpenSCADButton, convertToBowlerScriptButton);
		// look up the plugins off the FX thread; the buttons start disabled and
		// only unlock when the plugin is actually installed
		BowlerStudio.runLater(() -> {
			convertToBlenderButton.setDisable(true);
			convertToFreeCADButton.setDisable(true);
			convertToOpenSCADButton.setDisable(true);
			convertToBowlerScriptButton.setDisable(true);
		});
		submit(() -> {
			blenderPluginInstalled = pluginInstalled(PluginType.BLENDER);
			freecadPluginInstalled = pluginInstalled(PluginType.FREECAD);
			openscadPluginInstalled = pluginInstalled(PluginType.OPENSCAD);
			BowlerStudio.runLater(() -> {
				updateConvertTooltip(convertToBlenderButton, blenderPluginInstalled);
				updateConvertTooltip(convertToFreeCADButton, freecadPluginInstalled);
				updateConvertTooltip(convertToOpenSCADButton, openscadPluginInstalled);
				if (getSelected().size() > 0)
					showButtons();
			});
		});
	}

	private void updateConvertTooltip(Button button, Boolean installed) {
		if (button == null)
			return;
		Tooltip tooltip = button.getTooltip();
		if (tooltip == null)
			return;
		if (isPluginMissing(installed))
			updateConvertTooltipSuffix(tooltip);
	}

	private void updateConvertTooltipSuffix(Tooltip tooltip) {
		String suffix = ActiveProject.getTranslation("mainwindow.plugin_not_installed");
		if (!tooltip.getText().endsWith(suffix))
			tooltip.setText(tooltip.getText() + " " + suffix);
	}

	/**
	 * A failed lookup counts as missing so the button stays disabled.
	 */
	private static boolean pluginInstalled(PluginType type) {
		try {
			return DownloadManager.isDownloadedAlready(type.getKey());
		} catch (Throwable t) {
			Log.error(t);
			return false;
		}
	}

	/**
	 * Null while the background lookup is still running, the shapes pallet treats a
	 * not-yet-confirmed plugin the same way and shows a placeholder.
	 */
	private static boolean isPluginMissing(Boolean installed) {
		return !Boolean.TRUE.equals(installed);
	}

	/**
	 * True when every selected object already comes from a file with the given
	 * extension, so converting it again would be a no-op.
	 */
	private boolean allSelectedAreAlreadyInFile(String extension) {
		List<CSG> selectedCSGs = getSelectedCSG(selectedSnapshot());
		if (selectedCSGs.isEmpty())
			return false;
		CSGDatabaseInstance db = ap.get().getCsgDBinstance();
		for (CSG csg : selectedCSGs) {
			if (!csgIsInFileOfExtension(csg, db, extension))
				return false;
		}
		return true;
	}

	private static boolean csgIsInFileOfExtension(CSG csg, CSGDatabaseInstance db, String extension) {
		for (String key : csg.getParameters(db)) {
			if (!key.endsWith("_CaDoodle_File"))
				continue;
			Parameter parameter = db.get(key);
			if (parameter == null)
				continue;
			String file = parameter.getStrValue();
			if (file != null && file.toLowerCase().endsWith("." + extension.toLowerCase()))
				return true;
		}
		return false;
	}

	public void hideHalos() {
		BowlerStudio.runLater(() -> {

			for (MeshHolder mh : meshes.values()) {
				if (mh.getHalo() != null)
					mh.getHalo().setVisible(false);
			}
		});
	}

	public void showHalos() {
		if (isPhysicsActive())
			return;
		BowlerStudio.runLater(() -> {
			if (isPhysicsActive())
				return;
			for (CSG csg : meshes.keySet()) {
				MeshHolder mh = meshes.get(csg);
				if (mh.getHalo() != null)
					mh.getHalo().setVisible(!isEditingControlsSuppressed() && selected.contains(csg));
			}
		});
	}

	// Settings checkbox flip: enable shows halos for the current selection
	// (generating shells for shapes displayed while it was off), disable
	// detaches every halo from the scene so none are rendered until re-enabled
	public void setHalosEnabled(boolean enable) {
		halosEnabled = enable;
		if (isPhysicsActive()) {
			physicsHaloRefreshPending = true;
			return;
		}
		BowlerStudio.runLater(() -> {
			if (isPhysicsActive()) {
				physicsHaloRefreshPending = true;
				return;
			}
			for (Map.Entry<CSG, MeshHolder> entry : getMeshes().entrySet()) {
				MeshHolder holder = entry.getValue();
				MeshView halo = holder.getHalo();
				if (enable) {
					if (halo == null) {
						// Generated lazily: this shape was displayed while
						// halos were disabled
						halo = entry.getKey().newMesh(true);
						holder.setHalo(halo);
						setUpHalo(holder, entry.getKey());
						engine.addUserNode(halo);
					} else
						halo.setVisible(!isEditingControlsSuppressed() && isSelected(entry.getKey()));
				} else if (halo != null) {
					engine.removeUserNode(halo);
					holder.setHalo(null);
				}
			}
		});
	}

	// Settings numeric edit: rebuild highlighted prisms at the new width
	public void refreshEdgeWidths() {
		edgeWidthRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation))
			return;
		BowlerStudio.runLater(() -> {
			if (!canBuildEdges(generation))
				return;
			for (Map.Entry<CSG, MeshHolder> entry : getMeshes().entrySet()) {
				CSG csg = entry.getKey();
				MeshHolder holder = entry.getValue();
				if (holder.edgeHighlighted)
					requestEdgeWidthRebuild(csg, holder);
			}
		});
	}

	// Settings screen hook: re-enable edges from the checkbox and rebuild
	public void requestFeatureEdgeRebuildPublic() {
		requestFeatureEdgeRebuild();
	}

	// Settings screen hook: detach every edge prism from the scene
	public void clearFeatureEdges() {
		featureEdgeRefreshPending = true;
		long generation = edgeBuildGeneration;
		if (!canBuildEdges(generation))
			return;
		BowlerStudio.runLater(() -> {
			if (!canBuildEdges(generation))
				return;
			featureEdgeRefreshPending = false;
			for (MeshHolder holder : getMeshes().values())
				if (holder.edges != null)
					holder.edges.getChildren().clear();
		});
	}

	public double getSnapGridValue() {
		return Double.parseDouble(ConfigurationDatabase.get("CaDoodle", "SnapGridSize", "1.0").toString());
	}

	public void setSnapGridValue(double snapGridValue) {
		ConfigurationDatabase.put("CaDoodle", "SnapGridSize", "" + snapGridValue);
	}

	public void runClear() {
		controls.runClear();
	}

}
