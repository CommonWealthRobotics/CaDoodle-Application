package com.commonwealthrobotics.robot.gamecontroller;

import com.neuronrobotics.bowlerstudio.creature.AbstractGameController;
import com.neuronrobotics.bowlerstudio.creature.IGameControllerUpdateListener;
import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap;
import com.commonwealthrobotics.robot.RobotText;
import com.commonwealthrobotics.robot.gamecontroller.ControllerMapping.Mode;
import com.commonwealthrobotics.robot.gamecontroller.ControllerMapping.ModeStatus;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import java.util.ResourceBundle;
import java.util.function.DoubleConsumer;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Circle;
import javafx.stage.Window;

/**
 * Standalone FXML jog input using BowlerJInputDevice's event and mapping contract;
 * construct and use on the JavaFX application thread. Axes are right/down positive,
 * buttons are 0/1, and LT/RT share the signed analog-trig axis. Abstract controller
 * controls 0..3 are left vertical/horizontal and right vertical/horizontal;
 * directional getters return nonnegative magnitudes. Styling is inherited from
 * the host's application stylesheet.
 */
public final class FxmlJogWidget extends AbstractGameController {
	@FXML
	private Pane root;
	@FXML
	private Pane controllerBody;
	@FXML
	private Pane controllerSurface;
	@FXML
	private RadioButton poseMode;
	@FXML
	private RadioButton driveMode;
	@FXML
	private Label modeInstructions;
	@FXML
	private Pane walkingSpeedContainer;
	private final WalkingSpeedControl walkingSpeedControl;
	@FXML
	private Pane leftStick;
	@FXML
	private Pane rightStick;
	private final String controllerName;
	private final ResourceBundle resources;
	private boolean resetting;
	private boolean hardwareConnected;
	private boolean mappingPreview;
	private Optional<HardwareControllerSession> hardware = Optional.empty();
	private final Map<String, Button> visualButtons = new LinkedHashMap<>();
	@FXML
	private Pane controllerExtras;
	@FXML
	private Button connectHardware;
	@FXML
	private Button disconnectHardware;
	@FXML
	private Button configureHardware;
	private final Map<String, Float> values = new LinkedHashMap<>();
	private final List<IGameControlEvent> listeners = new ArrayList<>();
	private final List<IGameControllerUpdateListener> updateListeners = new ArrayList<>();
	private final List<Button> buttons = new ArrayList<>();
	private final List<VirtualStick> sticks = new ArrayList<>();
	private final ChangeListener<Boolean> focusListener = (observable, oldValue, focused) -> {
		if (!focused)
			reset();
	};
	private final ChangeListener<Window> windowListener = (observable, oldWindow, newWindow) -> watchWindow(oldWindow,
			newWindow);

	public FxmlJogWidget(IGameControlEvent output) {
		this("CaDoodle Virtual Controller", output);
	}

	public FxmlJogWidget(String controllerName, IGameControlEvent output) {
		this.controllerName = Objects.requireNonNull(controllerName, "controllerName");
		Objects.requireNonNull(output, "output");
		resources = RobotText.bundle();
		FXMLLoader loader = new FXMLLoader(FxmlJogWidget.class.getResource("FxmlJogWidget.fxml"), resources);
		loader.setController(this);
		try {
			loader.load();
		} catch (IOException e) {
			throw new UncheckedIOException("Unable to load virtual controller", e);
		}
		walkingSpeedControl = new WalkingSpeedControl(resources);
		walkingSpeedContainer.getChildren().add(walkingSpeedControl);
		addListeners(output);
		controllerBody.resize(540, 380);
		sticks.add(new VirtualStick(leftStick, this, "l-joy-left-right", "l-joy-up-down"));
		sticks.add(new VirtualStick(rightStick, this, "r-joy-left-right", "r-joy-up-down"));
		bind(loader, "a", "a-mode");
		bind(loader, "b", "b-mode");
		bind(loader, "x", "x-mode");
		bind(loader, "y", "y-mode");
		bind(loader, "lb", "l-trig-button");
		bind(loader, "rb", "r-trig-button");
		bind(loader, "start", "start");
		bind(loader, "select", "select");
		bindPair(loader, "up", "down", "arrow-up-down");
		bindPair(loader, "left", "right", "arrow-left-right");
		bindPair(loader, "lt", "rt", "analog-trig");
		controllerSurface.widthProperty().addListener(observable -> layout());
		controllerSurface.heightProperty().addListener(observable -> layout());
		root.disabledProperty().addListener((observable, wasDisabled, disabled) -> {
			if (disabled)
				reset();
		});
		root.visibleProperty().addListener((observable, wasVisible, visible) -> {
			if (!visible)
				reset();
		});
		root.sceneProperty().addListener((observable, oldScene, newScene) -> watchScene(oldScene, newScene));
	}

