package com.commonwealthrobotics.robot.gamecontroller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import com.commonwealthrobotics.robot.RobotText;
import com.commonwealthrobotics.robot.gamecontroller.ProjectControllerSettings.Selection;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.gamepad.ControllerEnvironment;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Dialog;
import javafx.stage.Window;
import javafx.util.Duration;
import net.java.games.input.Controller;
import net.java.games.input.Component;
import net.java.games.input.Event;
import net.java.games.input.EventQueue;

/** Raw JInput connection owned by one jog widget; all lifecycle calls run on the FX thread. */
public final class HardwareControllerSession {
	private enum State {
		DISCONNECTED, CHOOSING, MAPPING, CONNECTED
	}

	private final FxmlJogWidget widget;
	private final Supplier<CaDoodleFile> project;
	private final Timeline timeline;
	private final InputRouter router;
	private State state = State.DISCONNECTED;
	private Optional<CaDoodleFile> boundProject = Optional.empty();
	private Optional<Controller> controller = Optional.empty();
	private Optional<ControllerMappingWizard> wizard = Optional.empty();
	private Optional<Dialog<?>> dialog = Optional.empty();
	private boolean inputEnabled;
	private boolean configure;

	public HardwareControllerSession(FxmlJogWidget widget, Supplier<CaDoodleFile> project) {
		this.widget = Objects.requireNonNull(widget, "widget");
		this.project = Objects.requireNonNull(project, "project");
		router = new InputRouter(widget::acceptHardwareValue);
		timeline = new Timeline(new KeyFrame(Duration.millis(16), event -> poll()));
		timeline.setCycleCount(Timeline.INDEFINITE);
	}

	public void connect() {
		connect(false);
	}

	public void configure() {
		connect(true);
	}

