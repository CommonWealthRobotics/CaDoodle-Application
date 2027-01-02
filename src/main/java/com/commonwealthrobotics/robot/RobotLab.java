package com.commonwealthrobotics.robot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.external.GroovyEclipseExternalEditor;
import com.commonwealthrobotics.MainController;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.robot.gamecontroller.FxmlJogWidget;
import com.commonwealthrobotics.robot.gamecontroller.PhysicsCameraInput;
import com.commonwealthrobotics.robot.gamecontroller.MobileBaseJogController;
import com.commonwealthrobotics.robot.gamecontroller.RobotControllerScriptSession;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Affine;

public class RobotLab {

	private SelectionSession session;
	private ActiveProject ap;
	private volatile MobileBaseBuilder builder = null;
	private VBox baseRobotBox;
	private Button makeRobotButton;
	private final RobotCalibrationStandAction calibrationStand;
	private TabPane robotLabTabPane;
	private Tab bodyTab;
	private Tab headTab;
	private Tab advancedTab;
	private GridPane robotBasePanel;
	private GridPane controllerGrid;
	private ArrayList<ControllerOption> controllers = null;
	private ArrayList<LimbOption> limbOptions = null;
	private VBox controllersVBox;
	private GridPane robotFeaturesComparison;
	private GridPane wheelOptionGrid;
	private GridPane legsOptionGrid;
	private GridPane armsOptionGrid;
	private final RobotOptionResources optionResources = new RobotOptionResources();
	private final RobotDevicePanel devicePanel = new RobotDevicePanel();
	private LimbControlManager manager;
	private boolean updating;
	private boolean updatePending;
	private final List<RobotOptionTile> optionTiles = new ArrayList<>();
	private final RobotOptionPreview optionPreview;
	private final RobotPlacementSession placement;
	private final RobotFiducialPlacement fiducialPlacement;
	private final FxmlJogWidget jogController;
	private final RobotPhysicsPanel physicsPanel;
	private final PhysicsCameraTracking cameraTracking;
	private final PhysicsCameraInput cameraInput;
	private final RobotScriptsTab scriptsTab;
	private final RobotPartsTab partsTab;
	private final RobotFirmwareTab firmwareTab;
	private final RobotRestorationCoordinator restoration = new RobotRestorationCoordinator();
	private volatile Optional<MobileBase> restorationTarget = Optional.empty();
	private volatile boolean restoringBuilders;
	private final java.util.function.Supplier<MobileBaseJogController> jogFactory = MobileBaseJogController::new;
	private volatile MobileBaseJogController baseJog = jogFactory.get();
	private final java.util.function.Function<MobileBaseJogController, RobotControllerScriptSession> scriptFactory = this::newScriptSession;
	private volatile RobotControllerScriptSession controllerScript;
	private boolean physicsUiActive;
	private boolean bodyDisabledBeforePhysics;
	private boolean headDisabledBeforePhysics;