	public void attachHardware(Supplier<CaDoodleFile> project) {
		hardware.ifPresent(HardwareControllerSession::disconnect);
		HardwareControllerSession connection = new HardwareControllerSession(this, project);
		hardware = Optional.of(connection);
		connectHardware.setDisable(false);
		connectHardware.setOnAction(event -> connection.connect());
		disconnectHardware.setOnAction(event -> connection.disconnect());
		configureHardware.setOnAction(event -> connection.configure());
	}

	public void disconnectHardware() {
		hardware.ifPresent(HardwareControllerSession::disconnect);
	}

	public void setHardwareConnected(boolean connected) {
		reset();
		hardwareConnected = connected;
		updateInputAccess();
		connectHardware.setDisable(connected || !hardware.isPresent());
		disconnectHardware.setDisable(!connected);
		configureHardware.setDisable(!connected);
	}

	/** Hardware values already use the project's canonical mapping. */
	public void acceptHardwareValue(String axis, float value) {
		if (!Float.isFinite(value) || value < -1 || value > 1)
			throw new IllegalArgumentException("Controller values must be finite and in [-1, 1]");
		visualize(axis, value);
		setMappedValue(axis, value);
	}

	/** Preview animation never emits robot input. */
	public void visualize(String axis, float value) {
		for (VirtualStick stick : sticks) {
			double travel = stick.rim.getRadius() - stick.knob.getRadius();
			if (stick.horizontal.equals(axis))
				stick.knob.setTranslateX(value * travel);
			if (stick.vertical.equals(axis))
				stick.knob.setTranslateY(value * travel);
		}
		Button single = visualButtons.get(axis);
		if (single != null)
			single.setOpacity(value == 0 ? 1 : 0.45);
		Button negative = visualButtons.get(axis + "-");
		Button positive = visualButtons.get(axis + "+");
		if (negative != null)
			negative.setOpacity(value < 0 ? 0.45 : 1);
		if (positive != null)
			positive.setOpacity(value > 0 ? 0.45 : 1);
	}

	public void setMappingPreview(boolean preview) {
		mappingPreview = preview;
		controllerExtras.setVisible(!preview);
		controllerExtras.setManaged(!preview);
		updateInputAccess();
	}

	private void updateInputAccess() {
		boolean interactive = !mappingPreview && !hardwareConnected;
		controllerBody.setMouseTransparent(!interactive);
		for (Button button : buttons) {
			button.setFocusTraversable(interactive);
			if (!interactive && button.isFocused())
				root.requestFocus();
		}
	}

	public Pane getControllerBody() {
		return controllerBody;
	}

	public Node getNode() {
		return root;
	}

	public void setWalkingSpeedListener(DoubleConsumer listener) {
		walkingSpeedControl.setSpeedListener(listener);
	}

	public void setWalkingSpeedSupported(boolean supported) {
		walkingSpeedControl.setSupported(supported);
	}

	public double getWalkingSpeedMetersPerSecond() {
		return walkingSpeedControl.getWalkingSpeedMetersPerSecond();
	}

	/** Displays profile state only; the indicators never produce controller input. */
	public void setModeStatus(ModeStatus status) {
		Objects.requireNonNull(status, "status");
		poseMode.setSelected(status.getMode() == Mode.POSE);
		driveMode.setSelected(status.getMode() == Mode.DRIVE);
		if (status.getMode() == Mode.UNAVAILABLE) {
			modeInstructions.setText(resources.getString("robot.controller.mode.unavailable"));
		} else if (status.getDriveButton().isPresent() && status.getPoseButton().isPresent()) {
			modeInstructions
					.setText(new MessageFormat(resources.getString("robot.controller.mode.hint"), resources.getLocale())
							.format(new Object[]{status.getDriveButton().get(), status.getPoseButton().get()}));
		} else {
			modeInstructions.setText(resources.getString("robot.controller.mode.profileHint"));
		}
	}

	/** Release held controls when the host tab or drawer is hidden. */
	public void reset() {
		resetting = true;
		for (Button button : buttons) {
			button.disarm();
			button.setOpacity(1);
		}
		for (VirtualStick stick : sticks)
			stick.reset();
		resetting = false;
		for (String mapped : new ArrayList<>(values.keySet()))
			setMappedValue(mapped, 0);
	}

