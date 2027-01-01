package com.commonwealthrobotics.robot.gamecontroller;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.function.DoubleConsumer;

import javafx.animation.AnimationTimer;
import javafx.beans.value.ChangeListener;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Window;

/** Continuous physics camera input; construct and use on the JavaFX thread. */
public final class PhysicsCameraInput {
	private final DoubleConsumer zoom;
	private final DoubleConsumer orbit;
	private final EnumSet<KeyCode> held = EnumSet.noneOf(KeyCode.class);
	private final EventHandler<KeyEvent> keyHandler = this::onKey;
	private final ChangeListener<Boolean> windowFocusListener = (observable, oldValue, focused) -> {
		if (!focused)
			reset();
	};
	private final ChangeListener<Window> windowListener = (observable, oldWindow, newWindow) -> {
		observeWindow(oldWindow, newWindow);
		reset();
	};
	private final ChangeListener<Node> focusOwnerListener = (observable, oldNode, newNode) -> {
		if (isTextInput(newNode))
			held.clear();
	};
	private final AnimationTimer timer = new AnimationTimer() {
		@Override
		public void handle(long now) {
			pulse(now);
		}
	};
	private Optional<Scene> scene = Optional.empty();
	private double controllerZoom;
	private double controllerOrbit;
	private boolean clockStarted;
	private long previousPulse;

	public PhysicsCameraInput(DoubleConsumer zoom, DoubleConsumer orbit) {
		this.zoom = Objects.requireNonNull(zoom, "zoom");
		this.orbit = Objects.requireNonNull(orbit, "orbit");
	}

	/** Attach to a scene; replacing a scene clears all held inputs. */
	public void start(Scene scene) {
		Objects.requireNonNull(scene, "scene");
		if (this.scene.filter(attached -> attached == scene).isPresent())
			return;
		stop();
		this.scene = Optional.of(scene);
		scene.addEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
		scene.addEventFilter(KeyEvent.KEY_RELEASED, keyHandler);
		scene.windowProperty().addListener(windowListener);
		scene.focusOwnerProperty().addListener(focusOwnerListener);
		observeWindow(null, scene.getWindow());
		timer.start();
	}

	/** Detach listeners and clear keyboard and controller holds. */
	public void stop() {
		timer.stop();
		if (scene.isPresent()) {
			Scene attached = scene.get();
			attached.removeEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
			attached.removeEventFilter(KeyEvent.KEY_RELEASED, keyHandler);
			attached.windowProperty().removeListener(windowListener);
			attached.focusOwnerProperty().removeListener(focusOwnerListener);
			observeWindow(attached.getWindow(), null);
			scene = Optional.empty();
		}
		reset();
	}

	/** Accept canonical axes; negative vertical means up, negative horizontal means left. */
	public boolean onControllerEvent(String name, float value) {
		if (!active())
			return false;
		boolean vertical = "arrow-up-down".equals(name);
		if (!vertical && !"arrow-left-right".equals(name))
			return false;
		if (!Float.isFinite(value))
			return false;
		double axis = Math.max(-1, Math.min(1, value));
		if (vertical)
			controllerZoom = -axis;
		else
			controllerOrbit = axis;
		return true;
	}

	private boolean active() {
		return scene.filter(attached -> attached.getWindow() == null || attached.getWindow().isFocused()).isPresent();
	}

	private void observeWindow(Window oldWindow, Window newWindow) {
		if (oldWindow != null)
			oldWindow.focusedProperty().removeListener(windowFocusListener);
		if (newWindow != null)
			newWindow.focusedProperty().addListener(windowFocusListener);
	}

	private void reset() {
		held.clear();
		controllerZoom = 0;
		controllerOrbit = 0;
		clockStarted = false;
	}

	private static boolean isTextInput(Node node) {
		for (Node current = node; current != null; current = current.getParent()) {
			if (current instanceof TextInputControl)
				return true;
		}
		return false;
	}

	private void onKey(KeyEvent event) {
		KeyCode code = event.getCode();
		if (!active() || (code != KeyCode.UP && code != KeyCode.DOWN && code != KeyCode.LEFT && code != KeyCode.RIGHT))
			return;
		boolean release = event.getEventType() == KeyEvent.KEY_RELEASED;
		if (release)
			held.remove(code);
		if (event.isShiftDown() || event.isControlDown() || event.isAltDown() || event.isMetaDown()
				|| isTextInput(scene.get().getFocusOwner())
				|| (event.getTarget() instanceof Node && isTextInput((Node) event.getTarget())))
			return;
		if (!release)
			held.add(code);
		event.consume();
	}

	void pulse(long now) {
		if (!active()) {
			reset();
			return;
		}
		if (!clockStarted) {
			previousPulse = now;
			clockStarted = true;
			return;
		}
		double seconds = (now - previousPulse) / 1_000_000_000.0;
		previousPulse = now;
		if (seconds <= 0)
			return;
		double zoomAxis = direction(KeyCode.UP, KeyCode.DOWN) + controllerZoom;
		double orbitAxis = direction(KeyCode.RIGHT, KeyCode.LEFT) + controllerOrbit;
		if (zoomAxis != 0)
			zoom.accept(Math.max(-1, Math.min(1, zoomAxis)) * 300 * seconds);
		if (orbitAxis != 0)
			orbit.accept(Math.max(-1, Math.min(1, orbitAxis)) * 60 * seconds);
	}

	private int direction(KeyCode positive, KeyCode negative) {
		return (held.contains(positive) ? 1 : 0) - (held.contains(negative) ? 1 : 0);
	}
}
