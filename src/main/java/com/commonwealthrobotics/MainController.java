/**
 * Sample Skeleton for 'MainWindow.fxml' Controller Class
 */

package com.commonwealthrobotics;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;

import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.application.Platform;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.EditorPanelSuppression;
import com.commonwealthrobotics.controls.AccordionSections;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.commonwealthrobotics.mcp.MCPServer;
import com.commonwealthrobotics.robot.RobotLab;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.creature.ImagePorviderInterface;
import com.neuronrobotics.bowlerstudio.creature.ThumbnailImage;
import com.neuronrobotics.bowlerstudio.scripting.BlenderLoader;
import com.neuronrobotics.bowlerstudio.scripting.CaDoodleLoader;
import com.neuronrobotics.bowlerstudio.scripting.FreecadLoader;
import com.neuronrobotics.bowlerstudio.scripting.GroovyHelper;
import com.neuronrobotics.bowlerstudio.scripting.OpenSCADLoader;
import com.neuronrobotics.bowlerstudio.scripting.StlLoader;
import com.neuronrobotics.bowlerstudio.scripting.StepLoader;
import com.neuronrobotics.bowlerstudio.scripting.SvgLoader;
import com.neuronrobotics.bowlerstudio.scripting.ThreeMFLoader;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICaDoodleStateUpdate;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.ICameraChangeListener;
import com.neuronrobotics.bowlerstudio.threed.IControlsMap;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.nrconsole.util.FileSelectionFactory;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Debug3dProvider;
import eu.mihosoft.vrl.v3d.IDebug3dProvider;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Accordion;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;

public class MainController implements ICaDoodleStateUpdate, ICameraChangeListener {
	private static final int ZOOM = -700;
	private static volatile Optional<MainController> suppressionController = Optional.empty();
	private static volatile boolean suppressionRequested;
	private static final AtomicInteger suppressionHolds = new AtomicInteger();
	public static CSG hand;
	// private CaDoodleFile cadoodle;
	private boolean drawerOpen = true;
	private SelectionSession session = null;
	// private WorkplaneManager workplane;
	private ShapesPallet pallet;
	private ActiveProject ap = new ActiveProject();
	private SelectionBox selectionBox = null;
	private final EditorPanelSuppression editorPanelSuppression = new EditorPanelSuppression();
	@FXML
	private Button newDoodle;
	private RulerManager ruler = new RulerManager(ap);
	private TimelineManager timelineManager = new TimelineManager(ap);
	private CaDoodleOperation source;
	private RobotLab robotLab;
	private RobotPanelLayout robotPanelLayout;
	private boolean componentTreeOpen = true;
	private boolean resetArmed;
	private long timeOfClick;
	private int lastFrame = 0;
	private File currentFile = null;
	private boolean timelineOpen = true;
	private long nameTyped = System.currentTimeMillis();
	private Thread nameTypeDelay = null;
	private Pane paneOverlay2D;
	private final Set<KeyCode> heldKeys = EnumSet.noneOf(KeyCode.class);

	/**
	 * CaDoodle Model Classes
	 */
	private BowlerStudio3dEngine navigationCube;
	private BowlerStudio3dEngine engine;

	@FXML
	private VBox baseRobotBox;

	@FXML
	private Button RobotLabDrawer;
	@FXML
	private Button extrudeButton;
	@FXML
	private Button bezierLoftButton;
	@FXML
	private Button hullButton;
	@FXML
	private Button bendButton;
	@FXML
	private Button boltHoleButton;
	@FXML
	private ImageView RobotLabDrawerImage;
	@FXML
	private ImageView robotLabDrawerArrow;
	@FXML
	private ImageView bigLogoImage;

	@FXML
	private AnchorPane RobotLabHolder;

	@FXML
	private Button componentTreeDrawer;

	@FXML
	private ImageView componentTreeDrawerArrow;

	@FXML
	private AnchorPane componentTreeHolder;

	@FXML
	private Tab advancedTab;
	@FXML
	private Tab bodyTab;
	@FXML
	private Tab headTab;

	@FXML
	private Tab robotScriptsTab;
	@FXML
	private VBox robotScriptsContent;

	@FXML
	private TabPane robotLabTabPane;

	@FXML // fx:id="Button"
	private Button timelineButton;
	@FXML // fx:id="stackPane"
	private StackPane stackPane; // Value injected by FXMLLoader
	@FXML // fx:id="alignButton"
	private Button alignButton; // Value injected by FXMLLoader
	@FXML // ResourceBundle that was given to the FXMLLoader
	private ResourceBundle resources;
	@FXML // fx:id="lockImage"
	private ImageView lockImage; // Value injected by FXMLLoader
	@FXML // fx:id="showHideImage"
	private ImageView showHideImage; // Value injected by FXMLLoader
	@FXML // fx:id="showHideImage"
	private ImageView showAllImage;

	@FXML // URL location of the FXML file that was given to the FXMLLoader
	private URL location;

	@FXML // fx:id="anchorPanForConfiguration"
	private AnchorPane anchorPanForConfiguration; // Value injected by FXMLLoader

	@FXML // fx:id="buttonGrid"
	private GridPane buttonGrid; // Value injected by FXMLLoader

	@FXML // fx:id="buttonGrid"
	private GridPane MaterialGrid;

	@FXML // fx:id="colorPickerHolder"
	private AnchorPane colorPickerHolder;

	private ColorPaletteController colorPaletteController;

	@FXML // fx:id="configurationGrid"
	private GridPane configurationGrid; // Value injected by FXMLLoader

	@FXML // fx:id="controlBar"
	private GridPane controlBar; // Value injected by FXMLLoader

	@FXML // fx:id="copyButton"
	private Button copyButton; // Value injected by FXMLLoader
	@FXML // fx:id="copyButton"
	private Button hexDistributeButton;
	@FXML
	private Button breakUpButton;
	@FXML
	private Button simplifyButton;
	@FXML // fx:id="convertToBlenderButton"
	private Button convertToBlenderButton;
	@FXML // fx:id="convertToFreeCADButton"
	private Button convertToFreeCADButton;
	@FXML // fx:id="convertToOpenSCADButton"
	private Button convertToOpenSCADButton;
	@FXML
	private Button convertToBowlerScriptButton;
	@FXML // fx:id="cruiseButton"
	private Button cruiseButton; // Value injected by FXMLLoader

	@FXML // fx:id="deleteButton"
	private Button deleteButton; // Value injected by FXMLLoader

	@FXML // fx:id="drawerArea"
	private AnchorPane drawerArea; // Value injected by FXMLLoader

	@FXML // fx:id="drawerButton"
	private Button drawerButton; // Value injected by FXMLLoader

	@FXML // fx:id="drawerGrid"
	private GridPane drawerGrid; // Value injected by FXMLLoader

	@FXML // fx:id="drawerHolder"
	private HBox drawerHolder; // Value injected by FXMLLoader
	@FXML // fx:id="drawerHolder"
	private HBox buttonBar;
	@FXML // fx:id="drawerHolder"
	private HBox advancedButtons;
	@FXML // fx:id="drawrImage"
	private ImageView drawrImage; // Value injected by FXMLLoader
	@FXML // fx:id="drawrImage"
	private ImageView timelineImage;
	@FXML // fx:id="export"
	private Button export; // Value injected by FXMLLoader

	@FXML // fx:id="fileNameBox"
	private TextField fileNameBox; // Value injected by FXMLLoader

	@FXML // fx:id="fitViewButton"
	private Button fitViewButton; // Value injected by FXMLLoader

	@FXML // fx:id="groupButton"
	private Button groupButton; // Value injected by FXMLLoader

	@FXML // fx:id="hideSHow"
	private Button hideSHow; // Value injected by FXMLLoader

	@FXML // fx:id="holeButton"
	private Button holeButton; // Value injected by FXMLLoader

	@FXML // fx:id="homeButton"
	private Button homeButton; // Value injected by FXMLLoader

	@FXML // fx:id="homeViewButton"
	private Button homeViewButton; // Value injected by FXMLLoader

	@FXML // fx:id="importButton"
	private Button importButton; // Value injected by FXMLLoader

	@FXML // fx:id="lockButton"
	private Button lockButton; // Value injected by FXMLLoader

	@FXML // fx:id="lockUnlockTooltip"
	private Tooltip lockUnlockTooltip; // Value injected by FXMLLoader
	@FXML // fx:id="lockUnlockTooltip"
	private Tooltip cameraTypeTooltip;
	@FXML // fx:id="mirronButton"
	private Button cameraType;
	@FXML // fx:id="mirronButton"
	private Button mirronButton; // Value injected by FXMLLoader

	@FXML // fx:id="notesButton"
	private Button notesButton; // Value injected by FXMLLoader

	@FXML // fx:id="objectPallet"
	private GridPane objectPallet; // Value injected by FXMLLoader

	@FXML // fx:id="pasteButton"
	private Button pasteButton; // Value injected by FXMLLoader

	@FXML
	private VBox parametrics;

	// @FXML // fx:id="physicsButton"
	// private Button physicsButton; // Value injected by FXMLLoader

	@FXML // fx:id="redoButton"
	private Button redoButton; // Value injected by FXMLLoader

	@FXML // fx:id="rulerButton"
	private Button rulerButton; // Value injected by FXMLLoader

	@FXML // fx:id="settingsButton"
	private Button settingsButton; // Value injected by FXMLLoader