	public RobotLab(SelectionSession session, ActiveProject ap, VBox baseRobotBox, Button makeRobotButton,
			Button calibrationStandButton, TabPane robotLabTabPane, Tab bodyTab, Tab headTab, Tab robotScriptsTab,
			VBox robotScriptsContent, Tab advancedTab, GridPane robotBasePanel, GridPane controllerGrid,
			GridPane controllerFeaturesGrid, WorkplaneManager workplane, VBox controllersVBox,
			GridPane robotFeaturesComparison, VBox optionProvide, VBox optionsConsume, GridPane wheelOptionGrid,
			GridPane legsOptionGrid, GridPane armsOptionGrid, BowlerStudio3dEngine engine, RulerManager ruler,
			ControlSprites controlSprites) {
		this.session = session;
		this.ap = ap;
		this.baseRobotBox = baseRobotBox;
		robotBasePanel.add(devicePanel, 0, 7, GridPane.REMAINING, 1);
		GridPane.setHgrow(devicePanel, javafx.scene.layout.Priority.ALWAYS);
		this.makeRobotButton = makeRobotButton;
		this.robotLabTabPane = robotLabTabPane;
		this.bodyTab = bodyTab;
		this.headTab = headTab;
		this.advancedTab = advancedTab;
		scriptsTab = new RobotScriptsTab(robotScriptsTab, robotScriptsContent, work -> session.submit(work),
				BowlerStudio::runLater, (file, button) -> new GroovyEclipseExternalEditor().launch(file, button, () -> {
				}), Log::error, () -> ap.isOpen() ? Optional.of(ap.get().getCsgDBinstance()) : Optional.empty());
		partsTab = new RobotPartsTab(new Tab(), new VBox(8), work -> session.submit(work));
		firmwareTab = new RobotFirmwareTab(new Tab(), new VBox(8), work -> session.submit(work));
		updateRobotTabs(false);
		partsTab.getTab().selectedProperty().addListener((observable, oldValue, selected) -> refreshParts());
		firmwareTab.getTab().selectedProperty().addListener((observable, oldValue, selected) -> refreshFirmware());
		robotLabTabPane.sceneProperty().addListener((observable, oldScene, newScene) -> {
			if (newScene == null) {
				scriptsTab.diagnostics().close();
				partsTab.clear();
				firmwareTab.clear();
			} else
				scriptsTab.diagnostics().connect();
		});
		scriptsTab.getTab().selectedProperty().addListener((observable, oldValue, selected) -> {
			if (selected)
				scriptsTab.refresh(ap.get(), selectedBuilder());
		});
		cameraTracking = new PhysicsCameraTracking(engine);
		cameraInput = new PhysicsCameraInput(engine::zoomIncrement, degrees -> engine.moveCamera(new TransformNR(0, 0,
				0, new RotationNR(0, engine.getFlyingCamera().getTiltAngle() > 0 ? -degrees : degrees, 0))));
		jogController = new FxmlJogWidget(this::onControllerEvent);
		jogController.attachHardware(ap::get);
		jogController.setWalkingSpeedListener(speed -> baseJog.setWalkingSpeedMetersPerSecond(speed));
		baseJog.setWalkingSpeedMetersPerSecond(jogController.getWalkingSpeedMetersPerSecond());
		baseJog.setWalkingSpeedSupportListener(this::onControllerMode);
		baseJog.setModeListener(this::onControllerMode);
		controllerScript = scriptFactory.apply(baseJog);
		session.addRobotBodyMoveListener(this::stopController);
		session.addOperationStartListener(this::stopController);
		physicsPanel = new RobotPhysicsPanel(ap, session, this::restoreAfterPhysics, cameraTracking::update);
		advancedTab.setContent(new VBox(8, physicsPanel, jogController.getNode()));
		advancedTab.getContent().sceneProperty().addListener((observable, oldScene, newScene) -> {
			if (oldScene != null && newScene == null) {
				cameraInput.stop();
				cameraTracking.stop();
				physicsPanel.stop();
			} else if (newScene != null && physicsUiActive) {
				cameraInput.start(newScene);
			}
		});
		advancedTab.selectedProperty().addListener((observable, oldValue, selected) -> updateJogTarget());
		advancedTab.disabledProperty().addListener((observable, oldValue, disabled) -> updateJogTarget());
		jogController.getNode().disabledProperty().addListener((observable, oldValue, disabled) -> updateJogTarget());
		jogController.getNode().visibleProperty().addListener((observable, oldValue, visible) -> updateJogTarget());
		jogController.getNode().sceneProperty().addListener((observable, oldScene, newScene) -> updateJogTarget());

		this.robotBasePanel = robotBasePanel;
		this.controllerGrid = controllerGrid;
		optionPreview = new RobotOptionPreview(controllerFeaturesGrid, optionProvide, optionsConsume);
		placement = new RobotPlacementSession(session, workplane, this::onCancel);
		fiducialPlacement = new RobotFiducialPlacement(session, ap, workplane, this::updateDisplay);
		calibrationStand = new RobotCalibrationStandAction(session, ap, this::selectedRobotName, calibrationStandButton,
				() -> {
					placement.cancel();
					fiducialPlacement.cancel();
					stopController();
				});
		this.controllersVBox = controllersVBox;
		this.robotFeaturesComparison = robotFeaturesComparison;
		this.wheelOptionGrid = wheelOptionGrid;
		this.legsOptionGrid = legsOptionGrid;
		this.armsOptionGrid = armsOptionGrid;
		session.setUpdateRobotLab(() -> {
			if (session.isPhysicsActive())
				return;
			fiducialPlacement.selectionChanged();
			synchronized (RobotLab.this) {
				controllerScript.deactivate();
				BowlerStudio.runLater(scriptsTab::clear);
				builder = null;
				updateDisplay();
			}
		});
		setManager(new LimbControlManager(engine, session, ap, ruler, workplane, controlSprites));
		session.addPhysicsModeListener(this::updatePhysicsMode);
		updateDisplay();
	}