	private Button button(FXMLLoader loader, String id) {
		Button button = (Button) loader.getNamespace().get(id);
		buttons.add(button);
		return button;
	}

	private void bind(FXMLLoader loader, String id, String axis) {
		Button button = button(loader, id);
		visualButtons.put(axis, button);
		button.armedProperty().addListener((observable, oldValue, armed) -> setValue(axis, armed ? 1 : 0));
	}

	private void bindPair(FXMLLoader loader, String negativeId, String positiveId, String axis) {
		Button negative = button(loader, negativeId);
		Button positive = button(loader, positiveId);
		visualButtons.put(axis + "-", negative);
		visualButtons.put(axis + "+", positive);
		ChangeListener<Boolean> listener = (observable, oldValue, armed) -> setValue(axis,
				(positive.isArmed() ? 1 : 0) - (negative.isArmed() ? 1 : 0));
		negative.armedProperty().addListener(listener);
		positive.armedProperty().addListener(listener);
	}

	private void layout() {
		double scale = Math.min(controllerSurface.getWidth() / 540, controllerSurface.getHeight() / 380);
		controllerBody.setScaleX(scale);
		controllerBody.setScaleY(scale);
		controllerBody.relocate((controllerSurface.getWidth() - 540) / 2, (controllerSurface.getHeight() - 380) / 2);
	}

	private void watchScene(Scene oldScene, Scene newScene) {
		reset();
		if (oldScene != null)
			oldScene.windowProperty().removeListener(windowListener);
		if (newScene != null)
			newScene.windowProperty().addListener(windowListener);
		watchWindow(oldScene == null ? null : oldScene.getWindow(), newScene == null ? null : newScene.getWindow());
	}

	private void watchWindow(Window oldWindow, Window newWindow) {
		if (oldWindow != null)
			oldWindow.focusedProperty().removeListener(focusListener);
		if (newWindow != null)
			newWindow.focusedProperty().addListener(focusListener);
		reset();
	}

	public String getControllerName() {
		return controllerName;
	}

	public String getName() {
		return controllerName;
	}

	/** Returns the current mapped-axis value, or zero for a released axis. */
	public double getValue(String name) {
		Float value = values.get(Objects.requireNonNull(name, "name"));
		return value == null ? 0.0 : value.doubleValue();
	}

	public void addListeners(IGameControlEvent listener) {
		Objects.requireNonNull(listener, "listener");
		if (!listeners.contains(listener)) {
			listeners.add(listener);
		}
	}

	public void removeListeners(IGameControlEvent listener) {
		listeners.remove(listener);
	}

	public void clearListeners() {
		listeners.clear();
	}

	/** Persists the mapping used by subsequent input events. */
	public void map(String raw, String mapped) {
		Objects.requireNonNull(raw, "raw");
		Objects.requireNonNull(mapped, "mapped");
		reset();
		PersistantControllerMap.map(controllerName, raw, mapped);
	}

	public void setValue(String raw, float value) {
		if (resetting || hardwareConnected || mappingPreview)
			return;
		Objects.requireNonNull(raw, "raw");
		if (!Float.isFinite(value) || value < -1.0f || value > 1.0f) {
			throw new IllegalArgumentException("Controller values must be finite and in [-1, 1]");
		}
		setMappedValue(PersistantControllerMap.getMappedAxisName(controllerName, raw), value);
	}

	private void setMappedValue(String mapped, float value) {
		if (value == 0)
			value = 0.0f;
		if (getValue(mapped) == value) {
			return;
		}
		if (value == 0.0f) {
			values.remove(mapped);
		} else {
			values.put(mapped, value);
		}
		for (IGameControlEvent listener : new ArrayList<>(listeners)) {
			listener.onEvent(mapped, value);
		}
		fireGameControllerUpdate();
	}


	@Override
	public void addIGameControllerUpdateListener(IGameControllerUpdateListener listener) {
		Objects.requireNonNull(listener, "listener");
		if (!updateListeners.contains(listener)) {
			updateListeners.add(listener);
		}
	}

	@Override
	public void removeIGameControllerUpdateListener(IGameControllerUpdateListener listener) {
		updateListeners.remove(listener);
	}

	@Override
	public void clearIGameControllerUpdateListener() {
		updateListeners.clear();
	}