	@FXML // fx:id="shapeCategory"
	private ComboBox<String> shapeCategory; // Value injected by FXMLLoader

	@FXML // fx:id="shapeConfiguration"
	private TitledPane shapeConfiguration; // Value injected by FXMLLoader

	@FXML // fx:id="shapeConfiguration"
	private TitledPane materialPanel;

	@FXML // fx:id="shapeConfigurationBox"
	private Accordion shapeConfigurationBox; // Value injected by FXMLLoader

	@FXML // fx:id="shapeConfigurationHolder"
	private AnchorPane shapeConfigurationHolder; // Value injected by FXMLLoader

	@FXML // fx:id="showAllButton"
	private Button showAllButton; // Value injected by FXMLLoader

	@FXML // fx:id="snapGrid"
	private ComboBox<String> snapGrid; // Value injected by FXMLLoader

	@FXML // fx:id="topBar"
	private GridPane topBar; // Value injected by FXMLLoader

	@FXML // fx:id="totalApplicationBackground"
	private AnchorPane totalApplicationBackground; // Value injected by FXMLLoader

	@FXML // fx:id="undoButton"
	private Button undoButton; // Value injected by FXMLLoader

	@FXML // fx:id="ungroupButton"
	private Button ungroupButton; // Value injected by FXMLLoader

	@FXML // fx:id="view3d"
	private AnchorPane view3d; // Value injected by FXMLLoader
	@FXML // fx:id="view3d"
	private AnchorPane layerHolder;
	@FXML // fx:id="viewControlCubeHolder"
	private AnchorPane viewControlCubeHolder; // Value injected by FXMLLoader

	@FXML // fx:id="visbilityButton"
	private MenuButton visbilityButton; // Value injected by FXMLLoader

	@FXML // fx:id="workplaneButton"
	private Button workplaneButton; // Value injected by FXMLLoader

	@FXML // fx:id="zoomInButton"
	private Button zoomInButton; // Value injected by FXMLLoader

	@FXML // fx:id="zoomOutButton"
	private Button zoomOutButton; // Value injected by FXMLLoader
	@FXML
	private AnchorPane AdvancedBooleanOpsMenuHolder;
	@FXML
	private AnchorPane timelineHolder;
	@FXML
	private Button intersectButton;
	@FXML
	private Button xorButton;
	@FXML
	private TextField searchField;
	@FXML // fx:id="zoomInButton"
	private Button searchButton; // Value injected by FXMLLoader

	@FXML // fx:id="drawerHolder"
	private HBox timeline;
	@FXML // fx:id="drawerHolder"
	private HBox timelineShowButtons;
	@FXML
	private GridPane timelineGridPane;
	@FXML
	private ScrollPane timelineScroll;
	@FXML
	private CheckBox timelineShowAll;
	@FXML
	private CheckBox timelineAddOpShow;
	@FXML
	private CheckBox timelineResizeShow;

	@FXML
	private CheckBox timelineAllignShow;
	@FXML
	private CheckBox timelineGroupShow;
	@FXML
	private CheckBox timelineHideShow;
	@FXML
	private CheckBox timelineMirrorShow;
	@FXML
	private CheckBox timelineFilletShow;
	@FXML
	private CheckBox timelineExtrudeShow;
	@FXML
	private CheckBox timelineRadialShow;
	@FXML
	private CheckBox timelineLinearShow;
	@FXML
	private CheckBox timelineDeleteShow;
	@FXML // fx:id="zoomInButton"@FXML
	private CheckBox timelineMoveObjectShow;
	@FXML // fx:id="zoomInButton"@FXML
	private CheckBox timelineOtherShow;
	@FXML
	private CheckBox timelineBezierLoftShow;
	@FXML // fx:id="zoomInButton"@FXML
	private Button objectWorkplane;
	@FXML // fx:id="zoomInButton"
	private Button dropToWorkplane;

	@FXML
	private Button makeRobotButton;
	@FXML
	private Button calibrationStandButton;
	@FXML
	private GridPane RobotBasePanel;
	@FXML
	private GridPane controllerGrid;
	@FXML
	private GridPane controllerFeaturesGrid;
	@FXML // fx:id="drawerHolder"
	private VBox controllersVBox;
	@FXML
	private GridPane robotFeaturesComparison;
	@FXML // fx:id="drawerHolder"
	private VBox optionProvide;
	@FXML // fx:id="drawerHolder"
	private VBox optionsConsume;
	@FXML
	private GridPane wheelOptionGrid;
	@FXML
	private GridPane legsOptionGrid;
	@FXML
	private GridPane armsOptionGrid;
	@FXML
	private ProgressIndicator memUsage;
	@FXML
	private Button filletButton;

	private Stage newStage;
	private static Label label;
	private Button renameBtn;
	private ThumbnailImage img;
	private static MCPServer mcpServer;
	private boolean othographicMode = false;

	public MainController(Stage newStage) {
		this.newStage = newStage;
	}

	@FXML
	void onCameraChange(ActionEvent ae) {
		boolean ortho = !othographicMode;
		setCameraPerspectiveMode(ortho);
		session.setKeyBindingFocus();
	}

	private void setCameraPerspectiveMode(boolean ortho) {
		cameraType.getStyleClass().clear();
		cameraType.getStyleClass().addAll("button", "image-button");
		if (ortho) {
			cameraType.getStyleClass().add("orthographic-image");
			cameraTypeTooltip.setText(ActiveProject.getTranslation("Perspective"));
		} else {
			cameraType.getStyleClass().add("perspective-image");
			cameraTypeTooltip.setText(ActiveProject.getTranslation("Orthographic"));
		}
		if (ortho == othographicMode)
			return;
		// the camera needs to appear as though it stays still when changing mode
		double scale = 4582.0 / 157.0;// THESE VALUES ARE EXPEREMENTALLY DETERMINED
		// Log.debug("Otho Scale " + scale);
		double currentZoom = engine.getFlyingCamera().getZoomDepth();
		double newZoom = currentZoom * (ortho ? scale : (1.0 / scale));
		engine.setOrthographicMode(ortho);
		engine.setZoom((int) newZoom);
		othographicMode = ortho;
	}

	@FXML
	void onFillet(ActionEvent ae) {
		session.runFillet();
		session.setKeyBindingFocus();
	}

	@FXML
	void onExtrude(ActionEvent ae) {
		session.runExtrude(false);
		session.setKeyBindingFocus();
	}

	@FXML
	void onBezierLoft(ActionEvent ae) {
		session.runBezierLoft();
		session.setKeyBindingFocus();
	}

	@FXML
	void onBend(ActionEvent ae) {
		session.runExtrude(true);
		session.setKeyBindingFocus();
	}

	@FXML
	void onBoltHole(ActionEvent ae) {
		session.runBoltHole();
		session.setKeyBindingFocus();
	}

	@FXML
	void onHexDistribute(ActionEvent ae) {
		session.runHexDistribute();
		session.setKeyBindingFocus();
	}

	@FXML
	void onBreakUp(ActionEvent ae) {
		session.runBreakUp();
		session.setKeyBindingFocus();
	}

	@FXML
	void onSimplify(ActionEvent ae) {
		session.runSimplify();
		session.setKeyBindingFocus();
	}

	@FXML
	void onConvertToBlender(ActionEvent ae) {
		session.runConvertToBlender();
	}

	@FXML
	void onConvertToFreeCAD(ActionEvent ae) {
		session.runConvertToFreeCAD();
	}

	@FXML
	void onConvertToOpenSCAD(ActionEvent ae) {
		session.runConvertToOpenSCAD();
	}

	@FXML
	void onConvertToBowlerScript(ActionEvent ae) {
		session.runConvertToBowlerScript();
	}

	@FXML
	void openHomePage(ActionEvent ae) {
		try {
			java.awt.Desktop.getDesktop().browse(new java.net.URI("https://cadoodlecad.com"));
		} catch (Exception e) {
			com.neuronrobotics.sdk.common.Log.error(e);
		}
	}

	@FXML
	void onMakeRobot(ActionEvent e) {
		com.neuronrobotics.sdk.common.Log.debug("Make robot");
		robotLab.makeRobot();
		session.setKeyBindingFocus();
	}

	@FXML
	void onDropToWorkplane(ActionEvent e) {
		session.onDrop();
		session.setKeyBindingFocus();
	}

	// onObjectWorkplane
	@FXML
	void onObjectWorkplane(ActionEvent e) {
		session.objectWorkplane();

	}

	@FXML
	void onSearch(ActionEvent event) {
		if (pallet == null)
			return;
		if (pallet.isSearchMode()) {
			pallet.setSearchMode(false, searchField);
		} else {
			pallet.setSearchMode(true, searchField);
		}
		BowlerStudio.runLater(() -> {
			searchField.setDisable(!pallet.isSearchMode());
		});
		searchField.requestFocus();
		// session.setKeyBindingFocus();
	}

	@FXML
	void onAlign(ActionEvent event) {

		session.onAlign();
		session.setKeyBindingFocus();
	}

	@FXML
	void onRedo(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Redo");
		ap.navigateHistory(file -> {
			if (!session.isPhysicsActive())
				file.forward();
		});
		session.setKeyBindingFocus();
	}

	@FXML
	void onUndo(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Undo");
		ap.navigateHistory(file -> {
			if (!session.isPhysicsActive())
				file.back();
		});
		session.setKeyBindingFocus();
	}

	@FXML
	void onPaste(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Paste");
		session.onPaste();
		session.setKeyBindingFocus();
	}