	private void updatePhysicsMode() {
		boolean active = session.isPhysicsActive();
		calibrationStand.refresh();
		restoration.physics(active);
		if (physicsUiActive == active)
			return;
		physicsUiActive = active;
		if (active) {
			Optional<MobileBase> followed = selectedBuilder().map(MobileBaseBuilder::getMobileBase);
			if (!followed.isPresent() && ap.get().getMobileBases().size() == 1)
				followed = Optional.of(ap.get().getMobileBases().iterator().next());
			followed.ifPresent(
					base -> cameraTracking.start(base, TransformFactory.affineToNr((Affine) base.getRootListener())));
			fiducialPlacement.cancel();
			bodyDisabledBeforePhysics = bodyTab.isDisable();
			headDisabledBeforePhysics = headTab.isDisable();
			bodyTab.setDisable(true);
			headTab.setDisable(true);
			advancedTab.setDisable(false);
			robotLabTabPane.setDisable(false);
			robotLabTabPane.getSelectionModel().select(advancedTab);
			if (jogController.getNode().getScene() != null)
				cameraInput.start(jogController.getNode().getScene());
			getManager().hideEditingControls();
		} else {
			cameraInput.stop();
			cameraTracking.stop();
			bodyTab.setDisable(bodyDisabledBeforePhysics);
			headTab.setDisable(headDisabledBeforePhysics);
			updateDisplay();
		}
	}

	public void setRobotLabOpenState(boolean isOpen) {
		if (!isOpen) {
			fiducialPlacement.cancel();
			jogController.disconnectHardware();
			restoration.cancel();
			physicsPanel.stop();
			BowlerStudio.runLater(scriptsTab::clear);
		}
		synchronized (this) {
			if (isOpen) {
				updateDisplay();
			} else {
				controllerScript.deactivate();
				jogController.reset();
				builder = null;
				getManager().hide();
			}
		}
	}

	public boolean isFocused() {
		return manager.isFocused() || hasFocusedTextInput(robotLabTabPane);
	}

	private static boolean hasFocusedTextInput(Node node) {
		if (node instanceof TextInputControl && node.isFocused())
			return true;
		// Tab contents belong to the lab even before their skins attach them as children;
		if (node instanceof TabPane) {
			for (Tab tab : ((TabPane) node).getTabs()) {
				if (hasFocusedTextInput(tab.getContent()))
					return true;
			}
		}
		if (node instanceof Parent) {
			for (Node child : ((Parent) node).getChildrenUnmodifiable()) {
				if (hasFocusedTextInput(child))
					return true;
			}
		}
		return false;
	}

	public void onCancel() {
		if (session.isPhysicsActive())
			return;
		session.cancelControllerMoveMode();
		fiducialPlacement.cancel();
		baseJog.reset();
		jogController.reset();
		placement.cancel();
		getManager().hide();
	}

