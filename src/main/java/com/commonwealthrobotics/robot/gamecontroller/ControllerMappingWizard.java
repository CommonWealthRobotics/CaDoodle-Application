package com.commonwealthrobotics.robot.gamecontroller;

import com.commonwealthrobotics.robot.RobotText;
import com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Consumer;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

/** Mapping-only preview; creation runs on JavaFX, raw input and close may arrive on any thread. */
public final class ControllerMappingWizard {
	@FXML
	private Pane previewHost;
	@FXML
	private Label deviceLabel;
	@FXML
	private Label instructions;
	@FXML
	private Button save;
	private final Stage stage = new Stage();
	private final ResourceBundle resources = RobotText.bundle();
	private final ControllerMappingCapture capture = new ControllerMappingCapture(
			PersistantControllerMap.getDefaultMaps());
	private final FxmlJogWidget preview = new FxmlJogWidget((axis, value) -> {
	});
	private final Map<String, TextField> fields = new LinkedHashMap<>();
	private final Consumer<Map<String, String>> onSaved;
	private final Runnable onCancelled;
	private final Timeline animation = new Timeline();
	private Optional<String> animatedControl = Optional.empty();
	private Optional<Node> flashingButton = Optional.empty();
	private boolean closed;

	private ControllerMappingWizard(Window owner, String deviceName, Consumer<Map<String, String>> onSaved,
			Runnable onCancelled) {
		this.onSaved = Objects.requireNonNull(onSaved, "onSaved");
		this.onCancelled = Objects.requireNonNull(onCancelled, "onCancelled");
		Objects.requireNonNull(deviceName, "deviceName");
		FXMLLoader loader = new FXMLLoader(getClass().getResource("ControllerMappingWizard.fxml"), resources);
		loader.setController(this);
		Parent root;
		try {
			root = loader.load();
		} catch (IOException e) {
			throw new UncheckedIOException("Unable to load controller mapping wizard", e);
		}
		preview.setMappingPreview(true);
		Region view = (Region) preview.getNode();
		view.setStyle("-fx-background-color: transparent;");
		view.setManaged(false);
		view.resizeRelocate(0, 0, 648, 456);
		previewHost.getChildren().add(view);
		bindFields(loader);
		deviceLabel.setText(deviceName);
		stage.setTitle(resources.getString("robot.controller.hardware.title"));
		if (owner != null) {
			stage.initOwner(owner);
			stage.initModality(Modality.WINDOW_MODAL);
		}
		Scene scene = new Scene(root, 1020, 760);
		scene.getStylesheets().add(getClass().getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
		if (owner != null && owner.getScene() != null) {
			scene.getStylesheets().addAll(owner.getScene().getStylesheets());
			scene.getStylesheets().addAll(owner.getScene().getRoot().getStylesheets());
		}
		stage.setScene(scene);
		stage.setOnHidden(event -> finish(false));
		stage.show();
		root.requestFocus();
		root.applyCss();
		root.layout();
		refresh();
	}

	public static ControllerMappingWizard show(Window owner, String deviceName, Consumer<Map<String, String>> onSaved,
			Runnable onCancelled) {
		if (!Platform.isFxApplicationThread())
			throw new IllegalStateException("Create the mapping wizard on the JavaFX application thread");
		return new ControllerMappingWizard(owner, deviceName, onSaved, onCancelled);
	}

	public void seedBaseline(String raw, float value) {
		runOnFx(() -> {
			if (!closed)
				capture.seedBaseline(raw, value);
		});
	}

	public void accept(String raw, float value) {
		runOnFx(() -> {
			if (!closed && capture.accept(raw, value))
				refresh();
		});
	}

	public void close() {
		runOnFx(() -> finish(false));
	}

	private static void runOnFx(Runnable action) {
		if (Platform.isFxApplicationThread())
			action.run();
		else
			Platform.runLater(action);
	}

	@FXML
	private void save() {
		if (closed || !capture.isComplete())
			return;
		Map<String, String> result = capture.mappings();
		finish(true);
		onSaved.accept(result);
	}

	@FXML
	private void reset() {
		if (closed)
			return;
		stopAnimation();
		capture.reset();
		refresh();
	}

	@FXML
	private void cancel() {
		close();
	}

	private void finish(boolean saved) {
		if (closed)
			return;
		closed = true;
		stopAnimation();
		stage.close();
		if (!saved)
			onCancelled.run();
	}

	private void refresh() {
		Map<String, String> mappings = capture.mappings();
		for (Map.Entry<String, TextField> entry : fields.entrySet()) {
			entry.getValue().setText(mappings.getOrDefault(entry.getKey(), ""));
			entry.getValue()
					.setStyle(capture.currentControl().filter(entry.getKey()::equals).isPresent()
							? "-fx-border-color: -fx-focus-color; -fx-border-width: 2;"
							: "");
		}
		save.setDisable(!capture.isComplete());
		instructions.setText(resources.getString(capture.isComplete()
				? "robot.controller.hardware.complete"
				: "robot.controller.hardware.instructions"));
		if (!animatedControl.equals(capture.currentControl())) {
			stopAnimation();
			capture.currentControl().ifPresent(this::animate);
		}
	}

	private void animate(String canonical) {
		animatedControl = Optional.of(canonical);
		String buttonId = buttonId(canonical);
		if (!buttonId.isEmpty()) {
			Node button = preview.getControllerBody().lookup("#" + buttonId);
			if (button == null)
				throw new IllegalStateException("Missing preview button: " + buttonId);
			flashingButton = Optional.of(button);
			animation.getKeyFrames().setAll(new KeyFrame(Duration.ZERO, new KeyValue(button.opacityProperty(), 1)),
					new KeyFrame(Duration.millis(450), new KeyValue(button.opacityProperty(), 0.25)),
					new KeyFrame(Duration.millis(900), new KeyValue(button.opacityProperty(), 1)));
		} else {
			DoubleProperty value = new SimpleDoubleProperty();
			value.addListener((observable, oldValue, newValue) -> preview.visualize(canonical, newValue.floatValue()));
			animation.getKeyFrames().setAll(new KeyFrame(Duration.ZERO, new KeyValue(value, -1)),
					new KeyFrame(Duration.millis(850), new KeyValue(value, 1)),
					new KeyFrame(Duration.millis(1700), new KeyValue(value, -1)));
		}
		animation.setCycleCount(Animation.INDEFINITE);
		animation.playFromStart();
	}

	private void stopAnimation() {
		animation.stop();
		animation.getKeyFrames().clear();
		flashingButton.ifPresent(button -> button.setOpacity(1));
		flashingButton = Optional.empty();
		animatedControl.ifPresent(control -> preview.visualize(control, 0));
		animatedControl = Optional.empty();
	}

	private static String buttonId(String canonical) {
		switch (canonical) {
			case "a-mode" :
				return "a";
			case "b-mode" :
				return "b";
			case "x-mode" :
				return "x";
			case "y-mode" :
				return "y";
			case "l-trig-button" :
				return "lb";
			case "r-trig-button" :
				return "rb";
			case "analog-trig" :
				return "rt";
			case "start" :
				return "start";
			case "select" :
				return "select";
			default :
				return "";
		}
	}

	private void bindFields(FXMLLoader loader) {
		fields.put("l-trig-button", (TextField) loader.getNamespace().get("leftBumper"));
		fields.put("analog-trig", (TextField) loader.getNamespace().get("triggers"));
		fields.put("r-trig-button", (TextField) loader.getNamespace().get("rightBumper"));
		fields.put("l-joy-up-down", (TextField) loader.getNamespace().get("leftVertical"));
		fields.put("l-joy-left-right", (TextField) loader.getNamespace().get("leftHorizontal"));
		fields.put("y-mode", (TextField) loader.getNamespace().get("yButton"));
		fields.put("x-mode", (TextField) loader.getNamespace().get("xButton"));
		fields.put("b-mode", (TextField) loader.getNamespace().get("bButton"));
		fields.put("a-mode", (TextField) loader.getNamespace().get("aButton"));
		fields.put("select", (TextField) loader.getNamespace().get("selectButton"));
		fields.put("start", (TextField) loader.getNamespace().get("startButton"));
		fields.put("arrow-up-down", (TextField) loader.getNamespace().get("directionVertical"));
		fields.put("arrow-left-right", (TextField) loader.getNamespace().get("directionHorizontal"));
		fields.put("r-joy-up-down", (TextField) loader.getNamespace().get("rightVertical"));
		fields.put("r-joy-left-right", (TextField) loader.getNamespace().get("rightHorizontal"));
	}
}
