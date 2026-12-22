package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import com.commonwealthrobotics.robot.RobotText;
import com.commonwealthrobotics.robot.gamecontroller.ControllerMapping.Mode;
import com.commonwealthrobotics.robot.gamecontroller.ControllerMapping.ModeStatus;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Label;
import java.util.UUID;
import java.util.function.DoubleSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.BeforeAll;
import javafx.application.Platform;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.scene.Scene;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.control.Button;
import javafx.scene.shape.Circle;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.PickResult;
import javafx.geometry.Point2D;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.creature.IGameControllerUpdateListener;
import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap;

class FxmlJogWidgetTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
	private String namespace;
	private FxmlJogWidget controller;

	@BeforeEach
	void createController() throws Exception {
		onFx(() -> {
			namespace = "FxmlJogWidgetTest-" + UUID.randomUUID();
			controller = new FxmlJogWidget(namespace, (name, value) -> {
			});
		});
	}

	@AfterEach
	void clearTestMappings() throws Exception {
		onFx(() -> {
			PersistantControllerMap.clearMapping(namespace);
			ConfigurationDatabase.save();
		});
	}

	@Test
	void constructionAndReadsDoNotCreateMappings() throws Exception {
		onFx(() -> {
			assertEquals(namespace, controller.getControllerName());
			assertEquals(namespace, controller.getName());
			for (String axis : PersistantControllerMap.getDefaultMaps()) {
				assertEquals(0.0, controller.getValue(axis));
			}
			assertEquals(0.0, controller.getValue("unknown"));
			assertTrue(PersistantControllerMap.getMappedAxis(namespace).isEmpty());
		});
	}

	@Test
	void canonicalInputUpdatesStateBeforeNotifyingAndOnlyOnChanges() throws Exception {
		onFx(() -> {
			List<Float> events = new ArrayList<>();
			List<Object> updates = new ArrayList<>();
			controller.addListeners((name, value) -> {
				assertEquals("l-joy-up-down", name);
				assertEquals((double) value, controller.getValue(name));
				events.add(value);
			});
			controller.addIGameControllerUpdateListener(source -> {
				assertSame(controller, source);
				updates.add(source);
			});
			controller.setValue("l-joy-up-down", 0.0f);
			controller.setValue("l-joy-up-down", 0.5f);
			controller.setValue("l-joy-up-down", 0.5f);
			controller.setValue("l-joy-up-down", -1.0f);
			controller.setValue("l-joy-up-down", -0.0f);
			controller.setValue("l-joy-up-down", 0.0f);
			assertEquals(Arrays.asList(0.5f, -1.0f, 0.0f), events);
			assertEquals(3, updates.size());
			assertEquals(0.0, controller.getValue("l-joy-up-down"));
		});
	}

	@Test
	void mappingIsPersistentAndEventsUseMappedNames() throws Exception {
		onFx(() -> {
			List<String> names = new ArrayList<>();
			controller.addListeners((name, value) -> names.add(name));
			controller.map("raw-y", "l-joy-up-down");
			assertEquals("l-joy-up-down", PersistantControllerMap.getMappedAxisName(namespace, "raw-y"));
			controller.setValue("raw-y", -0.75f);
			assertEquals(-0.75, controller.getValue("l-joy-up-down"));
			assertEquals(0.0, controller.getValue("raw-y"));
			assertEquals(Arrays.asList("l-joy-up-down"), names);
			FxmlJogWidget second = new FxmlJogWidget(namespace, (name, value) -> {
			});
			second.setValue("raw-y", 0.25f);
			assertEquals(0.25, second.getValue("l-joy-up-down"));
			assertEquals(-0.75, controller.getValue("l-joy-up-down"));
		});
	}

	@Test
	void resetReleasesAllHeldValuesWithoutRemappingOrDuplicateEvents() throws Exception {
		onFx(() -> {
			controller.map("raw-y", "l-joy-up-down");
			controller.setValue("raw-y", -0.5f);
			controller.setValue("l-trig-button", 1.0f);
			ConfigurationDatabase.setObject(namespace, "l-joy-up-down", "r-joy-up-down");
			List<String> released = new ArrayList<>();
			List<Object> updates = new ArrayList<>();
			controller.addListeners((name, value) -> {
				assertEquals(0.0f, value);
				assertEquals(0.0, controller.getValue(name));
				released.add(name);
			});
			controller.addIGameControllerUpdateListener(updates::add);
			controller.reset();
			controller.reset();
			assertEquals(Arrays.asList("l-joy-up-down", "l-trig-button"), released);
			assertEquals(2, updates.size());
			assertEquals(0.0, controller.getControls0Minus());
			assertEquals(0.0, controller.getActionLeft());
			assertEquals(0.0, controller.getValue("r-joy-up-down"));
		});
	}

	@Test
	void eventListenersCanBeRemovedAndClearedDuringNotification() throws Exception {
		onFx(() -> {
			List<Float> events = new ArrayList<>();
			IGameControlEvent clearing = (name, value) -> controller.clearListeners();
			IGameControlEvent recording = (name, value) -> events.add(value);
			controller.addListeners(recording);
			controller.addListeners(recording);
			controller.removeListeners(recording);
			controller.setValue("a-mode", 1.0f);
			assertTrue(events.isEmpty());
			controller.addListeners(clearing);
			controller.addListeners(recording);
			controller.addListeners(recording);
			controller.setValue("a-mode", 0.0f);
			controller.setValue("a-mode", 1.0f);
			assertEquals(Arrays.asList(0.0f), events);
		});
	}

	@Test
	void abstractListenersCanBeRemovedAndClearedDuringNotification() throws Exception {
		onFx(() -> {
			List<Object> updates = new ArrayList<>();
			IGameControllerUpdateListener clearing = source -> controller.clearIGameControllerUpdateListener();
			IGameControllerUpdateListener recording = updates::add;
			controller.addIGameControllerUpdateListener(recording);
			controller.addIGameControllerUpdateListener(recording);
			controller.removeIGameControllerUpdateListener(recording);
			controller.setValue("a-mode", 1.0f);
			assertTrue(updates.isEmpty());
			controller.addIGameControllerUpdateListener(clearing);
			controller.addIGameControllerUpdateListener(recording);
			controller.addIGameControllerUpdateListener(recording);
			controller.setValue("a-mode", 0.0f);
			controller.setValue("a-mode", 1.0f);
			assertEquals(1, updates.size());
			assertSame(controller, updates.get(0));
		});
	}

	@Test
	void signedAxesSplitIntoDirectionalMagnitudes() throws Exception {
		onFx(() -> {
			assertDirections("l-joy-up-down", controller::getControls0Plus, controller::getControls0Minus);
			assertDirections("l-joy-left-right", controller::getControls1Plus, controller::getControls1Minus);
			assertDirections("r-joy-up-down", controller::getControls2Plus, controller::getControls2Minus);
			assertDirections("r-joy-left-right", controller::getControls3Plus, controller::getControls3Minus);
			assertDirections("arrow-up-down", controller::getNavDown, controller::getNavUp);
			assertDirections("arrow-left-right", controller::getNavRight, controller::getNavLeft);
		});
	}

	private void assertDirections(String axis, DoubleSupplier positive, DoubleSupplier negative) {
		assertEquals(0.0, positive.getAsDouble());
		assertEquals(0.0, negative.getAsDouble());
		controller.setValue(axis, 0.75f);
		assertEquals(0.75, positive.getAsDouble());
		assertEquals(0.0, negative.getAsDouble());
		controller.setValue(axis, -0.25f);
		assertEquals(0.0, positive.getAsDouble());
		assertEquals(0.25, negative.getAsDouble());
		controller.setValue(axis, 0.0f);
		assertEquals(0.0, positive.getAsDouble());
		assertEquals(0.0, negative.getAsDouble());
	}

	@Test
	void actionGettersReadTheirOwnTriggerButtons() throws Exception {
		onFx(() -> {
			controller.setValue("l-trig-button", 1.0f);
			controller.setValue("r-trig-button", 0.5f);
			assertEquals(1.0, controller.getActionLeft());
			assertEquals(0.5, controller.getActionRight());
			controller.reset();
			assertEquals(0.0, controller.getActionLeft());
			assertEquals(0.0, controller.getActionRight());
		});
	}

	@Test
	void invalidValuesDoNotMutateStateOrNotify() throws Exception {
		onFx(() -> {
			controller.setValue("l-joy-up-down", 0.5f);
			List<Float> events = new ArrayList<>();
			List<Object> updates = new ArrayList<>();
			controller.addListeners((name, value) -> events.add(value));
			controller.addIGameControllerUpdateListener(updates::add);
			for (float invalid : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
					Math.nextUp(1.0f), Math.nextDown(-1.0f)}) {
				assertThrows(IllegalArgumentException.class, () -> controller.setValue("l-joy-up-down", invalid));
				assertEquals(0.5, controller.getValue("l-joy-up-down"));
			}
			assertTrue(events.isEmpty());
			assertTrue(updates.isEmpty());
		});
	}

	@Test
	void remappingHeldInputReleasesOldOutputBeforeUsingNewMapping() throws Exception {
		onFx(() -> {
			attach(540, 380);
			Button a = button("a");
			a.arm();
			List<String> events = new ArrayList<>();
			controller.addListeners((name, value) -> events.add(name + ":" + value));
			controller.map("a-mode", "b-mode");
			assertTrue(!a.isArmed());
			assertEquals(0.0, controller.getValue("a-mode"));
			assertEquals(0.0, controller.getValue("b-mode"));
			assertEquals(Arrays.asList("a-mode:0.0"), events);
			a.arm();
			assertEquals(1.0, controller.getValue("b-mode"));
			a.disarm();
			assertEquals(0.0, controller.getValue("b-mode"));
			assertEquals(Arrays.asList("a-mode:0.0", "b-mode:1.0", "b-mode:0.0"), events);
		});
	}

	@Test
	void mouseStickTravelIsNormalizedContainedAndSpringsBackOutsideRim() throws Exception {
		onFx(() -> {
			attach(540, 380);
			Pane stick = stick("leftStick");
			mouse(stick, MouseEvent.MOUSE_PRESSED, 0.3, -0.4);
			assertStick("l", stick, 0.3, -0.4);
			mouse(stick, MouseEvent.MOUSE_DRAGGED, 3, 4);
			assertStick("l", stick, 0.6, 0.8);
			mouse(stick, MouseEvent.MOUSE_DRAGGED, -4, -3);
			assertStick("l", stick, -0.8, -0.6);
			mouse(stick, MouseEvent.MOUSE_RELEASED, -4, -3);
			assertStick("l", stick, 0, 0);
			mouse(stick, MouseEvent.MOUSE_DRAGGED, 1, 1);
			assertStick("l", stick, 0, 0);
		});
	}

	@Test
	void sticksAreIndependentAndResetNeutralizesBothAxesAndCapture() throws Exception {
		onFx(() -> {
			attach(540, 380);
			Pane left = stick("leftStick");
			Pane right = stick("rightStick");
			mouse(left, MouseEvent.MOUSE_PRESSED, 0.3, -0.4);
			mouse(right, MouseEvent.MOUSE_PRESSED, -0.6, 0.8);
			assertStick("l", left, 0.3, -0.4);
			assertStick("r", right, -0.6, 0.8);
			mouse(left, MouseEvent.MOUSE_RELEASED, 4, 4);
			assertStick("l", left, 0, 0);
			assertStick("r", right, -0.6, 0.8);
			mouse(left, MouseEvent.MOUSE_PRESSED, 0.5, 0.5);
			controller.reset();
			assertStick("l", left, 0, 0);
			assertStick("r", right, 0, 0);
			mouse(left, MouseEvent.MOUSE_DRAGGED, 1, 0);
			mouse(right, MouseEvent.MOUSE_DRAGGED, 0, 1);
			assertStick("l", left, 0, 0);
			assertStick("r", right, 0, 0);
		});
	}

	@Test
	void armingAndDisarmingButtonsEmitsTheirOwnOutputs() throws Exception {
		onFx(() -> {
			attach(540, 380);
			String[][] bindings = {{"a", "a-mode"}, {"b", "b-mode"}, {"x", "x-mode"}, {"y", "y-mode"},
					{"lb", "l-trig-button"}, {"rb", "r-trig-button"}, {"start", "start"}, {"select", "select"}};
			List<String> events = new ArrayList<>();
			controller.addListeners((name, value) -> events.add(name + ":" + value));
			for (String[] binding : bindings) {
				events.clear();
				Button button = button(binding[0]);
				button.arm();
				assertEquals(1.0, controller.getValue(binding[1]));
				button.disarm();
				assertEquals(0.0, controller.getValue(binding[1]));
				assertEquals(Arrays.asList(binding[1] + ":1.0", binding[1] + ":0.0"), events);
			}
		});
	}

	@Test
	void oppositeDirectionsAndTriggersCancelUntilOneIsReleased() throws Exception {
		onFx(() -> {
			attach(540, 380);
			String[][] pairs = {{"up", "down", "arrow-up-down"}, {"left", "right", "arrow-left-right"},
					{"lt", "rt", "analog-trig"}};
			for (String[] pair : pairs) {
				Button negative = button(pair[0]);
				Button positive = button(pair[1]);
				negative.arm();
				assertEquals(-1.0, controller.getValue(pair[2]));
				positive.arm();
				assertEquals(0.0, controller.getValue(pair[2]));
				negative.disarm();
				assertEquals(1.0, controller.getValue(pair[2]));
				positive.disarm();
				assertEquals(0.0, controller.getValue(pair[2]));
				positive.arm();
				negative.arm();
				assertEquals(0.0, controller.getValue(pair[2]));
				positive.disarm();
				assertEquals(-1.0, controller.getValue(pair[2]));
				negative.disarm();
				assertEquals(0.0, controller.getValue(pair[2]));
			}
		});
	}

	@Test
	void disablingAndDetachingRootReleasesHeldControls() throws Exception {
		onFx(() -> {
			StackPane host = attach(540, 380);
			for (boolean detach : new boolean[]{false, true}) {
				mouse(stick("leftStick"), MouseEvent.MOUSE_PRESSED, 0.5, -0.5);
				mouse(stick("rightStick"), MouseEvent.MOUSE_PRESSED, -0.5, 0.5);
				button("a").arm();
				button("up").arm();
				if (detach)
					host.getChildren().clear();
				else
					controller.getNode().setDisable(true);
				assertStick("l", stick("leftStick"), 0, 0);
				assertStick("r", stick("rightStick"), 0, 0);
				assertEquals(0.0, controller.getValue("a-mode"));
				assertEquals(0.0, controller.getValue("arrow-up-down"));
				assertTrue(!button("a").isArmed());
				assertTrue(!button("up").isArmed());
				controller.getNode().setDisable(false);
			}
		});
	}

	@Test
	void packagedViewScalesInputAtSmallerViewportAndCanBeSnapshotted() throws Exception {
		onFx(() -> {
			assertTrue(FxmlJogWidget.class.getResource("FxmlJogWidget.fxml") != null);
			java.net.URL css = FxmlJogWidget.class.getResource("/com/commonwealthrobotics/stylesheet.css");
			assertTrue(css != null);
			StackPane host = attach(324, 340);
			Pane root = (Pane) controller.getNode();
			assertTrue(root.getStylesheets().isEmpty());
			assertTrue(host.getStylesheets().contains(css.toExternalForm()));
			Pane body = (Pane) root.lookup("#controllerBody");
			Pane viewport = (Pane) root.lookup("#controllerSurface");
			assertEquals(Math.min(viewport.getWidth() / 540, viewport.getHeight() / 380), body.getScaleX(), 0.00001);
			assertEquals(body.getScaleX(), body.getScaleY(), 0.00001);
			for (String id : Arrays.asList("leftStick", "rightStick")) {
				Pane surface = stick(id);
				String prefix = id.equals("leftStick") ? "l" : "r";
				mouse(surface, MouseEvent.MOUSE_PRESSED, 0.25, -0.5);
				assertStick(prefix, surface, 0.25, -0.5);
				mouse(surface, MouseEvent.MOUSE_DRAGGED, 3, 4);
				assertStick(prefix, surface, 0.6, 0.8);
				mouse(surface, MouseEvent.MOUSE_RELEASED, 3, 4);
				assertStick(prefix, surface, 0, 0);
			}
			controller.setModeStatus(new ModeStatus(Mode.DRIVE, Optional.of("X"), Optional.of("Y")));
			host.resize(540, 380);
			host.layout();
			javafx.scene.image.WritableImage image = host.snapshot(null, null);
			java.awt.image.BufferedImage png = new java.awt.image.BufferedImage((int) image.getWidth(),
					(int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < png.getHeight(); y++) {
				for (int x = 0; x < png.getWidth(); x++) {
					png.setRGB(x, y, image.getPixelReader().getArgb(x, y));
				}
			}
			try {
				java.nio.file.Path output = java.nio.file.Paths.get("build", "virtual-controller.png");
				java.nio.file.Files.createDirectories(output.getParent());
				assertTrue(javax.imageio.ImageIO.write(png, "png", output.toFile()));
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
	}

	@Test
	void touchSticksCaptureIndependentFingersAndReleaseSeparately() throws Exception {
		onFx(() -> {
			attach(540, 380);
			Pane left = stick("leftStick");
			Pane right = stick("rightStick");
			touch(left, 1, javafx.scene.input.TouchPoint.State.PRESSED, 0.5, 0);
			touch(right, 2, javafx.scene.input.TouchPoint.State.PRESSED, 0, -0.5);
			touch(left, 3, javafx.scene.input.TouchPoint.State.PRESSED, -1, 0);
			assertStick("l", left, 0.5, 0);
			assertStick("r", right, 0, -0.5);
			touch(left, 1, javafx.scene.input.TouchPoint.State.MOVED, 3, 4);
			assertStick("l", left, 0.6, 0.8);
			touch(right, 2, javafx.scene.input.TouchPoint.State.RELEASED, 0, -0.5);
			assertStick("r", right, 0, 0);
			assertStick("l", left, 0.6, 0.8);
			touch(left, 1, javafx.scene.input.TouchPoint.State.RELEASED, 3, 4);
			assertStick("l", left, 0, 0);
		});
	}

	private void touch(Pane surface, int id, javafx.scene.input.TouchPoint.State state, double x, double y) {
		Circle rim = (Circle) surface.getChildren().get(0);
		Circle knob = (Circle) surface.getChildren().get(1);
		double travel = rim.getRadius() - knob.getRadius();
		Point2D scene = surface.localToScene(rim.getCenterX() + x * travel, rim.getCenterY() + y * travel);
		javafx.scene.input.TouchPoint point = new javafx.scene.input.TouchPoint(id, state, scene.getX(), scene.getY(),
				scene.getX(), scene.getY(), surface, new PickResult(surface, scene.getX(), scene.getY()));
		javafx.event.EventType<javafx.scene.input.TouchEvent> type = state == javafx.scene.input.TouchPoint.State.PRESSED
				? javafx.scene.input.TouchEvent.TOUCH_PRESSED
				: state == javafx.scene.input.TouchPoint.State.MOVED
						? javafx.scene.input.TouchEvent.TOUCH_MOVED
						: javafx.scene.input.TouchEvent.TOUCH_RELEASED;
		surface.fireEvent(new javafx.scene.input.TouchEvent(type, point, java.util.Collections.singletonList(point), 1,
				false, false, false, false));
	}

	@Test
	void resetOfOpposingButtonsDoesNotEmitAnUnrequestedDirection() throws Exception {
		onFx(() -> {
			attach(540, 380);
			button("up").arm();
			button("down").arm();
			List<Float> events = new ArrayList<>();
			controller.addListeners((name, value) -> events.add(value));
			controller.reset();
			assertTrue(events.isEmpty());
			assertEquals(0, controller.getNavUp());
			assertEquals(0, controller.getNavDown());
		});
	}

	@Test
	void controllerInheritsLiveThemeChangesFromItsHost() throws Exception {
		java.nio.file.Path theme = java.nio.file.Files.createTempFile(java.nio.file.Paths.get("build"),
				"controller-theme-", ".css");
		java.nio.file.Files.write(theme,
				(".virtual-game-controller .stick-knob { -fx-fill: #ff00ff; }\n"
						+ ".virtual-game-controller .button:armed { -fx-background-color: #ffff00; }\n")
						.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		try {
			onFx(() -> {
				StackPane host = attach(540, 380);
				Circle knob = (Circle) stick("leftStick").getChildren().get(1);
				javafx.scene.paint.Paint original = knob.getFill();
				assertTrue(original instanceof javafx.scene.paint.LinearGradient);
				String originalSheet = host.getStylesheets().get(0);
				host.getStylesheets().setAll(theme.toUri().toString());
				button("a").arm();
				host.applyCss();
				assertEquals(javafx.scene.paint.Color.MAGENTA, knob.getFill());
				assertEquals(javafx.scene.paint.Color.YELLOW, button("a").getBackground().getFills().get(0).getFill());
				host.getStylesheets().setAll(originalSheet);
				button("a").disarm();
				host.applyCss();
				assertEquals(original, knob.getFill());
			});
		} finally {
			java.nio.file.Files.deleteIfExists(theme);
		}
	}

	@Test
	void controllerBackgroundLetsTheTabThemeShowThrough() throws Exception {
		onFx(() -> {
			javafx.scene.control.TabPane tabs = new javafx.scene.control.TabPane(
					new javafx.scene.control.Tab("Controller", controller.getNode()));
			StackPane host = new StackPane(tabs);
			new Scene(host, 600, 500);
			host.getStylesheets()
					.add(FxmlJogWidget.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			host.applyCss();
			host.layout();
			javafx.scene.layout.Region content = (javafx.scene.layout.Region) tabs.lookup(".tab-content-area");
			Pane root = (Pane) controller.getNode();
			for (String color : new String[]{"#f4ede0", "#202735"}) {
				content.setStyle("-fx-background-color: " + color + ";");
				host.applyCss();
				assertEquals(javafx.scene.paint.Color.web(color), content.getBackground().getFills().get(0).getFill());
				assertTrue(root.getBackground().getFills().stream()
						.allMatch(fill -> javafx.scene.paint.Color.TRANSPARENT.equals(fill.getFill())));
			}
		});
	}

	@Test
	void modeIndicatorsAreReadOnlyAndUseReportedModeAndButtons() throws Exception {
		onFx(() -> {
			attach(540, 430);
			RadioButton pose = (RadioButton) controller.getNode().lookup("#poseMode");
			RadioButton drive = (RadioButton) controller.getNode().lookup("#driveMode");
			Label instructions = (Label) controller.getNode().lookup("#modeInstructions");
			ResourceBundle bundle = RobotText.bundle();
			assertTrue(pose.isVisible() && drive.isVisible());
			assertTrue(pose.isDisabled() && drive.isDisabled());
			assertTrue(!pose.isFocusTraversable() && !drive.isFocusTraversable());
			assertTrue(!pose.isSelected() && !drive.isSelected());
			assertEquals(bundle.getString("robot.controller.mode.pose"), pose.getText());
			assertEquals(bundle.getString("robot.controller.mode.drive"), drive.getText());
			assertEquals(bundle.getString("robot.controller.mode.unavailable"), instructions.getText());
			List<String> events = new ArrayList<>();
			controller.addListeners((name, value) -> events.add(name));

			controller.setModeStatus(new ModeStatus(Mode.DRIVE, Optional.of("X"), Optional.of("Y")));
			assertTrue(drive.isSelected() && !pose.isSelected());
			assertTrue(instructions.getText().contains("X") && instructions.getText().contains("Y"));
			pose.fire();
			drive.fire();
			assertTrue(drive.isSelected() && !pose.isSelected());
			assertTrue(events.isEmpty());

			controller.setModeStatus(new ModeStatus(Mode.POSE, Optional.of("LB"), Optional.of("RB")));
			assertTrue(pose.isSelected() && !drive.isSelected());
			assertTrue(instructions.getText().contains("LB") && instructions.getText().contains("RB"));
			controller.reset();
			assertTrue(pose.isSelected(), "Input reset must not infer a profile's mode");
			assertTrue(events.isEmpty());
			controller.setModeStatus(ModeStatus.UNAVAILABLE);
			assertTrue(!pose.isSelected() && !drive.isSelected());
			assertEquals(bundle.getString("robot.controller.mode.unavailable"), instructions.getText());
		});
	}

	@Test
	void knownModeWithoutButtonMetadataUsesLocalizedProfileInstructions() throws Exception {
		onFx(() -> {
			controller.setModeStatus(new ModeStatus(Mode.POSE, Optional.empty(), Optional.empty()));
			Label instructions = (Label) controller.getNode().lookup("#modeInstructions");
			assertEquals(RobotText.bundle().getString("robot.controller.mode.profileHint"), instructions.getText());
			controller.setModeStatus(new ModeStatus(Mode.DRIVE, Optional.of("X"), Optional.empty()));
			assertEquals(RobotText.bundle().getString("robot.controller.mode.profileHint"), instructions.getText());
		});
	}

	private StackPane attach(double width, double height) {
		StackPane host = new StackPane(controller.getNode());
		new Scene(host, width, height);
		host.getStylesheets()
				.add(FxmlJogWidget.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
		host.resize(width, height);
		host.applyCss();
		host.layout();
		return host;
	}

	private Pane stick(String id) {
		return (Pane) controller.getNode().lookup("#" + id);
	}

	private Button button(String id) {
		return (Button) controller.getNode().lookup("#" + id);
	}

	private void mouse(Pane surface, javafx.event.EventType<MouseEvent> type, double x, double y) {
		Circle rim = (Circle) surface.getChildren().get(0);
		Circle knob = (Circle) surface.getChildren().get(1);
		double travel = rim.getRadius() - knob.getRadius();
		Point2D scene = surface.localToScene(rim.getCenterX() + x * travel, rim.getCenterY() + y * travel);
		surface.fireEvent(new MouseEvent(type, scene.getX(), scene.getY(), scene.getX(), scene.getY(),
				MouseButton.PRIMARY, 1, false, false, false, false, type != MouseEvent.MOUSE_RELEASED, false, false,
				false, false, false, new PickResult(surface, scene.getX(), scene.getY())));
	}

	private void assertStick(String prefix, Pane surface, double x, double y) {
		assertEquals(x, controller.getValue(prefix + "-joy-left-right"), 0.00001);
		assertEquals(y, controller.getValue(prefix + "-joy-up-down"), 0.00001);
		Circle rim = (Circle) surface.getChildren().get(0);
		Circle knob = (Circle) surface.getChildren().get(1);
		double travel = rim.getRadius() - knob.getRadius();
		// JavaFX picking quantizes scene coordinates to floats; allow subpixel rounding;
		assertEquals(x * travel, knob.getTranslateX(), 0.001);
		assertEquals(y * travel, knob.getTranslateY(), 0.001);
		assertTrue(
				Math.hypot(knob.getTranslateX(), knob.getTranslateY()) + knob.getRadius() <= rim.getRadius() + 0.00001);
	}

}