	public synchronized void updateDisplay() {
		if (session.isPhysicsActive())
			return;
		if (updating) {
			updatePending = true;
			return;
		}
		updating = true;
		session.submit(() -> {
			try {
				if (session.isPhysicsActive())
					return;
				while (!ap.isOpen()) {
					if (session.isPhysicsActive())
						return;
					Thread.sleep(100);
				}
				while (!ap.get().isInitialized()) {
					if (session.isPhysicsActive())
						return;
					Thread.sleep(100);
				}
				if (session.isPhysicsActive())
					return;
				searchForBuilder();
				setupMainPanel();
				setupControllersPanel();
				setupLimbsPanel();
				setupTabs();
				getManager().update(builder);
			} catch (Exception e) {
				Log.error(e);
			} finally {
				synchronized (this) {
					updating = false;
					if (updatePending) {
						updatePending = false;
						updateDisplay();
					}
				}
			}
		});

	}

	private void setupMainPanel() {
		if (session.isPhysicsActive())
			return;
		MobileBaseBuilder displayedBuilder = builder;
		if (displayedBuilder != null) {
			for (AddRobotController controller : displayedBuilder.getControllers()) {
				ControllerOption option = controller.getController();
				optionResources.prepare(option, () -> option.build(ap.get()));
			}
			for (AddRobotLimb limb : displayedBuilder.getLimbs()) {
				LimbOption option = limb.getLimbOption();
				optionResources.prepare(option, () -> option.build(ap.get()));
			}
		}
		BowlerStudio.runLater(() -> {
			if (session.isPhysicsActive())
				return;
			controllersVBox.getChildren().clear();
			devicePanel.clear();
			robotFeaturesComparison.getChildren().clear();
			robotFeaturesComparison.setVisible(false);
			robotFeaturesComparison.setManaged(false);
			if (displayedBuilder == null) {
				controllersVBox.getChildren().add(new Label(RobotText.text("robot.noBuilder")));
				refreshOptions();
				return;
			}

			ArrayList<AddRobotController> controllers2 = displayedBuilder.getControllers();
			if (controllers2.size() == 0) {
				controllersVBox.getChildren().add(new Label(RobotText.text("robot.noControllers")));

			} else {
				ControllerFeatures combined = new ControllerFeatures();
				List<ControllerFeatures> requirements = new ArrayList<>();
				int num = 1;
				for (AddRobotController ac : controllers2) {
					ControllerOption controller = ac.getController();
					combined.add(controller.getProvides());
					requirements.add(RobotFeaturesView.orEmpty(controller.getConsumes()));
					Label summary = new Label(RobotText.text("robot.controller.summary", num,
							RobotText.controllerType(controller.getType())));
					summary.setWrapText(true);
					summary.setMinWidth(0);
					controllersVBox.getChildren().add(summary);
					num++;
				}
				for (AddRobotLimb c : displayedBuilder.getLimbs()) {
					LimbOption controller = c.getLimbOption();
					combined.add(controller.getProvides());
					requirements.add(RobotFeaturesView.orEmpty(controller.getConsumes()));
				}

				RobotFeaturesView.renderSummary(combined, requirements, robotFeaturesComparison);
				controllersVBox.getChildren().add(RobotFeaturesView.summaryWarning(combined, requirements));
			}
			int controllerNumber = 1;
			for (AddRobotController controller : controllers2) {
				String name = RobotText.text("robot.controller.summary", controllerNumber++,
						RobotText.controllerType(controller.getController().getType()));
				devicePanel.addDevice(name, controller.getController().getImage(),
						() -> session.isControllerMoveModeActive(controller), () -> {
							stopController();
							session.toggleControllerMoveMode(controller, controller.getNamesAddedInThisOperation());
						});
			}
			int limbNumber = 1;
			for (AddRobotLimb limb : displayedBuilder.getLimbs()) {
				String name = limb.getLimbOption().getName() + " (" + RobotText.number(limbNumber++, 0) + ")";
				devicePanel.addDevice(name, limb.getLimbOption().getImage(), () -> false, () -> {
					session.cancelControllerMoveMode();
					session.selectAll(limb.getNamesAddedInThisOperation());
				});
			}
			refreshOptions();
		});

	}