	@FXML
	void onCopy(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On copy");
		session.setCopyListToCurrentSelected();
		session.setKeyBindingFocus();
	}

	@FXML
	void onDelete(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Delete");
		session.onDelete();
		session.setKeyBindingFocus();
	}

	@FXML
	void onCruise(ActionEvent event) {
		session.onCruise();
		session.setKeyBindingFocus();
	}

	@FXML
	void timelineDrawerEvent(ActionEvent e) {
		try {
			setTimelineOpenState(!timelineOpen);
			ConfigurationDatabase.put("CaDoodle", "CaDoodleTimelineShow", timelineOpen);
		} catch (Throwable t) {
			com.neuronrobotics.sdk.common.Log.error(t);
		}
		session.setKeyBindingFocus();
	}

	@FXML
	void robotLabDrawerEvent(ActionEvent e) {
		try {
			setRobotLabOpenState(!session.isRobotLabOpen());
			ConfigurationDatabase.put("CaDoodle", "robotLabOpen", session.isRobotLabOpen());
		} catch (Throwable t) {
			com.neuronrobotics.sdk.common.Log.error(t);
		}
		session.setKeyBindingFocus();
	}

	private void setRobotLabOpenState(boolean tm) {
		// tm=false;
		if (tm == session.isRobotLabOpen())
			return;
		ObservableList<String> c = robotLabDrawerArrow.getStyleClass();
		c.clear();
		if (tm) {
			c.add("open-drawer");
			robotPanelLayout.setOpen(true);
		} else {
			c.add("close-drawer");
			robotPanelLayout.setOpen(false);
			BowlerKernel.runLater(() -> RobotLabDrawer.setDisable(session.numberSelected() == 0));

		}
		session.setRobotLabOpen(tm);
		robotLab.setRobotLabOpenState(tm);
	}

	@FXML
	void componentTreeDrawerEvent(ActionEvent e) {
		setComponentTreeOpenState(!componentTreeOpen);
		session.setKeyBindingFocus();
	}

	private void setComponentTreeOpenState(boolean tm) {
		if (tm == componentTreeOpen)
			return;
		componentTreeOpen = tm;
		ObservableList<String> c = componentTreeDrawerArrow.getStyleClass();
		c.clear();
		if (tm) {
			c.add("open-drawer");
			// componentTreeDrawerArrow.setImage(imgTreeArrowClose);
			componentTreeHolder.setVisible(true);
			componentTreeHolder.setManaged(true);
		} else {
			c.add("close-drawer");
			// componentTreeDrawerArrow.setImage(imgTreeArrowOpen);
			componentTreeHolder.setVisible(false);
			componentTreeHolder.setManaged(false);
		}
	}

	private void setTimelineOpenState(boolean tm) {
		if (tm == timelineOpen)
			return;
		ObservableList<String> c = timelineImage.getStyleClass();
		c.clear();
		if (tm) {
			c.add("open-drawer");
			if (!timelineHolder.getChildren().contains(timelineGridPane))
				timelineHolder.getChildren().add(timelineGridPane);
			timelineHolder.minHeight(150);
		} else {
			c.add("close-drawer");
			if (timelineHolder.getChildren().contains(timelineGridPane))
				timelineHolder.getChildren().remove(timelineGridPane);
			timelineHolder.minHeight(0);
		}
		timelineOpen = tm;
		timelineManager.setOpenState(tm);
	}

	@FXML
	void onDrawer(ActionEvent event) {
		drawerOpen = !drawerOpen;
		ObservableList<String> c = drawrImage.getStyleClass();
		c.clear();
		if (drawerOpen) {
			c.add("open-drawer");
			drawerHolder.getChildren().add(drawerArea);
		} else {
			c.add("close-drawer");
			drawerHolder.getChildren().remove(drawerArea);
		}
		session.setKeyBindingFocus();
	}

	@FXML
	void onExport(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Export");
		Runnable onFinish = () -> {
			session.setKeyBindingFocus();
			com.neuronrobotics.sdk.common.Log.debug("ExportManager Close");
		};
		Runnable onClear = () -> {
			session.clearScreen();
			session.clearSelection();
		};
		ExportManager.launch(session, ap, onFinish, onClear);
		session.setKeyBindingFocus();
	}

	@FXML
	void onFitView(ActionEvent event) {
		session.submit(() -> {
			TransformNR scale = session.getFocusCenter();

			Runnable focus = () -> engine.focusOrientation(null,
					engine.worldFocusToUserFrame(new javafx.geometry.Point3D(scale.getX(), scale.getY(), scale.getZ())),
					engine.getFlyingCamera().getZoomDepth());
			if (Platform.isFxApplicationThread())
				focus.run();
			else
				Platform.runLater(focus);
		});
		session.setKeyBindingFocus();
	}

	void onOrentAndFocusView(ActionEvent event) {
		session.submit(() -> {
			TransformNR scale = session.getFocusCenter();
			TransformNR orient = scale.times(new TransformNR(new RotationNR(0, 0, -90)));
			Log.debug("WOrkplane interacetion " + orient.toSimpleString());
			if (session.getSelected().size() == 0 && CaDoodleFile.isWorkplaneNotOrigin(ap.get().getWorkplane())) {
				scale = ap.get().getWorkplane();
				orient = ap.get().getWorkplane().times(new TransformNR(new RotationNR(0, 0, -90)));
			}
			engine.focusOrientation(orient, new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
					engine.getFlyingCamera().getZoomDepth());
		});
		session.setKeyBindingFocus();
	}

	// onXorOperation
	@FXML
	void onXorOperation(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Xor");
		session.onXor();
		session.setKeyBindingFocus();
	}

	@FXML
	void onGroup(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Group");
		session.onGroup(false, false);
		session.setKeyBindingFocus();
	}

	@FXML
	void onHullOperation(ActionEvent e) {
		com.neuronrobotics.sdk.common.Log.debug("On Hull");
		session.onGroup(true, false);
		session.setKeyBindingFocus();
	}

	@FXML
	void onIntersectOperation(ActionEvent e) {
		com.neuronrobotics.sdk.common.Log.debug("On Intersect");
		session.onGroup(false, true);
		session.setKeyBindingFocus();
	}

	@FXML
	void onHideConnections(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug(" on Hide Physics Connections");
		session.setKeyBindingFocus();
	}

	@FXML
	void onHideNotes(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Hide Notes ");
		session.setKeyBindingFocus();
	}

	@FXML
	void onHideShow(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Hide Show");
		session.onHideShowOperation();

		session.setKeyBindingFocus();
	}

	@FXML
	void onHoleButton(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("Set to Hole ");
		session.setToHole();
		session.setKeyBindingFocus();
	}

