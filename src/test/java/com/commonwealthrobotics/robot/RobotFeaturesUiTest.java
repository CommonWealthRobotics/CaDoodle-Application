package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.Gson;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

class RobotFeaturesUiTest {
	private static final List<String> FEATURES = List.of("servoChannels", "vexV5Motors", "hiwonderBus",
			"dynamixelBus", "steppers", "motorChannels", "analogSensorChannels", "cameras",
			"digitalSensorChannels", "inertialSensors", "distanceSensors", "pointCloudSensors",
			"voltages", "batteryPeakWatt", "batteryWattHour");
	private static final String CROSS = "robot-feature-unavailable-mark";

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {});
		Platform.setImplicitExit(false);
	}

	@Test
	void controllerSummaryChecksVoltageAlternativesForEachConsumer() throws Exception {
		onFx(() -> {
			VBox provided = new VBox();
			VBox consumed = new VBox();
			ControllerFeatures supply = features("{voltages:[5]}");
			RobotFeaturesView.renderSummary(supply,
					List.of(features("{voltages:[5]}"), features("{voltages:[12]}")), provided, consumed);
			assertEquals(1, nodes(consumed, CROSS).size());
			RobotFeaturesView.renderSummary(supply,
					List.of(features("{voltages:[5]}"), features("{voltages:[12,5]}")), provided, consumed);
			assertEquals(0, nodes(consumed, CROSS).size());
		});
	}

	@Test
	void builtInStylesheetLoadsEveryFeatureAndUnavailableImage() throws Exception {
		onFx(() -> {
			ControllerFeatures all = allFeatures();
			Fixture f = new Fixture(all, all, () -> features("{}"));
			f.scene.getStylesheets().add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			enter(f.tile);
			f.grid.applyCss();
			for (String feature : FEATURES) {
				Region icon = (Region) only(f.consumed, "feature-" + feature);
				assertNotNull(icon.getBackground(), feature);
				assertEquals(1, icon.getBackground().getImages().size(), feature);
				assertFalse(icon.getBackground().getImages().get(0).getImage().isError(), feature);
			}
			for (Node node : nodes(f.consumed, CROSS)) {
				Region cross = (Region) node;
				assertEquals(1, cross.getBackground().getImages().size());
				assertFalse(cross.getBackground().getImages().get(0).getImage().isError());
			}
		});
	}

	@Test
	void allFifteenFeaturesAppearInControllerRowsBadgesAndHoverPreview() throws Exception {
		onFx(() -> {
			ControllerFeatures all = allFeatures();
			VBox provided = new VBox();
			VBox consumed = new VBox();
			RobotFeaturesView.render(all, all, all, provided, consumed);
			assertEquals(15, provided.getChildren().size());
			assertEquals(15, consumed.getChildren().size());
			Fixture f = new Fixture(all, all, () -> all);
			enter(f.tile);
			for (String feature : FEATURES) {
				for (Node root : List.of(provided, consumed, f.provided, f.consumed, f.tile)) {
					Node icon = only(root, "feature-" + feature);
					assertTrue(icon.getStyleClass().contains("robot-feature-icon"));
					assertNotNull(icon.getAccessibleText());
					assertFalse(icon.getAccessibleText().isBlank());
				}
			}
			assertEquals(0, nodes(f.grid, CROSS).size());
			for (Node row : consumed.getChildren()) {
				assertTrue(row.getStyleClass().contains("robot-feature-row"));
				assertNotNull(row.getAccessibleText());
			}
		});
	}

	@ParameterizedTest
	@ValueSource(strings = { "servoChannels", "vexV5Motors", "hiwonderBus", "dynamixelBus", "steppers",
			"motorChannels", "analogSensorChannels", "cameras", "digitalSensorChannels", "inertialSensors",
			"distanceSensors", "pointCloudSensors" })
	void eachHardwareCountMustMeetConsumption(String feature) throws Exception {
		onFx(() -> {
			ControllerFeatures needs = features("{\"" + feature + "\":2}");
			AtomicReference<ControllerFeatures> available = new AtomicReference<>(features("{\"" + feature + "\":1}"));
			Fixture f = new Fixture(needs, needs, available::get);
			enter(f.tile);
			assertEquals(1, nodes(f.consumed, CROSS).size());
			assertEquals(0, nodes(f.provided, CROSS).size(), "Provided features are not unavailable consumption");
			assertEquals(1, nodes(f.tile, CROSS).size());
			assertFalse(f.button.isDisabled());
			f.button.fire();
			assertEquals(0, f.activations.get());
			available.set(needs);
			f.button.fire();
			assertEquals(1, f.activations.get());
			assertEquals(0, nodes(f.tile, CROSS).size());
			assertFalse(f.button.getPseudoClassStates().contains(PseudoClass.getPseudoClass("unavailable")));
		});
	}

	@Test
	void voltageAcceptsAnySupportedAlternativeAndRejectsMissingOrDifferentSupply() throws Exception {
		onFx(() -> {
			ControllerFeatures needs = features("{\"voltages\":[5,12]}");
			AtomicReference<ControllerFeatures> available = new AtomicReference<>(features("{}"));
			Fixture f = new Fixture(features("{}"), needs, available::get);
			for (String json : List.of("{}", "{\"voltages\":[24]}")) {
				available.set(features(json));
				f.button.fire();
				assertEquals(0, f.activations.get());
				assertEquals(1, nodes(f.consumed, CROSS).size());
			}
			for (int voltage : List.of(5, 12)) {
				available.set(features("{\"voltages\":[" + voltage + "]}"));
				enter(f.tile);
				assertEquals(0, nodes(f.consumed, CROSS).size());
				assertEquals(0, nodes(f.tile, CROSS).size());
				f.button.fire();
			}
			assertEquals(2, f.activations.get());
		});
	}

	@ParameterizedTest
	@ValueSource(strings = { "batteryPeakWatt", "batteryWattHour" })
	void powerShortfallsAreAdvisoryAndDoNotBlockPlacement(String feature) throws Exception {
		onFx(() -> {
			ControllerFeatures needs = features("{\"" + feature + "\":10}");
			AtomicReference<ControllerFeatures> available = new AtomicReference<>(features("{}"));
			Fixture f = new Fixture(features("{}"), needs, available::get);
			enter(f.tile);
			assertEquals(0, nodes(f.grid, CROSS).size());
			assertEquals(1, nodes(f.consumed, "robot-feature-warning").size());
			assertEquals(1, nodes(f.tile, "robot-feature-warning").size());
			Label warning = (Label) only(previewImage(f).getParent(), "robot-feature-warning");
			List<Node> footerChildren = previewImage(f).getParent().getChildrenUnmodifiable();
			assertSame(warning, footerChildren.get(footerChildren.size() - 1));
			assertTrue(footerChildren.indexOf(previewImage(f)) < footerChildren.indexOf(warning));
			assertTrue(warning.isVisible());
			assertTrue(warning.isManaged());
			assertFalse(f.button.isDisabled());
			f.button.fire();
			assertEquals(1, f.activations.get());
			available.set(needs);
			f.preview.refresh();
			assertEquals(0, nodes(f.consumed, "robot-feature-warning").size());
			assertEquals(0, nodes(f.tile, "robot-feature-warning").size());
			warning = (Label) only(previewImage(f).getParent(), "robot-feature-warning");
			assertFalse(warning.isVisible());
			assertFalse(warning.isManaged());
		});
	}

	@Test
	void everyActivationRechecksSupplyAndUpdatesCachedBadgesInBothDirections() throws Exception {
		onFx(() -> {
			ControllerFeatures needs = features("{\"servoChannels\":2}");
			AtomicReference<ControllerFeatures> available = new AtomicReference<>(needs);
			AtomicInteger reads = new AtomicInteger();
			Fixture f = new Fixture(features("{}"), needs, () -> {
				reads.incrementAndGet();
				return available.get();
			});
			for (boolean supported : List.of(false, true, false, true)) {
				available.set(supported ? needs : features("{}"));
				int before = reads.get();
				f.button.fire();
				assertTrue(reads.get() > before);
				assertEquals(supported ? 0 : 1, nodes(f.tile, CROSS).size());
				assertFalse(f.button.isDisabled());
			}
			assertEquals(2, f.activations.get());
		});
	}

	@Test
	void controllerMayIncludeItsOwnProvidedHardwareThroughAvailabilitySupplier() throws Exception {
		onFx(() -> {
			ControllerFeatures available = features("{}");
			ControllerFeatures supplied = features("{\"servoChannels\":2,\"voltages\":[12]}");
			Fixture f = new Fixture(supplied, supplied, () -> available.copy().add(supplied));
			enter(f.tile);
			assertEquals(0, nodes(f.consumed, CROSS).size());
			f.button.fire();
			assertEquals(1, f.activations.get());
			assertEquals(0, available.getServoChannels(), "Self-supply must not mutate the shared budget");
		});
	}

	@Test
	void hoverUsesSharedBottomImageAndSeparateNameInsteadOfImageTooltip() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(features("{}"), features("{\"cameras\":1}"), () -> features("{}"));
			Label name = (Label) only(f.tile, "robot-option-name");
			assertSame(f.tile, name.getParent());
			assertTrue(f.tile.getChildren().indexOf(name) > f.tile.getChildren().indexOf(f.button));
			assertEquals(f.button.getAccessibleText(), name.getText());
			assertNull(f.button.getTooltip().getGraphic());
			enter(f.tile);
			ImageView image = previewImage(f);
			assertSame(f.image, image.getImage());
			Parent footer = image.getParent();
			assertSame(f.grid, footer.getParent());
			assertTrue(GridPane.getRowIndex(footer) > GridPane.getRowIndex(f.provided));
			assertEquals(2, GridPane.getColumnSpan(footer));
			assertInstanceOf(ImageView.class, f.button.getGraphic());
			ImageView thumbnail = (ImageView) f.button.getGraphic();
			Node badges = only(f.tile, "robot-feature-badges");
			Node badgeSection = badges;
			while (badgeSection.getParent() != f.tile)
				badgeSection = badgeSection.getParent();
			assertTrue(f.tile.getChildren().indexOf(badgeSection) > f.tile.getChildren().indexOf(name));
			assertTrue(image.getFitWidth() > thumbnail.getFitWidth());
			assertTrue(image.getFitHeight() > thumbnail.getFitHeight());
			RobotOptionTile second = new RobotOptionTile("Second option", new WritableImage(3, 3),
					features("{}"), features("{}"), () -> features("{}"), f.preview, () -> {});
			f.grid.add(second, 1, 1);
			enter(second);
			assertSame(image, previewImage(f));
			f.preview.clear(f.tile);
			assertTrue(footer.isVisible(), "Exiting an old tile must not erase the current preview");
			Event.fireEvent(second, mouse(MouseEvent.MOUSE_EXITED));
			assertTrue(footer.isVisible(), "Keep the hovered option visible while scrolling its details");
			f.preview.clear(second);
			assertFalse(footer.isVisible());
			assertFalse(footer.isManaged());
			assertTrue(f.provided.getChildren().isEmpty());
			assertTrue(f.consumed.getChildren().isEmpty());
		});
	}

	@Test
	void unavailableButtonStillSupportsKeyboardFocusPreview() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		AtomicReference<Stage> window = new AtomicReference<>();
		try {
			onFx(() -> {
				Fixture f = new Fixture(features("{}"), features("{\"cameras\":1}"), () -> features("{}"));
				fixture.set(f);
				Stage stage = new Stage();
				window.set(stage);
				stage.setScene(f.scene);
				stage.show();
				stage.requestFocus();
				f.button.requestFocus();
			});
			onFx(() -> {
				Fixture f = fixture.get();
				assertTrue(f.button.isFocused());
				assertFalse(f.button.isDisabled());
				assertTrue(previewImage(f).getParent().isVisible());
				assertEquals(1, nodes(f.consumed, CROSS).size());
				f.button.fire();
				assertEquals(0, f.activations.get());
			});
		} finally {
			onFx(() -> {
				if (window.get() != null)
					window.get().close();
			});
		}
	}

	private static ControllerFeatures features(String json) {
		return new Gson().fromJson(json, ControllerFeatures.class);
	}

	private static ControllerFeatures allFeatures() {
		return features("{" + FEATURES.stream().map(name -> "\"" + name + "\":" + (name.equals("voltages") ? "[12]" : "2"))
				.collect(java.util.stream.Collectors.joining(",")) + "}");
	}

	private static Stream<Node> descendants(Node node) {
		return Stream.concat(Stream.of(node), node instanceof Parent
				? ((Parent) node).getChildrenUnmodifiable().stream().flatMap(RobotFeaturesUiTest::descendants)
				: Stream.empty());
	}

	private static List<Node> nodes(Node root, String cssClass) {
		return descendants(root).filter(node -> node.getStyleClass().contains(cssClass)).toList();
	}

	private static Node only(Node root, String cssClass) {
		List<Node> matches = nodes(root, cssClass);
		assertEquals(1, matches.size(), cssClass);
		return matches.get(0);
	}

	private static ImageView previewImage(Fixture f) {
		return (ImageView) only(f.grid, "robot-feature-preview");
	}

	private static void enter(RobotOptionTile tile) {
		Event.fireEvent(tile, mouse(MouseEvent.MOUSE_ENTERED));
	}

	private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type) {
		return new MouseEvent(type, 0, 0, 0, 0, MouseButton.NONE, 0,
				false, false, false, false, false, false, false, false, false, false, null);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static final class Fixture {
		final GridPane grid = new GridPane();
		final VBox provided = new VBox();
		final VBox consumed = new VBox();
		final RobotOptionPreview preview = new RobotOptionPreview(grid, provided, consumed);
		final WritableImage image = new WritableImage(2, 2);
		final AtomicInteger activations = new AtomicInteger();
		final RobotOptionTile tile;
		final Button button;
		final Scene scene;

		Fixture(ControllerFeatures supplies, ControllerFeatures needs, Supplier<ControllerFeatures> available) {
			grid.add(provided, 0, 0);
			grid.add(consumed, 1, 0);
			tile = new RobotOptionTile("Example option", image, supplies, needs, available, preview,
					activations::incrementAndGet);
			grid.add(tile, 0, 1);
			button = (Button) only(tile, "robot-option-button");
			scene = new Scene(grid);
		}
	}
}