	private void refreshOptions() {
		if (session.isPhysicsActive())
			return;
		for (RobotOptionTile tile : optionTiles)
			tile.refresh();
		optionPreview.refresh();
		// Tab content is an unmanaged layout root; invalidate the owning control's cached size.
		robotLabTabPane.requestLayout();
	}

	private ControllerFeatures availableFeatures() {
		return builder == null ? new ControllerFeatures() : builder.getCapibilities();
	}

	private ControllerFeatures availableForController(ControllerOption option) {
		return availableFeatures().add(option.getProvides());
	}

	private synchronized void searchForBuilder() {
		builder = selectedBuilder().orElse(null);
	}

	private Optional<MobileBaseBuilder> selectedBuilder() {
		CaDoodleFile file = ap.get();
		if (file == null)
			return Optional.empty();
		HashMap<String, MobileBaseBuilder> robots = file.getRobots();
		List<CSG> selected = session.getSelectedCSG(session.selectedSnapshot());
		for (String name : robots.keySet()) {
			for (CSG shape : selected) {
				if (shape.getMobileBaseName().filter(name::equals).isPresent())
					return Optional.of(robots.get(name));
			}
		}
		return Optional.empty();
	}

	private Optional<String> selectedRobotName() {
		Optional<MobileBaseBuilder> selected = selectedBuilder();
		if (!selected.isPresent())
			return Optional.empty();
		return ap.get().getRobots().entrySet().stream().filter(entry -> entry.getValue() == selected.get())
				.map(java.util.Map.Entry::getKey).findFirst();
	}

	private Optional<MobileBase> selectedJogBase() {
		if (session.isRobotBodyMoveActive() || !session.isRobotLabOpen() || !advancedTab.isSelected()
				|| advancedTab.isDisabled() || jogController.getNode().isDisabled()
				|| !jogController.getNode().isVisible() || jogController.getNode().getScene() == null
				|| ap.get().isOperationRunning())
			return Optional.empty();
		return selectedBuilder().filter(selected -> selected == builder).map(MobileBaseBuilder::getMobileBase)
				.filter(MobileBase::isAvailable);
	}

	private synchronized void updateJogTarget() {
		if (restoringBuilders)
			return;
		baseJog.setMotionListener(this::onJoystickMotion);
		baseJog.setModeListener(this::onControllerMode);
		baseJog.setWalkingSpeedSupportListener(this::onControllerMode);
		Optional<MobileBase> target = selectedJogBase();
		if (!target.equals(restorationTarget)) {
			restoration.cancel();
			restorationTarget = target;
		}
		if (!target.isPresent()) {
			controllerScript.deactivate();
			return;
		}
		if (baseJog.isClosed()) {
			controllerScript.deactivate();
			baseJog = newJogController();
			controllerScript = scriptFactory.apply(baseJog);
		}
		try {
			controllerScript.activate(ap.get(), builder);
		} catch (Exception failure) {
			controllerScript.deactivate();
			Log.error(failure);
		}
	}

	private void onControllerEvent(String name, float value) {
		if (cameraInput.onControllerEvent(name, value))
			return;
		if (restoringBuilders)
			return;
		Optional<MobileBase> selected = selectedJogBase();
		if (!selected.isPresent()) {
			controllerScript.deactivate();
			return;
		}
		if (baseJog.getMobileBase().isPresent() && !selected.equals(baseJog.getMobileBase())) {
			controllerScript.deactivate();
			return;
		}
		if (baseJog.isClosed() && value != 0) {
			updateJogTarget();
			return;
		}
		if (selected.equals(baseJog.getMobileBase()))
			baseJog.onEvent(name, value);
	}

	void resetControllerInput(MobileBaseJogController controller) {
		if (baseJog == controller)
			jogController.reset();
	}

	private RobotControllerScriptSession newScriptSession(MobileBaseJogController controller) {
		return new RobotControllerScriptSession(controller, work -> session.submit(work), BowlerStudio::runLater,
				() -> resetControllerInput(controller));
	}