	@FXML
	void onNewDoodle(ActionEvent event) {
		try {
			ap.newProject();
			new Thread(() -> {
				ap.get().initialize();
			}).start();
		} catch (IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
	}

	@FXML
	void onHome(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("Open the Project Select UI");
		// session.setKeyBindingFocus();
		if (holeButton != null)
			homeButton.setDisable(true);
		Runnable onFinish = () -> {
			if (session != null)
				session.setKeyBindingFocus();
			com.neuronrobotics.sdk.common.Log.debug("ProjectManager Close");
			BowlerStudio.runLater(() -> homeButton.setDisable(false));

		};
		Runnable onClear = () -> {
			if (session == null)
				return;
			session.clearSelection();
			session.clearScreen();
			session.getControls().clearSelection();
			session.getControls().setMode(SpriteDisplayMode.Default);
		};
		ProjectManager.launch(ap, onFinish, onClear);
	}

	@FXML
	void onHomeViewButton(ActionEvent event) {
		engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 15, -45)), new TransformNR(0, 0, 0),
				getZoom());
		session.setKeyBindingFocus();
	}

	@FXML
	void onImport(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Import");
		session.submit(() -> {
			Thread.setDefaultUncaughtExceptionHandler(Main.hand);
			ArrayList<String> extensions = getExtension();
			ExtensionFilter stl = new ExtensionFilter("CaDoodle Compatible", extensions);
			if (currentFile == null)
				currentFile = new File(System.getProperty("user.home") + "/Desktop/");

			File last = FileSelectionFactory.GetFile(currentFile, false, stl);
			importAFile(last);
			session.setKeyBindingFocus();
		});
	}

	private ArrayList<String> getExtension() {
		ArrayList<String> extensions = new ArrayList<>();
		// extensions.add("*");
		for (String s : new StlLoader().getFileExtension())
			extensions.add("*." + s);

		for (String s : new SvgLoader().getFileExtension())
			extensions.add("*." + s);

		for (String s : new GroovyHelper().getFileExtension())
			extensions.add("*." + s);

		for (String s : new BlenderLoader().getFileExtension())
			extensions.add("*." + s);

		for (String s : new FreecadLoader().getFileExtension())
			extensions.add("*." + s);

		for (String s : new OpenSCADLoader().getFileExtension())
			extensions.add("*." + s);

		for (String s : new CaDoodleLoader().getFileExtension())
			extensions.add("*." + s);
		for (String s : new ThreeMFLoader().getFileExtension())
			extensions.add("*." + s);
		for (String s : new StepLoader().getFileExtension())
			extensions.add("*." + s);
		extensions.add("*.zip");
		return extensions;
	}

	private Thread importAFile(File last) {
		Log.debug("Attempt to import " + last.getAbsolutePath());
		if (last == null)
			return null;

		String lowerCase = last.getName().toLowerCase();
		if (lowerCase.endsWith(".zip")) {
			Log.debug("Zip archive detected");
			ap.loadFromZip(last);
		} else {
			boolean check = false;
			ArrayList<String> extension = getExtension();
			for (String s : extension) {
				if (lowerCase.endsWith(s.substring(1).toLowerCase())) {
					check = true;
					break;
				}
			}

			if ((last != null) && check) {
				currentFile = last;
				com.neuronrobotics.sdk.common.Log.debug("Adding file " + last);
				AddFromFile addFromFile = new AddFromFile();
				AddFromFile toAdd = addFromFile.set(last, ap.get());
				return session.addOp(toAdd);
			}
		}
		return null;
	}

	@FXML
	void onLock(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Lock Selected");
		session.lockToggle();
		session.setKeyBindingFocus();
	}

	@FXML
	void onMirror(ActionEvent event) {
		session.onMirror();
		session.setKeyBindingFocus();
	}

	// @FXML
	// void onModeling(ActionEvent event) {
	// com.neuronrobotics.sdk.common.Log.error("Select Modeling View");
	// session.setKeyBindingFocus();
	// }

	@FXML
	void onNotesClick(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Notes");
		session.setKeyBindingFocus();
	}
	//
	// @FXML
	// void onPhysics(ActionEvent event) {
	// com.neuronrobotics.sdk.common.Log.error("On Physics Mode Selected");
	// session.setKeyBindingFocus();
	// }

	@FXML
	void onRuler(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Add Ruler");
		ruler.setActive(true);
		session.setMode(SpriteDisplayMode.PLACING);
		ruler.startPick(() -> {
			if (session.selectedSnapshot().size() > 0)
				session.setMode(SpriteDisplayMode.Default);
			else
				session.setMode(SpriteDisplayMode.Clear);
			session.updateControls();
		});
		session.setKeyBindingFocus();
	}

	@FXML
	void onSetCategory(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Set Category, re-lod object pallet");
		pallet.onSetCategory();
		session.setKeyBindingFocus();
	}

	@FXML
	void onSettings(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Settings");
		SettingsManager.launch(this);
		session.setKeyBindingFocus();
	}

	@FXML
	void onShowHidden(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Show Hidden");
		session.showAll();
		session.setKeyBindingFocus();
	}

	@FXML
	void onUngroup(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Ungroup");

		session.onUngroup();
		session.setKeyBindingFocus();
	}

	@FXML
	void onVisibility(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Visibility Menu opening");
		session.setKeyBindingFocus();
	}

	@FXML
	void onWorkplane(ActionEvent event) {
		session.submit(() -> {
			session.setMode(SpriteDisplayMode.PLACING);
			session.workplane.pickPlane(() -> {
				ruler.disableRulerMode();
				session.save();
				// session.setMode(SpriteDisplayMode.Default);
				// session.updateControls();
			}, () -> { // Run always
				session.setMode(SpriteDisplayMode.Default);
				session.updateControls();
			}, ruler);
			session.setKeyBindingFocus();
		});
	}

	@FXML
	void onZoomIn(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("Zoom In");
		engine.setZoom((int) engine.getFlyingCamera().getZoomDepth() + 40);
		session.setKeyBindingFocus();
	}

	@FXML
	void onZoomOut(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("Zoom Out");

		engine.setZoom((int) engine.getFlyingCamera().getZoomDepth() - 40);
		session.setKeyBindingFocus();
	}

	@FXML
	void setName(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("Set Project Name to " + fileNameBox.getText());
		ap.get().setProjectName(fileNameBox.getText());
		session.setKeyBindingFocus();
		session.save();
	}

	@FXML
	void showAll(ActionEvent event) {
		com.neuronrobotics.sdk.common.Log.debug("On Show All");
		session.showAll();
		session.setKeyBindingFocus();
	}

	@FXML // This method is called by the FXMLLoader when initialization is complete
	void initialize() {
		robotPanelLayout = new RobotPanelLayout(RobotLabHolder, robotLabTabPane);
		assert anchorPanForConfiguration != null
				: "fx:id=\"anchorPanForConfiguration\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert buttonGrid != null : "fx:id=\"buttonGrid\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert colorPickerHolder != null
				: "fx:id=\"colorPickerHolder\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert configurationGrid != null
				: "fx:id=\"configurationGrid\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert controlBar != null : "fx:id=\"controlBar\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert copyButton != null : "fx:id=\"copyButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert cruiseButton != null
				: "fx:id=\"cruiseButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert deleteButton != null
				: "fx:id=\"deleteButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert drawerArea != null : "fx:id=\"drawerArea\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert drawerButton != null
				: "fx:id=\"drawerButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert drawerGrid != null : "fx:id=\"drawerGrid\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert drawerHolder != null
				: "fx:id=\"drawerHolder\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert drawrImage != null : "fx:id=\"drawrImage\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert export != null : "fx:id=\"export\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert fileNameBox != null : "fx:id=\"fileNameBox\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert fitViewButton != null
				: "fx:id=\"fitViewButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert groupButton != null : "fx:id=\"groupButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert hideSHow != null : "fx:id=\"hideSHow\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert holeButton != null : "fx:id=\"holeButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert homeButton != null : "fx:id=\"homeButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert homeViewButton != null
				: "fx:id=\"homeViewButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert importButton != null
				: "fx:id=\"importButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert lockButton != null : "fx:id=\"lockButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert lockUnlockTooltip != null
				: "fx:id=\"lockUnlockTooltip\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert mirronButton != null
				: "fx:id=\"mirronButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert notesButton != null : "fx:id=\"notesButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert objectPallet != null
				: "fx:id=\"objectPallet\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert pasteButton != null : "fx:id=\"pasteButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		// assert physicsButton != null
		// : "fx:id=\"physicsButton\" was not injected: check your FXML file
		// 'MainWindow.fxml'.";
		assert redoButton != null : "fx:id=\"redoButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert rulerButton != null : "fx:id=\"rulerButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert settingsButton != null
				: "fx:id=\"settingsButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert shapeCategory != null
				: "fx:id=\"shapeCategory\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert shapeConfiguration != null
				: "fx:id=\"shapeConfiguration\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert shapeConfigurationBox != null
				: "fx:id=\"shapeConfigurationBox\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert shapeConfigurationHolder != null
				: "fx:id=\"shapeConfigurationHolder\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert showAllButton != null
				: "fx:id=\"showAllButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert snapGrid != null : "fx:id=\"snapGrid\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert topBar != null : "fx:id=\"topBar\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert totalApplicationBackground != null
				: "fx:id=\"totalApplicationBackground\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert undoButton != null : "fx:id=\"undoButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert ungroupButton != null
				: "fx:id=\"ungroupButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert view3d != null : "fx:id=\"view3d\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert viewControlCubeHolder != null
				: "fx:id=\"viewControlCubeHolder\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert visbilityButton != null
				: "fx:id=\"visbilityButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert workplaneButton != null
				: "fx:id=\"workplaneButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert zoomInButton != null
				: "fx:id=\"zoomInButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert zoomOutButton != null
				: "fx:id=\"zoomOutButton\" was not injected: check your FXML file 'MainWindow.fxml'.";
		assert timelineButton != null : "optionProvide button failed";
		assert optionProvide != null : "Timeline button failed";
		assert optionsConsume != null : "optionsConsume button failed";
		assert objectWorkplane != null : "objectWorkplane button failed";

		try {

			engine = new BowlerStudio3dEngine("CAD window");
			engine.setAdaptiveOrbitEnabled(true);
			Debug3dProvider.setProvider(new IDebug3dProvider() {

				@Override
				public void clearScreen() {
					engine.clearUserNode();
				}

				@Override
				public void addObject(Object o) {
					engine.addObject(o, ap.get().getSelf());
				}
			});
			engine.rebuild(true, hand);
			ap.setEngine(engine);
			try {
				setCameraPerspectiveMode(othographicMode);
				paneOverlay2D = new Pane();
				paneOverlay2D.setStyle("-fx-background-color: TRANSPARENT;");
				paneOverlay2D.setMouseTransparent(true);

				engine.setOverlayPane(paneOverlay2D);

				ap.addListener(this);

				session = new SelectionSession(engine, ap, ruler);
				ruler.initialize(engine.getRulerGroup(), engine.getRulerInWorkplaneOffset(), engine.getRulerOffset(),
						session);

				selectionBox = new SelectionBox(session, view3d, engine, ap, paneOverlay2D);

				setUpNavigationCube();
				setUp3dEngine();
				setUpColorPicker();
				timelineManager.set(timelineScroll, timeline, session, engine, timelineShowButtons, timelineShowAll,
						timelineAddOpShow, timelineResizeShow, timelineAllignShow, timelineGroupShow, timelineHideShow,
						timelineMirrorShow, timelineFilletShow, timelineExtrudeShow, timelineRadialShow,
						timelineLinearShow, timelineDeleteShow, timelineMoveObjectShow, timelineOtherShow,
						timelineBezierLoftShow);
				label = new Label(shapeConfiguration.getText());
				renameBtn = new Button(ap.getTranslation("rename"));

				session.set(label, shapeConfiguration, shapeConfigurationBox, shapeConfigurationHolder,
						configurationGrid, null, engine, colorPickerHolder, colorPaletteController, snapGrid,
						parametrics, lockButton, lockImage, intersectButton, xorButton, timelineManager,
						objectWorkplane, dropToWorkplane, memUsage, renameBtn, MaterialGrid, materialPanel);
				session.setButtons(copyButton, deleteButton, pasteButton, hideSHow, mirronButton, cruiseButton,
						breakUpButton, simplifyButton);
				session.setRobotLabButton(RobotLabDrawer);
				session.setGroup(groupButton);
				session.setUngroup(ungroupButton);
				session.setShowHideImage(showHideImage);
				session.setAlignButton(alignButton);
				session.setAdvancedButtons(filletButton, extrudeButton, hexDistributeButton, boltHoleButton, hullButton,
						bendButton);
				session.setConvertButtons(convertToBlenderButton, convertToFreeCADButton, convertToOpenSCADButton,
						convertToBowlerScriptButton, breakUpButton, simplifyButton);
				// do this after setting up the session
				setupEngineControls();
				ComponentTreePanel componentTreePanel = new ComponentTreePanel(componentTreeHolder, session, ap);
				ap.addListener(componentTreePanel);
				setComponentTreeOpenState(false);

				try {
					SettingsManager.setServerState();
					if (SettingsManager.clientStateSet()) {
						com.neuronrobotics.sdk.common.Log.debug("Server connected, client running remote");
					}
				} catch (Exception e) {
					com.neuronrobotics.sdk.common.Log.error(e);

				}
				try {
					setCadoodleFile();
					// Threaded load happens after UI opens
					setupFile();
				} catch (Exception e) {
					SplashManager.closeSplashOnFailure();
					com.neuronrobotics.sdk.common.Log.error(e);
					try {
						Thread.sleep(3000);
					} catch (InterruptedException e1) {
						// TODO Auto-generated catch block
						e1.printStackTrace();
					}
					System.exit(1);
				}
				fileNameBox.setOnKeyTyped(ev -> {
					onNameTyped();
				});
				setupCSGEngine();
				SplashManager.setClosePreventer(() -> {
					if (!ap.isOpen())
						return false;
					return ap.get().isInitializing();
				});
				setTimelineOpenState((boolean) ConfigurationDatabase.get("CaDoodle", "CaDoodleTimelineShow", true));
				session.setRobotLabOpen((boolean) ConfigurationDatabase.get("CaDoodle", "robotLabOpen", false));
				timeline.getChildren().clear();
				// RobotLabDrawerImage
				if (!session.isRobotLabOpen()) {
					robotPanelLayout.setOpen(false);
				}
				if (!timelineOpen) {
					timelineHolder.getChildren().remove(timelineScroll);
				}
				timelineManager.setOpenState(timelineOpen);
				BowlerStudio.runLater(200, () -> {
					setAdvancedMode(ap.isAdvancedMode());
				});
			} catch (Exception e) {
				SplashManager.closeSplashOnFailure();
				com.neuronrobotics.sdk.common.Log.error("Failed to load main window!");
				com.neuronrobotics.sdk.common.Log.error(e);
				try {
					Thread.sleep(1000);
				} catch (InterruptedException e1) {
					// TODO Auto-generated catch block
					e1.printStackTrace();
				}
				System.exit(1);
			}

			// Prevent the timeline scroll pane to affect other areas
			timelineHolder.setPrefWidth(32767);
			// Prevent border color change when selecting the scroll pane
			// timelineScroll.setFocusTraversable(false);
			makeEditableTitle(shapeConfiguration);
			ap.setStyleSheet(totalApplicationBackground);
			// SubScene roots do not inherit stylesheets from enclosing parents
			javafx.beans.binding.Bindings.bindContent(engine.getRoot().getStylesheets(),
					totalApplicationBackground.getStylesheets());
			ap.resetAllStyleSheets();
			registerPanelSuppression();

		} catch (Exception e) {
			SplashManager.closeSplashOnFailure();
			com.neuronrobotics.sdk.common.Log.error("Failed to load main window!");
			com.neuronrobotics.sdk.common.Log.error(e);
			try {
				Thread.sleep(1000);
			} catch (InterruptedException e1) {
				// TODO Auto-generated catch block
				e1.printStackTrace();
			}
			System.exit(1);
		}

	}

	/**
	 * Makes a TitledPane's title editable on double-click. Call this after adding
	 * the pane to an Accordion (or any scene).
	 */
	public void makeEditableTitle(TitledPane pane) {
		renameBtn.getStyleClass().add("normal-button");
		TextField textField = new TextField();
		textField.setPrefWidth(20);
		textField.setVisible(false);
		textField.setTextFormatter(new TextFormatter<>(change -> {
			String newText = change.getControlNewText();
			if (newText.length() <= 30 && change.getText().matches("[a-zA-Z0-9.,!]*")) {
				return change;
			}
			change.setText(ExportManager.toValidFilename(change.getText()));
			return change;
		}));
		GridPane graphic = new EditableTitleGraphic(label, textField, renameBtn);

		pane.setText("");
		pane.setGraphic(graphic);

		// Rename button starts edit mode
		renameBtn.setOnAction(e -> {
			if (session.getCurrentStateSelected().size() != 1)
				return;
			textField.setText(label.getText());
			label.setVisible(false);
			textField.setVisible(true);
			renameBtn.setDisable(true);
			textField.selectAll();
			textField.requestFocus();
		});

		// Commit on Enter
		textField.setOnAction(e -> commitTitle(textField, renameBtn));

		// Commit on focus lost
		textField.focusedProperty().addListener((obs, wasFocused, isNowFocused) -> {
			if (!isNowFocused)
				commitTitle(textField, renameBtn);
		});

		// Cancel on Escape
		textField.setOnKeyPressed(e -> {
			if (e.getCode() == KeyCode.ESCAPE) {
				textField.setText(label.getText()); // discard
				commitTitle(textField, renameBtn);
			}
		});
	}

	private void commitTitle(TextField textField, Button renameBtn) {

		String newText = textField.getText().trim();
		if (newText.contentEquals(label.getText()) && !textField.isVisible())
			return;
		if (!newText.isEmpty()) {
			label.setText(newText);
		}
		textField.setVisible(false);
		label.setVisible(true);
		renameBtn.setDisable(false); // re-enable when done
		session.setUserDefinedName(newText);
	}

	private void onNameTyped() {
		nameTyped = System.currentTimeMillis();
		if (nameTypeDelay == null) {
			nameTypeDelay = new Thread(() -> {
				while ((System.currentTimeMillis() - nameTyped) < 3000) {
					try {
						Thread.sleep(100);
					} catch (InterruptedException e) {
						break;
					}

				}
				com.neuronrobotics.sdk.common.Log.debug("Set Project Name to " + fileNameBox.getText());
				ap.get().setProjectName(fileNameBox.getText());
				session.save();
				nameTypeDelay = null;
			});
			nameTypeDelay.start();
		}
	}

	private void setupCSGEngine() {
		CSG.setPreventNonManifoldTriangles(false);
		CSG.setProgressMoniter((currentIndex, finalIndex, type, intermediateShape) -> {
			int i = currentIndex + 1;
			double percent = ((double) i) / ((double) finalIndex) * 100;
			String name = "";
			if (intermediateShape != null)
				name = intermediateShape.getName();
			String x = name + " " + type.trim() + " " + String.format(Locale.US, "%.1f", percent) + "% finished : " + i
					+ " of " + finalIndex;
			if (SplashManager.isVisibleSplash()) {
				// com.neuronrobotics.sdk.common.Log.debug("MainController.setupCSGEngine():: "
				// + x);
				int s = x.indexOf(' ');
				SplashManager.onLogUpdate(x.substring(s, x.length()));
			}
			session.updateMemoryDisplay();
		});
	}

	public void loadActive(MainController mainController) throws Exception {
	}

	private void setupFile() {
		session.submit(() -> {
			Thread.setDefaultUncaughtExceptionHandler(Main.hand);
			try {
				// cadoodle varable set on the first instance of the listener fireing
				SplashManager.renderSplashFrame(3, "Initialize Model");

				// ap.get().initialize();
				// session.save();
				// BowlerStudio.runLater(() -> shapeConfiguration.setExpanded(true));
				// do {
				// Thread.sleep(100);
				// SplashManager.closeSplash();
				// } while (SplashManager.isVisibleSplash());
				//
				BowlerStudio.runLater(() -> onHome(null));
				BowlerStudio.runLater(() -> session.setKeyBindingFocus());
				BowlerStudio.runLater(() -> cancel());
				// JavaFX startup freeze workaround
				BowlerStudio.runLater(() -> {
					Stage s = newStage != null ? newStage : engine.getWindow();
					double h = s.getHeight();
					s.setHeight(h - 1);
					BowlerStudio.runLater(() -> s.setHeight(h));
				});
				// BowlerStudio.go();
			} catch (Exception e) {
				SplashManager.closeSplashOnFailure();
				com.neuronrobotics.sdk.common.Log.error(e);
			}
		});

	}

	private void setUpColorPicker() {
		try {
			FXMLLoader loader = new FXMLLoader(MainController.class.getResource("ColorPalette.fxml"),
					ActiveProject.getLangaugePack());

			Parent colorPalette = loader.load();
			colorPaletteController = loader.getController();
			colorPaletteController.setOnColorSelected(color -> {
				session.setColor(color);
				session.setKeyBindingFocus();
			});

			colorPickerHolder.getChildren().setAll(colorPalette);

			AnchorPane.setTopAnchor(colorPalette, 0.0);
			AnchorPane.setBottomAnchor(colorPalette, 0.0);
			AnchorPane.setLeftAnchor(colorPalette, 0.0);
			AnchorPane.setRightAnchor(colorPalette, 0.0);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	private void setUp3dEngine() {

		BowlerStudio.runLater(() -> {
			engine.setFocusTraversable(false);
			BowlerStudio.runLater(() -> {
				// Add the 3d environment
				engine.addTo(view3d);
				// Camera controls on the container as well as the SubScene, so orbit and
				// zoom still work where child picking does not reach the SubScene.
				engine.reattachMouseHandlers();

				// Overlay pane for 2D-lines
				view3d.getChildren().add(paneOverlay2D);
				AnchorPane.setTopAnchor(paneOverlay2D, 0.0);
				AnchorPane.setRightAnchor(paneOverlay2D, 0.0);
				AnchorPane.setBottomAnchor(paneOverlay2D, 0.0);
				AnchorPane.setLeftAnchor(paneOverlay2D, 0.0);
			});
		});

		engine.setControlsMap(new IControlsMap() {

			@Override
			public boolean timeToCancel(MouseEvent event) {
				return false;
			}

			@Override
			public boolean isZoom(ScrollEvent t) {
				return (ScrollEvent.SCROLL == t.getEventType());
			}

			@Override
			public boolean isSlowMove(MouseEvent event) {
				return false;
			}

			@Override
			public boolean isRotate(MouseEvent me) {
				boolean shiftDown = me.isShiftDown();
				boolean primaryButtonDown = me.isPrimaryButtonDown();
				boolean secondaryButtonDown = me.isSecondaryButtonDown();
				boolean ctrl = me.isControlDown();
				if (ctrl && primaryButtonDown && (!shiftDown))
					return true;
				if ((!shiftDown) && secondaryButtonDown)
					return true;
				return false;
			}

			@Override
			public boolean isMove(MouseEvent me) {
				boolean shiftDown = me.isShiftDown();
				boolean primaryButtonDown = me.isPrimaryButtonDown();
				boolean secondaryButtonDown = me.isSecondaryButtonDown();
				boolean middle = me.isMiddleButtonDown();
				boolean ctrl = me.isControlDown();
				if (middle)
					return true;
				if ((shiftDown) && secondaryButtonDown)
					return true;
				if (ctrl && shiftDown && primaryButtonDown)
					return true;

				return false;
			}
		});
		engine.getFlyingCamera().bind(navigationCube.getFlyingCamera());
		navigationCube.getFlyingCamera().bind(engine.getFlyingCamera());
		onHomeViewButton(null);
		engine.addListener(this);

		layerHolder.widthProperty().addListener((observable, oldValue, newValue) -> {
			engine.setWidth(newValue.doubleValue());
			onChange(engine.getFlyingCamera());
		});

		layerHolder.heightProperty().addListener((observable, oldValue, newValue) -> {
			engine.setHeight(newValue.doubleValue());
			onChange(engine.getFlyingCamera());
		});
		// Handle drag over event
		engine.setOnDragOver(event -> {
			if (session.isPhysicsActive())
				return;
			if (!engine.isSubScene(event.getGestureSource()) && event.getDragboard().hasFiles()) {
				event.acceptTransferModes(TransferMode.COPY);
			}
			event.consume();
		});

		// Handle drag dropped event
		engine.setOnDragDropped(event -> {
			if (session.isPhysicsActive())
				return;
			Dragboard db = event.getDragboard();
			if (db.hasFiles()) {
				List<File> files = db.getFiles();
				session.submit(() -> {
					Thread.setDefaultUncaughtExceptionHandler(Main.hand);
					for (File file : files) {
						com.neuronrobotics.sdk.common.Log.debug("File dropped: " + file.getAbsolutePath());
						// Process the file as needed

						Thread t = importAFile(file);
						if (t != null)
							try {
								t.join();
							} catch (InterruptedException e) {
								com.neuronrobotics.sdk.common.Log.error(e);
							}

					}
				});
			}
			event.setDropCompleted(true);
			event.consume();
		});
		img = new ThumbnailImage();
		CaDoodleFile.setImageEngine(new ImagePorviderInterface() {
			@Override
			public WritableImage get(CSGDatabaseInstance instance, List<CSG> incomingToDisplay, File destination)
					throws com.neuronrobotics.bowlerstudio.creature.NoImageException, IOException {
				// TODO Auto-generated method stub
				return img.get(instance, incomingToDisplay, destination);
			}
		});
	}

	public static double groundScale() {
		return 1;
	}

	private void setUpNavigationCube() {
		navigationCube = new BowlerStudio3dEngine("NaviCube");
		navigationCube.rebuild(false);
		navigationCube.setZoom(-400);
		navigationCube.lockZoom();
		navigationCube.lockMove();
		navigationCube.setMouseScale(10);

		BowlerStudio.runLater(() -> {
			navigationCube.setFocusTraversable(false);
			viewControlCubeHolder.widthProperty().addListener((observable, oldValue, newValue) -> {
				navigationCube.setWidth(newValue.doubleValue());
			});

			viewControlCubeHolder.heightProperty().addListener((observable, oldValue, newValue) -> {
				navigationCube.setHeight(newValue.doubleValue());
			});

			BowlerStudio.runLater(() -> {
				navigationCube.addTo(viewControlCubeHolder);
			});

		});

		ViewCube.createTexturedCube(navigationCube);
	}

	@Override
	public void onUpdate(List<CSG> currentState, CaDoodleOperation source, CaDoodleFile fi) {
		BowlerStudio.runLater(() -> {
			redoButton.setDisable(!ap.get().isForwardAvailable());
			undoButton.setDisable(!ap.get().isBackAvailable());
		});
		BowlerStudio.runLater(() -> {
			ObservableList<String> c = showAllImage.getStyleClass();
			c.clear();
			if (session.isAnyHidden()) {
				c.add("lit-bulb-icon");

				showAllButton.setDisable(false);
			} else {
				c.add("dark-bulb-icon");

				showAllButton.setDisable(true);
			}
		});
		// if (this.source != source) {
		// session.save();
		// }
		this.source = source;
	}

	private boolean isInitializing() {
		return ap.get().getPercentInitialized() < 0.9;
	}

	private void setCadoodleFile() {
		// All this needs to be instantiated after the engine is created
		ruler.setWorkplane(session.workplane);
		if (ap.isOpen())
			ruler.setWP(ap.get().getWorkplane());
		else
			ruler.setWP(new TransformNR());
		pallet = new ShapesPallet(shapeCategory, objectPallet, session, ap, session.workplane);
		session.workplane.placeWorkplaneVisualization();
		selectionBox.setWorkplaneManager(session.workplane);
		robotLab = new RobotLab(session, ap, baseRobotBox, makeRobotButton, calibrationStandButton, robotLabTabPane,
				bodyTab, headTab, robotScriptsTab, robotScriptsContent, advancedTab, RobotBasePanel, controllerGrid,
				controllerFeaturesGrid, session.workplane, controllersVBox, robotFeaturesComparison, optionProvide,
				optionsConsume, wheelOptionGrid, legsOptionGrid, armsOptionGrid, engine, ruler, session.getControls());
		BowlerStudio.runLater(() -> {
			onChange(engine.getFlyingCamera());
		});
		session.setLimbs(robotLab.getManager());

	}

	private void handleMovement(KeyEvent event) {
		if (session.isPhysicsActive())
			return;
		double dist = 1;
		if (event.isShiftDown())
			dist = 3;
		switch (event.getCode()) {
			case UP :
			case DOWN :
			case LEFT :
			case RIGHT :
				break;
			default :
				return; // not a movement key, ignore
		}

		boolean ctrl = Manipulation.isControlOrCommandPressed(event);

		boolean up = heldKeys.contains(KeyCode.UP);
		boolean down = heldKeys.contains(KeyCode.DOWN);
		boolean left = heldKeys.contains(KeyCode.LEFT);
		boolean right = heldKeys.contains(KeyCode.RIGHT);

		// cancel out opposite pairs so UP+DOWN or LEFT+RIGHT doesn't drift
		if (up && down) {
			up = false;
			down = false;
		}
		if (left && right) {
			left = false;
			right = false;
		}

		double x = 0, y = 0, z = 0;

		if (up) {
			if (ctrl)
				z += dist;
			else
				x += dist;
		}
		if (down) {
			if (ctrl)
				z -= dist;
			else
				x -= dist;
		}
		if (left)
			y += dist;
		if (right)
			y -= dist;

		if (x != 0 || y != 0 || z != 0)
			session.moveInCameraFrame(new TransformNR(x, y, z));
	}

	/** Request panel suppression on the active main window; safe from any thread or before initialization. */
	public static void setSuppressionMode(boolean suppressed) {
		suppressionRequested = suppressed;
		refreshSuppressionMode();
	}

	private static void refreshSuppressionMode() {
		if (suppressionController.isPresent())
			runSuppressionOnFx(() -> suppressionController.ifPresent(MainController::updatePanelSuppression));
	}

	/** Acquire an independent lockout request; close it on every completion path. */
	public static SuppressionLease acquireSuppression() {
		SuppressionLease lease = new SuppressionLease();
		suppressionHolds.incrementAndGet();
		try {
			refreshSuppressionMode();
			return lease;
		} catch (RuntimeException | Error failure) {
			try {
				lease.close();
			} catch (RuntimeException | Error cleanup) {
				failure.addSuppressed(cleanup);
			}
			throw failure;
		}
	}

	public static final class SuppressionLease implements AutoCloseable {
		private final AtomicBoolean released = new AtomicBoolean();

		private SuppressionLease() {
		}

		@Override
		public void close() {
			if (released.compareAndSet(false, true)) {
				suppressionHolds.decrementAndGet();
				refreshSuppressionMode();
			}
		}
	}

	/** Includes physics suppression; releasing an external request does not unlock an active simulation. */
	public static boolean isSuppressionMode() {
		return suppressionRequested || suppressionHolds.get() > 0 || suppressionController
				.map(controller -> controller.session != null && controller.session.isPhysicsActive()).orElse(false);
	}

	void registerPanelSuppression() {
		runSuppressionOnFx(() -> {
			suppressionController = Optional.of(this);
			updatePanelSuppression();
			if (newStage != null)
				newStage.addEventHandler(WindowEvent.WINDOW_HIDDEN, event -> unregisterPanelSuppression());
		});
	}

	void unregisterPanelSuppression() {
		runSuppressionOnFx(() -> {
			if (suppressionController.filter(controller -> controller == this).isPresent())
				suppressionController = Optional.empty();
		});
	}

	private static void runSuppressionOnFx(Runnable action) {
		if (Platform.isFxApplicationThread())
			action.run();
		else
			Platform.runLater(action);
	}

	void updatePanelSuppression() {
		boolean physicsActive = session != null && session.isPhysicsActive();
		if (physicsActive)
			heldKeys.clear();
		boolean suppressed = suppressionRequested || suppressionHolds.get() > 0 || physicsActive;
		editorPanelSuppression.setSuppressedExcept(suppressed, viewControlCubeHolder, controlBar, buttonGrid,
				drawerArea, timelineHolder, componentTreeHolder, AdvancedBooleanOpsMenuHolder, fileNameBox, newDoodle);
		if (suppressed)
			AccordionSections.collapseAll(shapeConfigurationBox, shapeConfiguration, materialPanel);
	}

	private void setupEngineControls() {
		session.addPhysicsModeListener(this::updatePanelSuppression);


		selectionBox.setPressEvent(event -> {
			if (session.isPhysicsActive())
				return;
			resetArmed = true;
			timeOfClick = System.currentTimeMillis();
			// A press that reaches the selection plane is a background click: the plane
			// spans the viewport and sits behind every object, so an object click never
			// lands here. Decided from the node that received the event, because on the
			// capture phase the PickResult has not been populated yet (node == null) and
			// isEventACancel() therefore always answered false.
			if (isBackgroundCancelGesture(event))
				cancel();
		});

		// engine.getSubScene().addEventFilter(MouseEvent.MOUSE_PRESSED,event->{
		// if (event.isPrimaryButtonDown())
		// sb.activate(event);
		// });

		session.setKeyBindingFocus();
		// SubScene subScene = engine.getSubScene();
		engine.addKeyFilter(KeyEvent.KEY_RELEASED, event -> {
			heldKeys.remove(event.getCode());
		});
		engine.addKeyFilter(KeyEvent.KEY_PRESSED, this::handleEditorKeyPressed);
		engine.addKeyFilter(KeyEvent.KEY_TYPED, this::handleEditorKeyTyped);
	}

	void handleEditorKeyPressed(KeyEvent event) {
		if (session.isPhysicsActive())
			return;
		if (session.isFocused() || robotLab.isFocused()) {
			return;
		}
		heldKeys.add(event.getCode());
		if (event.getCode() == KeyCode.ESCAPE) {
			session.workplane.cancel();
			BowlerStudio.runLater(() -> {
				if (session.isPhysicsActive())
					return;
				session.setKeyBindingFocus();
				robotLab.onCancel();
				onChange(engine.getFlyingCamera());
			});
			return;
		}
		if (SplashManager.isVisibleSplash() || ap.get().isOperationRunning()) {
			event.consume();
			Log.error("Rejecting keypress " + event + " spash: " + SplashManager.isVisibleSplash()
					+ " operation running status " + ap.get().isOperationRunning());
			return;
		}
		if (session.workplane.isActive()) {
			event.consume();
			return;
		}

		if (ap.get().isOperationRunning())
			return;
		if ((event.getCode() == KeyCode.UP) || (event.getCode() == KeyCode.DOWN) || (event.getCode() == KeyCode.LEFT)
				|| (event.getCode() == KeyCode.RIGHT) || (event.getCode() == KeyCode.TAB)) {
			switch (event.getCode()) {
				case UP :
				case DOWN :
				case LEFT :
				case RIGHT :
					handleMovement(event);
				default :
					break;
			}
			// com.neuronrobotics.sdk.common.Log.error("Arrows " + event.getCode());
			// Consume the event to prevent default focus traversal
			event.consume();
		}
		if ((event.getCode() == KeyCode.BACK_SPACE) || (event.getCode() == KeyCode.DELETE)) {
			session.onDelete();
			// Handle the backspace or delete key press
			event.consume(); // Prevents the event from being processed further
		}
	}

	void handleEditorKeyTyped(KeyEvent event) {
		if (session.isPhysicsActive()) {
			if ("f".equalsIgnoreCase(event.getCharacter()) && !event.isControlDown() && !event.isMetaDown()
					&& !event.isAltDown() && !session.isFocused() && !robotLab.isFocused()) {
				onFitView(null);
				event.consume();
			}
			return;
		}
		if (session.isFocused() || robotLab.isFocused()) {
			return;
		}
		if (!Manipulation.isControlOrCommandPressed(event) && "l".equalsIgnoreCase(event.getCharacter())) {
			session.onAlign();
			event.consume();
			return;
		}

		if (event.getCode() != KeyCode.ESCAPE) {
			if (session.workplane.isActive()) {
				event.consume();
				return;
			}
		}
		if (SplashManager.isVisibleSplash() || ap.get().isOperationRunning()) {
			event.consume();
			Log.error("Rejecting keypress " + event + " spash: " + SplashManager.isVisibleSplash()
					+ " operation running status " + ap.get().isOperationRunning());
			return;
		}

		String character = event.getCharacter();
		if (character.isEmpty())
			return;

		boolean ctrl = Manipulation.isControlOrCommandPressed(event);
		boolean shift = event.isShiftDown();

		int raw = character.charAt(0);
		char key = (ctrl && raw < 32) ? (char) (raw + 64) : Character.toUpperCase((char) raw);
		com.neuronrobotics.sdk.common.Log
				.debug("Got " + key + " " + (ctrl ? "ctrl" : "") + " " + (shift ? "shift" : ""));
		if (ctrl) {
			switch (key) {
				case 'Z' : // Ctrl+Z / Ctrl+Shift+Z - Undo
					com.neuronrobotics.sdk.common.Log.debug("Undo");
					session.workplane.cancel();
					ap.navigateHistory(file -> {
						if (!session.isPhysicsActive())
							file.back();
					});

					break;
				case 'Y' : // Ctrl+Y - Redo
					com.neuronrobotics.sdk.common.Log.debug("Redo");
					ap.navigateHistory(file -> {
						if (!session.isPhysicsActive())
							file.forward();
					});
					break;
				case 'G' :
					if (shift) { // Ctrl+Shift+G - Ungroup
						com.neuronrobotics.sdk.common.Log.debug("Un-Group");
						session.onUngroup();
					} else { // Ctrl+G - Group
						onGroup(null);
					}
					break;
				case 'A' : // Ctrl+A - Select All
					com.neuronrobotics.sdk.common.Log.debug("Select All");
					session.selectAll();
					break;
				case 'C' : // Ctrl+C - Copy
					session.setCopyListToCurrentSelected();
					break;
				case 'V' : // Ctrl+V - Paste
					session.onPaste();
					break;
				case 'D' : // Ctrl+D - Duplicate
					session.Duplicate();
					break;
				case 'H' :
					if (shift) { // Ctrl+Shift+H - Show All
						session.showAll();
					} else { // Ctrl+H - Hide/Show Toggle
						session.onHideShowOperation();
					}
					break;
				case 'L' : // Ctrl+L - Lock Toggle
					session.lockToggle();
					break;
				case 'W' : // Ctrl+L - Lock Toggle
					session.wireMeshModeToggle();
					break;
				default :
					com.neuronrobotics.sdk.common.Log.error("CTRL+" + key + " unhandled (raw: " + raw + ")");
					break;
			}
		} else {
			session.submit(() -> {
				if (session.isPhysicsActive())
					return;
				// this can cause the bounds to be recomputed
				TransformNR scale = session.getFocusCenter();
				BowlerStudio.runLater(() -> {
					if (session.isPhysicsActive())
						return;
					switch (key) {
						case 'P' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 15, -45)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Ortho");
							new TransformNR(0, 0, 0, new RotationNR(0, 0, -90));
							break;

						case '1' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 0, 0)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Front");
							break;
						case '2' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 90, 0)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Left");
							break;
						case '3' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 180, 0)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Back");
							break;
						case '4' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, -90, 0)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Right");
							break;
						case '5' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 0, 90)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Bottom");
							break;
						case '6' :
							engine.focusOrientation(new TransformNR(0, 0, 0, new RotationNR(0, 0, -90)),
									new TransformNR(scale.getX(), -scale.getY(), -scale.getZ()),
									engine.getFlyingCamera().getZoomDepth());
							com.neuronrobotics.sdk.common.Log.debug("Event NavigationCube: Top");
							break;

						case 'W' : // W - Workplane
							com.neuronrobotics.sdk.common.Log.debug("Workplane");
							onWorkplane(null);
							break;
						case '-' : // - - Zoom Out
							com.neuronrobotics.sdk.common.Log.debug("Zoom out");
							onZoomOut(null);
							break;
						case '+' : // + - Zoom In
							com.neuronrobotics.sdk.common.Log.debug("Zoom in");
							onZoomIn(null);
							break;
						case 'F' : // F - Fit View
							com.neuronrobotics.sdk.common.Log.debug("Fit view");
							onFitView(null);
							break;
						case 'O' : // F - Fit View
							com.neuronrobotics.sdk.common.Log.debug("Orent view");
							onOrentAndFocusView(null);
							break;
						case 'H' : // H - Set Hole
							com.neuronrobotics.sdk.common.Log.debug("Set to Hole");
							session.setToHole();
							break;
						case 'S' : // S - Set Solid
							com.neuronrobotics.sdk.common.Log.debug("Set to solid");
							session.setToSolid();
							break;
						case 'D' : // D - Drop
							com.neuronrobotics.sdk.common.Log.debug("Drop");
							session.onDrop();
							break;
						case 'E' : // E - Object Workplane Toggle
							com.neuronrobotics.sdk.common.Log.debug("Call Object WP toggle");
							session.objectWorkplane();
							break;
						case 'C' : // C - Cruise
							com.neuronrobotics.sdk.common.Log.debug("Cruse");
							session.onCruise();
							break;
						case 'T' : // T - Toggle Transparent
							com.neuronrobotics.sdk.common.Log.debug("Transparent toggle");
							session.toggleTransparent();
							break;
						case 'M' : // M - Mirror
							com.neuronrobotics.sdk.common.Log.debug("Mirror");
							session.onMirror();
							break;
						case 'R' :
							com.neuronrobotics.sdk.common.Log.debug("Ruler");
							onRuler(null);
							break;
						default :
							com.neuronrobotics.sdk.common.Log.error("Unhandled key: " + key + " (raw: " + raw + ")");
							break;
					}
				});
			});
		}
	}

	private void cancel() {
		if (session.isPhysicsActive())
			return;
		com.neuronrobotics.sdk.common.Log.debug("MainController:Cancel event");
		session.cancelControllerMoveMode();
		if (session.timeoutMoveThread != null)
			return;
		session.submit(() -> {
			if (session.isPhysicsActive())
				return;
			try {
				session.setMode(SpriteDisplayMode.Default);
				if (session.workplane.isTemporaryPlane()) {
					ap.get().setWorkplane(new TransformNR());
					session.workplane.placeWorkplaneVisualization();
					session.workplane.clearTemporaryPlane();
				}
			} catch (Exception ex) {
				Log.error(ex);
			}
			session.clearSelection();
			BowlerStudio.runLater(() -> {
				if (session.isPhysicsActive())
					return;
				session.setKeyBindingFocus();
				robotLab.onCancel();
				onChange(engine.getFlyingCamera());
			});
		});
	}

	/**
	 * Whether a press on the selection plane should clear the selection.
	 *
	 * <p>
	 * A press that reaches the selection plane is a background click: the plane
	 * spans the viewport and sits behind every object, so object presses land on
	 * the object instead. This deliberately does not consult
	 * {@code event.getPickResult()}, whose node is still null while the event is on
	 * the capture phase.
	 *
	 * <p>
	 * Modifier gestures are left alone so the camera controls can keep them.
	 */
	static boolean isBackgroundCancelGesture(MouseEvent event) {
		return event.isPrimaryButtonDown() && !event.isControlDown() && !event.isShiftDown();
	}

	public void updateUIElements() {
		onChange(engine.getFlyingCamera());
	}

	@Override
	public void onChange(VirtualCameraMobileBase camera) {
		if (session.isPhysicsActive())
			return;
		double zoom = camera.getZoomDepth();
		double az = camera.getPanAngle();
		double el = camera.getTiltAngle();
		// com.neuronrobotics.sdk.common.Log.error("Elevation "+el);
		// if (el < -90 || el > 90) {
		// ground.setVisible(false);
		// } else {
		// ground.setVisible(true);
		// }
		double x = camera.getGlobalX();
		double y = camera.getGlobalY();
		double z = camera.getGlobalZ();
		double screenW = engine.getWidth();
		double screenH = engine.getHeight();
		session.onCameraChange(screenW, screenH, zoom, az, el, x, y, z, camera.getCamera().getFieldOfView());
		selectionBox.onCameraChange(screenW, screenH, zoom, az, el, x, y, z);
		// session.setKeyBindingFocus();
	}

	@Override
	public void onSaveSuggestion() {
		session.save();
	}

	@Override
	public void onInitializationDone() {
		MCPServerToggle();
	}

	public void MCPServerToggle() {
		Object object = ConfigurationDatabase.get("CaDoodle", "StartMCP_Server", "" + false);
		Object port = ConfigurationDatabase.get("CaDoodle", "StartMCP_Server_port",
				((int) (Math.random() * 35000) + 1024));
		boolean MCP = Boolean.parseBoolean(object.toString());
		int portNum = (int) Double.parseDouble(port.toString());
		MCPServer.DEFAULT_PORT = portNum;
		if (MCP)
			session.submit(() -> {
				if (mcpServer == null) {
					try {
						Thread.sleep(1500);
					} catch (InterruptedException e) {
						// TODO Auto-generated catch block
						e.printStackTrace();
					}
					mcpServer = new MCPServer();
					System.out.println("Starting MCP server...");
					try {
						session.submit(() -> mcpServer.start());
						Thread.sleep(200);
						System.out.println("MCP server.start() completed");
					} catch (Exception e) {
						System.out.println("Exception in MCP server thread: " + e.getMessage());
						e.printStackTrace();
					}

					Log.info("MCP Server (Streamable HTTP) started on http://127.0.0.1:" + MCPServer.DEFAULT_PORT
							+ MCPServer.MCP_PATH);

					// Register shutdown hook to stop MCP server
					Runtime.getRuntime().addShutdownHook(new Thread(() -> {
						if (mcpServer != null) {
							mcpServer.stop();
						}
					}));
					mcpServer.setDependencies(ap, session);
				} else
					session.submit(() -> mcpServer.setDependencies(ap, session));
			});
		else {
			if (mcpServer != null) {
				mcpServer.stop();
				mcpServer = null;
			}
		}
	}

	@Override
	public void onWorkplaneChange(TransformNR newWP) {
		ruler.setWP(newWP);
		if (CaDoodleFile.isWorkplaneNotOrigin(newWP)) {
			engine.hideGridLines();
		} else
			engine.showGridLines();
	}

	@Override
	public void onInitializationStart() {
		BowlerStudio.runLater(() -> {
			fileNameBox.setText(ap.get().getMyProjectName());
		});
	}

	@Override
	public void onRegenerateDone() {
		session.clearAlignObjectCache();
	}

	@Override
	public void onRegenerateStart(CaDoodleOperation source) {
		// Auto-generated method stub

	}

	@Override
	public void onTimelineUpdate(int num, WritableImage image) {
		// TODO Auto-generated method stub

	}

	private void setMaterialPanelPresent(boolean shouldBePresent) {
		boolean isPresent = shapeConfigurationBox.getPanes().contains(materialPanel);

		if (shouldBePresent && !isPresent) {
			shapeConfigurationBox.getPanes().add(materialPanel);
		} else if (!shouldBePresent && isPresent) {
			shapeConfigurationBox.getPanes().remove(materialPanel);
		}
	}

	public void setAdvancedMode(boolean advanced) {
		com.neuronrobotics.sdk.common.Log.debug("Advanced mode: " + advanced);
		if (!advanced) {
			setTimelineOpenState(false);
			setRobotLabOpenState(false);
			setComponentTreeOpenState(false);

		}
		setMaterialPanelPresent(advanced);
		session.setAdvancedMode(advanced);

		bigLogoImage.getStyleClass().clear();
		bigLogoImage.getStyleClass().add((advanced ? "biglogo-advanced" : "biglogo-cadoodle"));
		pallet.updateShapesPalletOptions(advanced);
		BowlerStudio.runLater(() -> {
			advancedButtons.setVisible(advanced);
			timelineButton.setVisible(advanced);
			intersectButton.setVisible(advanced);
			xorButton.setVisible(advanced);
			RobotLabDrawer.setVisible(advanced); // Disabled Robot lab while it is not feaature complete
			componentTreeDrawer.setVisible(advanced);
			filletButton.setVisible(advanced);
			renameBtn.setVisible(advanced);
			extrudeButton.setVisible(advanced);
			bezierLoftButton.setVisible(advanced);
			boltHoleButton.setVisible(advanced);
			hexDistributeButton.setVisible(advanced);

		});

	}

	public ActiveProject getActiveProject() {
		return ap;
	}

	public SelectionSession getSession() {
		return session;
	}

	public int getZoom() {
		if (engine != null) {
			if (engine.getFlyingCamera().isOrthographic())
				return (int) (ZOOM * engine.getFlyingCamera().getZoomScale());
			return (int) (ZOOM);
		}
		return ZOOM;
	}
}