	private void connect(boolean configure) {
		requireFxThread();
		disconnect();
		this.configure = configure;
		boundProject = Optional.ofNullable(project.get());
		if (!boundProject.isPresent())
			return;
		try {
			List<Device> devices = devices(ControllerEnvironment.getDefaultEnvironment().getControllers());
			if (devices.isEmpty()) {
				disconnect();
				message(Alert.AlertType.INFORMATION, "none");
				return;
			}
			Optional<Selection> saved = new ProjectControllerSettings(boundProject.get()).load();
			state = State.CHOOSING;
			timeline.playFromStart();
			if (devices.size() == 1) {
				select(devices.get(0), saved);
				return;
			}
			Device preferred = devices.get(0);
			for (Device device : devices)
				if (saved.isPresent() && device.matches(saved.get()))
					preferred = device;
			ChoiceDialog<Device> choice = new ChoiceDialog<>(preferred, devices);
			init(choice);
			choice.setHeaderText(text("choose"));
			dialog = Optional.of(choice);
			choice.setOnHidden(event -> {
				if (state != State.CHOOSING)
					return;
				dialog = Optional.empty();
				if (choice.getResult() == null || !boundProject.filter(file -> file == project.get()).isPresent())
					disconnect();
				else
					select(choice.getResult(), saved);
			});
			choice.show();
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	private void select(Device device, Optional<Selection> saved) {
		try {
			if (!boundProject.filter(file -> file == project.get()).isPresent()) {
				disconnect();
				return;
			}
			controller = Optional.of(device.controller);
			if (!controller.get().poll()) {
				disconnect();
				message(Alert.AlertType.ERROR, "error");
				return;
			}
			Map<String, Float> baseline = new HashMap<>();
			for (Component component : controller.get().getComponents()) {
				float neutral = component.isAnalog() ? component.getPollData() : 0;
				decode(component.getName(), neutral, baseline::put);
			}
			Event startup = new Event();
			while (controller.get().getEventQueue().getNextEvent(startup)) {
				// Initial values are baselines, not intentional mapping gestures.
			}
			baseline.forEach(router::seedBaseline);
			if (!configure && saved.isPresent() && device.matches(saved.get()) && saved.get().getMapping().keySet()
					.containsAll(com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap.getDefaultMaps())) {
				router.activate(saved.get().getMapping());
				state = State.CONNECTED;
				widget.setHardwareConnected(true);
			} else {
				state = State.MAPPING;
				wizard = Optional.of(ControllerMappingWizard.show(owner(), device.toString(), mapping -> {
					if (state != State.MAPPING)
						return;
					if (!boundProject.filter(file -> file == project.get()).isPresent()) {
						disconnect();
						return;
					}
					try {
						new ProjectControllerSettings(boundProject.get())
								.save(new Selection(device.controller.getName(), device.index, mapping));
						router.activate(mapping);
						state = State.CONNECTED;
						Optional<ControllerMappingWizard> completed = wizard;
						wizard = Optional.empty();
						completed.ifPresent(ControllerMappingWizard::close);
						widget.setHardwareConnected(true);
					} catch (RuntimeException failure) {
						fail(failure);
					}
				}, () -> {
					if (state == State.MAPPING)
						disconnect();
				}));
				baseline.forEach(wizard.get()::seedBaseline);
			}
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	private void poll() {
		try {
			if (state == State.DISCONNECTED)
				return;
			if (!boundProject.filter(file -> file == project.get()).isPresent()) {
				disconnect();
				return;
			}
			if (widget.getNode().getScene() == null || owner() == null || !owner().isShowing()) {
				disconnect();
				return;
			}
			if (state == State.CHOOSING)
				return;
			if (!controller.get().poll()) {
				disconnect();
				return;
			}
			boolean enabled = state == State.CONNECTED && canSendInput();
			if (inputEnabled && !enabled)
				router.release();
			inputEnabled = enabled;
			EventQueue queue = controller.get().getEventQueue();
			Event event = new Event();
			while (queue.getNextEvent(event) && state != State.DISCONNECTED) {
				decode(event.getComponent().getName(), event.getValue(), (raw, value) -> {
					router.accept(raw, value, inputEnabled);
					if (state == State.MAPPING && wizard.isPresent())
						wizard.get().accept(raw, value);
				});
			}
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	public void disconnect() {
		requireFxThread();
		state = State.DISCONNECTED;
		timeline.stop();
		inputEnabled = false;
		router.clear();
		widget.setHardwareConnected(false);
		Optional<ControllerMappingWizard> previous = wizard;
		wizard = Optional.empty();
		previous.ifPresent(ControllerMappingWizard::close);
		Optional<Dialog<?>> previousDialog = dialog;
		dialog = Optional.empty();
		previousDialog.ifPresent(Dialog::close);
		controller = Optional.empty();
		boundProject = Optional.empty();
	}

	private boolean canSendInput() {
		Node node = widget.getNode();
		for (Node ancestor = node; ancestor != null; ancestor = ancestor.getParent())
			if (!ancestor.isVisible() || ancestor.isDisabled())
				return false;
		Window window = owner();
		return window != null && window.isShowing() && window.isFocused();
	}

	private Window owner() {
		return widget.getNode().getScene() == null ? null : widget.getNode().getScene().getWindow();
	}

	private void init(Dialog<?> target) {
		Window owner = owner();
		if (owner != null)
			target.initOwner(owner);
		target.setTitle(text("title"));
	}

	private void message(Alert.AlertType type, String key) {
		Alert alert = new Alert(type);
		init(alert);
		alert.setHeaderText(text(key));
		dialog = Optional.of(alert);
		alert.show();
	}

	private void fail(Throwable failure) {
		failure.printStackTrace();
		disconnect();
		message(Alert.AlertType.ERROR, "error");
	}

	private static String text(String key) {
		return RobotText.bundle().getString("robot.controller.hardware." + key);
	}

	private static void requireFxThread() {
		if (!Platform.isFxApplicationThread())
			throw new IllegalStateException("Hardware controller lifecycle requires the JavaFX application thread");
	}

	static List<Device> devices(Controller[] controllers) {
		List<Device> result = new ArrayList<>();
		for (int index = 0; index < controllers.length; index++) {
			Controller controller = controllers[index];
			if (controller.getType() == Controller.Type.GAMEPAD || controller.getType() == Controller.Type.STICK)
				result.add(new Device(controller, index));
		}
		return result;
	}

	static final class Device {
		final Controller controller;
		final int index;

		Device(Controller controller, int index) {
			this.controller = controller;
			this.index = index;
		}

		boolean matches(Selection selection) {
			return index == selection.getDeviceIndex() && controller.getName().equals(selection.getDeviceName());
		}

		@Override
		public String toString() {
			return controller.getName() + " [" + index + "]";
		}
	}

	static void decode(String raw, float value, BiConsumer<String, Float> output) {
		if (!Float.isFinite(value) || value < -1 || value > 1)
			return;
		if ("pov".equals(raw)) {
			double angle = Math.PI * 2 * value;
			output.accept("pov-up-down", clean(value > 0 ? (float) Math.sin(angle) : 0));
			output.accept("pov-left-right", clean(value > 0 ? (float) Math.cos(angle) : 0));
		} else {
			output.accept(raw, clean(value));
		}
	}

	private static float clean(float value) {
		return Math.abs(value) < 0.0001f ? 0 : value;
	}

	/** Keeps training and unfocused input out of the motion stream; held inputs must return to neutral. */
	static final class InputRouter {
		private final BiConsumer<String, Float> output;
		private final Map<String, Float> latest = new HashMap<>();
		private final Map<String, Float> baseline = new HashMap<>();
		private final Map<String, Float> sent = new HashMap<>();
		private final Set<String> blocked = new HashSet<>();
		private Map<String, String> mapping = Collections.emptyMap();

		InputRouter(BiConsumer<String, Float> output) {
			this.output = output;
		}

		void seedBaseline(String raw, float value) {
			baseline.put(raw, value);
		}

		private boolean neutral(String raw, float value) {
			return Math.abs(value - baseline.getOrDefault(raw, 0f)) < 0.1f;
		}

		void activate(Map<String, String> mapping) {
			release();
			this.mapping = new HashMap<>(mapping);
		}

		void accept(String raw, float value, boolean enabled) {
			latest.put(raw, value);
			if (!enabled && !neutral(raw, value))
				blocked.add(raw);
			if (neutral(raw, value))
				blocked.remove(raw);
			if (!enabled || blocked.contains(raw))
				return;
			float center = baseline.getOrDefault(raw, 0f);
			float normalized = neutral(raw, value) ? 0 : (value - center) / (value > center ? 1 - center : 1 + center);
			for (Map.Entry<String, String> entry : mapping.entrySet()) {
				if (entry.getValue().equals(raw)) {
					Float previous = sent.put(entry.getKey(), normalized);
					if (previous == null ? normalized != 0 : previous.floatValue() != normalized)
						output.accept(entry.getKey(), normalized);
				}
			}
		}

		void release() {
			for (Map.Entry<String, Float> entry : new HashMap<>(sent).entrySet())
				if (entry.getValue() != 0)
					output.accept(entry.getKey(), 0f);
			sent.clear();
			for (Map.Entry<String, Float> entry : latest.entrySet())
				if (!neutral(entry.getKey(), entry.getValue()))
					blocked.add(entry.getKey());
		}

		void clear() {
			release();
			latest.clear();
			baseline.clear();
			blocked.clear();
			mapping = Collections.emptyMap();
		}
	}
}