	private MobileBaseJogController newJogController() {
		MobileBaseJogController controller = jogFactory.get();
		controller.setMotionListener(this::onJoystickMotion);
		controller.setModeListener(this::onControllerMode);
		controller.setWalkingSpeedSupportListener(this::onControllerMode);
		controller.setWalkingSpeedMetersPerSecond(jogController.getWalkingSpeedMetersPerSecond());
		return controller;
	}

	private void onControllerMode() {
		BowlerStudio.runLater(() -> {
			jogController.setModeStatus(baseJog.getModeStatus());
			jogController.setWalkingSpeedSupported(baseJog.supportsWalkingSpeedOverride());
		});
	}

	private void onJoystickMotion() {
		MobileBaseJogController controller = baseJog;
		MobileBaseBuilder selected = builder;
		if (ap.isOpen() && selected != null) {
			CaDoodleFile file = ap.get();
			java.util.function.BooleanSupplier current = restoration.validity();
			java.util.function.BooleanSupplier valid = () -> current.getAsBoolean() && canRestore(file)
					&& builder == selected && baseJog == controller && restorationTarget.isPresent()
					&& restorationTarget.equals(controller.getMobileBase()) && !controller.isClosed();
			restoration.motion(controller.isMoving(), valid, () -> restoreBuilders(file,
					java.util.Collections.singletonList(selected), controller, true, valid));
		} else {
			restoration.cancel();
		}
		BowlerStudio.runLater(() -> {
			boolean moving = baseJog.isMoving();
			if (session.setEditingControlsSuppressed(moving) && !moving) {
				if (ap.isOpen() && session.isRobotLabOpen())
					getManager().update(selectedBuilder().orElse(null));
				else
					getManager().hide();
			}
		});
	}

	private void stopController() {
		fiducialPlacement.operationStarted();
		restoration.cancel();
		physicsPanel.stop();
		synchronized (this) {
			controllerScript.deactivate();
			baseJog.close();
		}
	}

	private boolean canRestore(CaDoodleFile file) {
		return file != null && ap.isOpen() && ap.get() == file && !session.isPhysicsActive()
				&& !file.isOperationRunning() && !file.isInitializing() && !file.isRegenerating();
	}

	private void restoreAfterPhysics(CaDoodleFile file) {
		List<MobileBaseBuilder> builders = new ArrayList<>(file.getRobots().values());
		if (builders.isEmpty())
			return;
		java.util.function.BooleanSupplier current = restoration.validity();
		java.util.function.BooleanSupplier valid = () -> current.getAsBoolean() && canRestore(file);
		restoration.stopped(valid, () -> restoreBuilders(file, builders, baseJog, false, valid));
	}

	private void restoreBuilders(CaDoodleFile file, List<MobileBaseBuilder> builders,
			MobileBaseJogController controller, boolean requireIdle, java.util.function.BooleanSupplier valid) {
		if (!valid.getAsBoolean() || !controller.beginRestoration(requireIdle))
			return;
		restoringBuilders = true;
		java.util.concurrent.CompletableFuture<MainController.SuppressionLease> suppression = new java.util.concurrent.CompletableFuture<>();
		BowlerStudio.runLater(() -> {
			try {
				physicsPanel.setRestoringBuilders(true);
				resetControllerInput(controller);
				suppression.complete(MainController.acquireSuppression());
			} catch (Throwable failure) {
				suppression.completeExceptionally(failure);
			}
		});
		// Only the background restoration worker waits; the FX thread never joins builder work;
		try (MainController.SuppressionLease ignored = suppression.join()) {
			RobotBuilderRestoration.restore(file, builders, valid, Log::error);
		} finally {
			controller.endRestoration();
			BowlerStudio.runLater(() -> {
				restoringBuilders = false;
				physicsPanel.setRestoringBuilders(false);
				updateJogTarget();
			});
		}
	}