	@Override
	protected void fireGameControllerUpdate() {
		for (IGameControllerUpdateListener listener : new ArrayList<>(updateListeners)) {
			listener.onControllerUpdate(this);
		}
	}

	private double positive(String axis) {
		return Math.max(0.0, getValue(axis));
	}

	private double negative(String axis) {
		return Math.max(0.0, -getValue(axis));
	}

	@Override
	public double getControls0Plus() {
		return positive("l-joy-up-down");
	}

	@Override
	public double getControls0Minus() {
		return negative("l-joy-up-down");
	}

	@Override
	public double getControls1Plus() {
		return positive("l-joy-left-right");
	}

	@Override
	public double getControls1Minus() {
		return negative("l-joy-left-right");
	}

	@Override
	public double getControls2Plus() {
		return positive("r-joy-up-down");
	}

	@Override
	public double getControls2Minus() {
		return negative("r-joy-up-down");
	}

	@Override
	public double getControls3Plus() {
		return positive("r-joy-left-right");
	}

	@Override
	public double getControls3Minus() {
		return negative("r-joy-left-right");
	}

	@Override
	public double getNavUp() {
		return negative("arrow-up-down");
	}

	@Override
	public double getNavDown() {
		return positive("arrow-up-down");
	}

	@Override
	public double getNavLeft() {
		return negative("arrow-left-right");
	}

	@Override
	public double getNavRight() {
		return positive("arrow-left-right");
	}

	@Override
	public double getActionLeft() {
		return getValue("l-trig-button");
	}

	@Override
	public double getActionRight() {
		return getValue("r-trig-button");
	}

	/** Circular stick travel with independent touch capture for two-handed input. */
	private static final class VirtualStick {
		private final Pane surface;
		private final Circle knob;
		private final Circle rim;
		private final FxmlJogWidget controller;
		private final String horizontal;
		private final String vertical;
		private boolean mouseHeld;
		private int touchId = -1;

		VirtualStick(Pane surface, FxmlJogWidget controller, String horizontal, String vertical) {
			this.surface = surface;
			this.controller = controller;
			this.horizontal = horizontal;
			this.vertical = vertical;
			rim = (Circle) surface.getChildren().get(0);
			knob = (Circle) surface.getChildren().get(1);
			surface.setOnMousePressed(event -> {
				if (event.isSynthesized() || event.getButton() != MouseButton.PRIMARY || touchId != -1)
					return;
				mouseHeld = true;
				move(event.getSceneX(), event.getSceneY());
				event.consume();
			});
			surface.setOnMouseDragged(event -> {
				if (!mouseHeld || event.isSynthesized())
					return;
				move(event.getSceneX(), event.getSceneY());
				event.consume();
			});
			surface.setOnMouseReleased(event -> {
				if (!mouseHeld || event.isSynthesized() || event.getButton() != MouseButton.PRIMARY)
					return;
				reset();
				event.consume();
			});
			surface.setOnTouchPressed(event -> {
				if (touchId != -1 || mouseHeld)
					return;
				touchId = event.getTouchPoint().getId();
				event.getTouchPoint().grab(surface);
				move(event.getTouchPoint().getSceneX(), event.getTouchPoint().getSceneY());
				event.consume();
			});
			surface.setOnTouchMoved(event -> {
				if (event.getTouchPoint().getId() != touchId)
					return;
				move(event.getTouchPoint().getSceneX(), event.getTouchPoint().getSceneY());
				event.consume();
			});
			surface.setOnTouchReleased(event -> {
				if (event.getTouchPoint().getId() != touchId)
					return;
				event.getTouchPoint().ungrab();
				reset();
				event.consume();
			});
		}

		private void move(double sceneX, double sceneY) {
			Point2D point = surface.sceneToLocal(sceneX, sceneY);
			double x = point.getX() - rim.getCenterX();
			double y = point.getY() - rim.getCenterY();
			double travel = rim.getRadius() - knob.getRadius();
			double divisor = Math.max(travel, Math.hypot(x, y));
			x /= divisor;
			y /= divisor;
			knob.setTranslateX(x * travel);
			knob.setTranslateY(y * travel);
			controller.setValue(horizontal, (float) x);
			controller.setValue(vertical, (float) y);
		}

		void reset() {
			mouseHeld = false;
			touchId = -1;
			knob.setTranslateX(0);
			knob.setTranslateY(0);
			controller.setValue(horizontal, 0);
			controller.setValue(vertical, 0);
		}
	}

}