	private void setupTabs() {
		if (session.isPhysicsActive())
			return;
		BowlerStudio.runLater(() -> {
			if (session.isPhysicsActive())
				return;
			boolean value = session.numberSelected() == 0;
			robotLabTabPane.setDisable(!ap.isOpen());
			bodyTab.setDisable(value);
			advancedTab.setDisable(!ap.isOpen());
			updateRobotTabs(ap.isOpen() && builder != null);
			jogController.getNode().setDisable(builder == null);
			scriptsTab.refresh(ap.get(), Optional.ofNullable(builder));
			refreshParts();
			refreshFirmware();
			if (makeRobotButton.getParent() == null)
				baseRobotBox.getChildren().add(0, makeRobotButton);
			makeRobotButton.setText(builder == null ? RobotText.text("mainwindow.make_robot") : "Move Feducial");
			makeRobotButton.setDisable(value || !ap.isOpen() || ap.get().isOperationRunning());
			calibrationStand.refresh();
			if (builder == null) {
				if (baseRobotBox.getChildren().contains(robotBasePanel))
					baseRobotBox.getChildren().remove(robotBasePanel);
				headTab.setDisable(true);
				if (!value && !advancedTab.isSelected() && !scriptsTab.getTab().isSelected()
						&& !partsTab.getTab().isSelected() && !firmwareTab.getTab().isSelected())
					robotLabTabPane.getSelectionModel().select(bodyTab);
			} else {
				if (!baseRobotBox.getChildren().contains(robotBasePanel))
					baseRobotBox.getChildren().add(robotBasePanel);
				headTab.setDisable(false);
			}
			updateJogTarget();
			robotLabTabPane.requestLayout();
		});
	}

	private void updateRobotTabs(boolean available) {
		List<Tab> robotTabs = Arrays.asList(scriptsTab.getTab(), partsTab.getTab(), firmwareTab.getTab());
		if (!available && robotTabs.contains(robotLabTabPane.getSelectionModel().getSelectedItem()))
			robotLabTabPane.getSelectionModel().select(bodyTab.isDisabled() ? advancedTab : bodyTab);
		for (Tab tab : robotTabs) {
			tab.setDisable(!available);
			if (available) {
				if (!robotLabTabPane.getTabs().contains(tab))
					robotLabTabPane.getTabs().add(robotLabTabPane.getTabs().indexOf(advancedTab), tab);
			} else
				robotLabTabPane.getTabs().remove(tab);
		}
	}

	private void refreshParts() {
		if (ap.isOpen() && builder != null && partsTab.getTab().isSelected())
			partsTab.refresh(ap.get());
		else
			partsTab.clear();
	}

	private void refreshFirmware() {
		if (!ap.isOpen() || builder == null || !firmwareTab.getTab().isSelected()) {
			firmwareTab.clear();
			return;
		}
		CaDoodleFile project = ap.get();
		firmwareTab.refresh(() -> RobotFirmwareCatalog.export(project), RobotFirmwareCatalog.labels(project));
	}

	private void setupLimbsPanel() {
		if (session.isPhysicsActive())
			return;
		try {
			if (limbOptions == null)
				limbOptions = LimbOption.getOptions();
			ArrayList<LimbOption> arms = new ArrayList<LimbOption>();
			ArrayList<LimbOption> legs = new ArrayList<LimbOption>();
			ArrayList<LimbOption> wheels = new ArrayList<LimbOption>();
			for (LimbOption o : limbOptions) {
				switch (o.getType()) {
					case arm :
					case flap :
					case hand :
					case head :
						arms.add(o);
						break;
					case leg :
						legs.add(o);
						break;
					case steerable :
					case wheel :
						wheels.add(o);
						break;
				}
			}
			setupLimbOption(arms, armsOptionGrid);
			setupLimbOption(legs, legsOptionGrid);
			setupLimbOption(wheels, wheelOptionGrid);
		} catch (Exception failure) {
			Log.error(failure);
		}
	}

	private void setupLimbOption(ArrayList<LimbOption> options, GridPane grid) {
		if (session.isPhysicsActive())
			return;
		for (int i = 0; i < options.size(); i++) {
			LimbOption o = options.get(i);
			int col = i % 3;
			int row = i / 3;
			setupAddLimbButton(o, row, col, grid);
		}
	}

	private void setupControllersPanel() {
		if (session.isPhysicsActive())
			return;
		try {
			if (controllers == null)
				controllers = ControllerOption.getOptions();
			for (int i = 0; i < controllers.size(); i++) {
				ControllerOption o = controllers.get(i);
				int col = i % 3;
				int row = i / 3;
				setupAddControllerButton(o, row, col);
			}
		} catch (Exception failure) {
			Log.error(failure);
		}
	}

	private void setupAddLimbButton(LimbOption option, int row, int col, GridPane grid) {
		if (session.isPhysicsActive()) {
			return;
		}
		if (!optionResources.prepare(option, () -> option.build(ap.get())))
			return;
		BowlerStudio.runLater(() -> {
			if (session.isPhysicsActive()) {
				return;
			}
			RobotOptionTile tile = optionResources.tile(option, () -> {
				RobotOptionTile created = new RobotOptionTile(option.getName(), RobotText.limbType(option.getType()),
						option.getImage(), option.getProvides(), option.getConsumes(), this::availableFeatures,
						optionPreview,
						() -> startDevicePlacement(
								() -> RobotFeaturesView.canAdd(availableFeatures(), option.getConsumes()),
								option::getIndicator, pose -> {
									AddRobotLimb add = new AddRobotLimb().setLimb(option)
											.setLocation(pose.times(LimbOption.LimbRotationOffset))
											.setNames(session.selectedSnapshot());
									ap.addOp(add).join();
									session.selectAll(add.getNamesAddedInThisOperation());
								}));
				optionTiles.add(created);
				return created;
			});
			tile.refresh();
			if (!grid.getChildren().contains(tile))
				grid.add(tile, col, row);
		});
	}

	private void setupAddControllerButton(ControllerOption option, int row, int col) {
		if (session.isPhysicsActive()) {
			return;
		}
		if (!optionResources.prepare(option, () -> option.build(ap.get())))
			return;
		BowlerStudio.runLater(() -> {
			if (session.isPhysicsActive()) {
				return;
			}
			RobotOptionTile tile = optionResources.tile(option, () -> {
				RobotOptionTile created = new RobotOptionTile(RobotText.controllerType(option.getType()),
						RobotText.text("robot.type.controller"), option.getImage(), option.getProvides(),
						option.getConsumes(), () -> availableForController(option), optionPreview,
						() -> startDevicePlacement(
								() -> RobotFeaturesView.canAdd(availableForController(option), option.getConsumes()),
								option::getIndicator, pose -> {
									AddRobotController add = new AddRobotController().setController(option)
											.setLocation(pose).setNames(session.selectedSnapshot());
									ap.addOp(add).join();
									session.selectAll(add.getNamesAddedInThisOperation());
								}));
				optionTiles.add(created);
				return created;
			});
			tile.refresh();
			if (!controllerGrid.getChildren().contains(tile))
				controllerGrid.add(tile, col, row);
		});
	}

	public void makeRobot() {
		if (session.isPhysicsActive())
			return;
		Optional.ofNullable(robotLabTabPane.getScene()).ifPresent(scene -> {
			placement.cancel();
			stopController();
			fiducialPlacement.start(scene);
		});
	}

	private void startDevicePlacement(java.util.function.BooleanSupplier supported,
			java.util.function.Supplier<CSG> indicator, RobotPlacementSession.PlacementAction action) {
		fiducialPlacement.cancel();
		placement.start(robotLabTabPane.getScene(), supported, indicator, action);
	}

	/**
	 * @return the manager
	 */
	public LimbControlManager getManager() {
		return manager;
	}

	/**
	 * @param manager
	 *            the manager to set
	 */
	public void setManager(LimbControlManager manager) {
		this.manager = manager;
	}

}
