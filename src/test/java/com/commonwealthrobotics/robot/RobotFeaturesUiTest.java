package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.Disabled;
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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

class RobotFeaturesUiTest {
	private static final List<String> FEATURES = Arrays.asList("servoChannels", "vexV5Motors", "hiwonderBus",
			"dynamixelBus", "steppers", "motorChannels", "analogSensorChannels", "cameras", "digitalSensorChannels",
			"inertialSensors", "distanceSensors", "pointCloudSensors", "voltages", "batteryPeakWatt",
			"batteryWattHour");
	private static final String CROSS = "robot-feature-unavailable-mark";

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void controllerSummaryChecksVoltageAlternativesForEachConsumer() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			ControllerFeatures supply = features("{voltages:[5]}");
			RobotFeaturesView.renderSummary(supply,
					Arrays.asList(features("{voltages:[5]}"), features("{voltages:[12]}")), comparison);
			assertEquals(1, nodes(comparison, CROSS).size());
			RobotFeaturesView.renderSummary(supply,
					Arrays.asList(features("{voltages:[5]}"), features("{voltages:[12,5]}")), comparison);
			assertEquals(0, nodes(comparison, CROSS).size());
		});
	}

	@Test
	void builtInStylesheetLoadsEveryFeatureAndUnavailableImage() throws Exception {
		onFx(() -> {
			ControllerFeatures all = allFeatures();
			Fixture f = new Fixture(all, all, () -> features("{}"));
			f.scene.getStylesheets()
					.add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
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
				for (Node root : Arrays.asList(provided, consumed, f.provided, f.consumed, f.tile)) {
					Node icon = only(root, "feature-" + feature);
					assertTrue(icon.getStyleClass().contains("robot-feature-icon"));
					assertNotNull(icon.getAccessibleText());
					assertFalse(icon.getAccessibleText().trim().isEmpty());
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
	@ValueSource(strings = {"servoChannels", "vexV5Motors", "hiwonderBus", "dynamixelBus", "steppers", "motorChannels",
			"analogSensorChannels", "cameras", "digitalSensorChannels", "inertialSensors", "distanceSensors",
			"pointCloudSensors"})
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
			for (String json : Arrays.asList("{}", "{\"voltages\":[24]}")) {
				available.set(features(json));
				f.button.fire();
				assertEquals(0, f.activations.get());
				assertEquals(1, nodes(f.consumed, CROSS).size());
			}
			for (int voltage : Arrays.asList(5, 12)) {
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
	@ValueSource(strings = {"batteryPeakWatt", "batteryWattHour"})
	void powerShortfallsAreAdvisoryAndDoNotBlockPlacement(String feature) throws Exception {
		onFx(() -> {
			ControllerFeatures needs = features("{\"" + feature + "\":10}");
			AtomicReference<ControllerFeatures> available = new AtomicReference<>(features("{}"));
			Fixture f = new Fixture(features("{}"), needs, available::get);
			enter(f.tile);
			assertEquals(0, nodes(f.grid, CROSS).size());
			assertEquals(1, nodes(f.consumed, "robot-feature-warning").size());
			assertEquals(1, nodes(f.tile, "robot-feature-warning").size());
			Label warning = (Label) only(f.grid, "robot-placement-status");
			assertTrue(GridPane.getRowIndex(warning.getParent()) > GridPane.getRowIndex(previewImage(f)));
			assertEquals(RobotFeaturesView.PlacementStatus.POWER_WARNING, warning.getUserData());
			assertTrue(warning.isVisible());
			assertTrue(warning.isManaged());
			assertFalse(f.button.isDisabled());
			f.button.fire();
			assertEquals(1, f.activations.get());
			available.set(needs);
			f.preview.refresh();
			assertEquals(0, nodes(f.consumed, "robot-feature-warning").size());
			assertEquals(0, nodes(f.tile, "robot-feature-warning").size());
			warning = (Label) only(f.grid, "robot-placement-status");
			assertFalse(warning.isVisible());
			assertFalse(warning.isManaged());
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"{servoChannels:1}", "{voltages:[12]}"})
	void hardwareShortfallsAlwaysSayPlacementIsBlockedEvenWithInsufficientPower(String requirement) throws Exception {
		onFx(() -> {
			ControllerFeatures needs = features(requirement);
			needs.add(features("{batteryPeakWatt:5}"));
			Fixture f = new Fixture(features("{}"), needs, () -> features("{}"));
			enter(f.tile);
			Label status = (Label) only(f.grid, "robot-placement-status");
			assertEquals(RobotFeaturesView.PlacementStatus.HARDWARE_UNAVAILABLE, status.getUserData());
			assertEquals(RobotText.text("robot.placement.blocked"), status.getText());
			assertTrue(status.isVisible());
			f.button.fire();
			assertEquals(0, f.activations.get());
		});
	}

	@Test
	void absentFeatureColumnsAndTheirHeadingsDoNotOccupyLayoutSpace() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(features("{}"), features("{servoChannels:1}"), () -> features("{servoChannels:8}"));
			enter(f.tile);
			assertFalse(f.provided.isManaged());
			assertFalse(only(f.grid, "robot-provided-heading").isManaged());
			assertTrue(f.consumed.isManaged());
			assertEquals(0, GridPane.getColumnIndex(f.consumed));
			assertEquals(1, GridPane.getColumnIndex(previewImage(f)));
			assertEquals(2, f.grid.getColumnConstraints().size());
			RobotOptionTile supplyOnly = new RobotOptionTile("Supply", f.image, features("{servoChannels:8}"),
					features("{}"), () -> features("{}"), f.preview, () -> {
					});
			enter(supplyOnly);
			assertTrue(f.provided.isManaged());
			assertFalse(f.consumed.isManaged());
			assertFalse(only(f.grid, "robot-consumed-heading").isManaged());
			assertEquals(0, GridPane.getColumnIndex(f.provided));
			assertEquals(1, GridPane.getColumnIndex(previewImage(f)));
			RobotOptionTile neither = new RobotOptionTile("Empty", f.image, features("{}"), features("{}"),
					() -> features("{}"), f.preview, () -> {
					});
			enter(neither);
			assertFalse(f.provided.isManaged());
			assertFalse(f.consumed.isManaged());
			assertEquals(0, GridPane.getColumnIndex(previewImage(f)));
			assertEquals(1, f.grid.getColumnConstraints().size());
		});
	}

	@Test
	void sparePaneHeightDoesNotCreateAGapBeforePlacementWarning() throws Exception {
		onFx(() -> {
			GridPane grid = new GridPane();
			grid.setVgap(6);
			RowConstraints header = new RowConstraints();
			RowConstraints growingFeatures = new RowConstraints();
			growingFeatures.setVgrow(Priority.ALWAYS);
			grid.getRowConstraints().addAll(header, growingFeatures);
			VBox provided = new VBox();
			VBox consumed = new VBox();
			grid.add(provided, 0, 1);
			grid.add(consumed, 1, 1);
			RobotOptionPreview preview = new RobotOptionPreview(grid, provided, consumed);
			RobotOptionTile tile = new RobotOptionTile("Wheel", new WritableImage(100, 100), features("{}"),
					features("{servoChannels:1,batteryPeakWatt:2}"), () -> features("{servoChannels:1}"), preview,
					() -> {
					});
			ScrollPane scroll = new ScrollPane(grid);
			scroll.setFitToWidth(true);
			scroll.setFitToHeight(true);
			Scene scene = new Scene(scroll, 380, 600);
			scene.getStylesheets()
					.add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			tile.showPreview();
			scroll.applyCss();
			scroll.resize(380, 600);
			scroll.layout();
			grid.layout();
			ImageView image = (ImageView) only(grid, "robot-feature-preview");
			Node lastRow = consumed.getChildren().get(consumed.getChildren().size() - 1);
			double contentBottom = Math.max(image.localToScene(image.getLayoutBounds()).getMaxY(),
					lastRow.localToScene(lastRow.getLayoutBounds()).getMaxY());
			Label warning = (Label) only(grid, "robot-placement-status");
			double gap = warning.localToScene(warning.getLayoutBounds()).getMinY() - contentBottom;
			assertTrue(gap >= 0, "The warning must not overlap the feature content or image");
			assertTrue(gap <= grid.getVgap() + consumed.getPadding().getBottom() + 1,
					"Unused height belongs below the warning, not between it and the features: " + gap);
		});
	}

	@Test
	void configuredLimbNameStaysVerbatimWithoutTypeInCaptionOrTooltip() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(features("{}"), features("{}"), () -> features("{}"));
			String name = "My Mg92b Leg";
			String type = RobotText.limbType(com.neuronrobotics.bowlerstudio.creature.LimbType.leg);
			RobotOptionTile tile = new RobotOptionTile(name, type, f.image, features("{}"), features("{}"),
					() -> features("{}"), f.preview, () -> {
					});
			assertEquals(name, ((Label) only(tile, "robot-option-name")).getText());
			assertTrue(nodes(tile, "robot-option-type").isEmpty());
			Button button = (Button) only(tile, "robot-option-button");
			assertEquals(name, button.getTooltip().getText());
			assertTrue(button.getAccessibleHelp().contains(type));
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
			for (boolean supported : Arrays.asList(false, true, false, true)) {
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
	void hoverUsesSharedRightImageAndSeparateNameInsteadOfButtonImageTooltip() throws Exception {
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
			assertSame(f.grid, image.getParent());
			assertTrue(GridPane.getColumnIndex(image) > GridPane.getColumnIndex(f.consumed));
			assertEquals(110, image.getFitWidth());
			assertEquals(90, image.getFitHeight());
			assertInstanceOf(ImageView.class, f.button.getGraphic());
			ImageView thumbnail = (ImageView) f.button.getGraphic();
			Node badges = only(f.tile, "robot-feature-badges");
			Node badgeSection = badges;
			while (badgeSection.getParent() != f.tile)
				badgeSection = badgeSection.getParent();
			assertTrue(f.tile.getChildren().indexOf(badgeSection) > f.tile.getChildren().indexOf(name));
			assertTrue(image.getFitWidth() > thumbnail.getFitWidth());
			assertTrue(image.getFitHeight() > thumbnail.getFitHeight());
			RobotOptionTile second = new RobotOptionTile("Second option", new WritableImage(3, 3), features("{}"),
					features("{}"), () -> features("{}"), f.preview, () -> {
					});
			f.root.getChildren().add(second);
			enter(second);
			assertSame(image, previewImage(f));
			f.preview.clear(f.tile);
			assertTrue(image.isVisible(), "Exiting an old tile must not erase the current preview");
			Event.fireEvent(second, mouse(MouseEvent.MOUSE_EXITED));
			assertTrue(image.isVisible(), "Keep the hovered option visible while scrolling its details");
			f.preview.clear(second);
			assertFalse(image.isVisible());
			assertFalse(image.isManaged());
			assertTrue(f.provided.getChildren().isEmpty());
			assertTrue(f.consumed.getChildren().isEmpty());
		});
	}

	@Test
	void detailsImageOffersAnEnlargedTooltipThatTracksTheHoveredOption() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(features("{}"), features("{servoChannels:1}"), () -> features("{servoChannels:8}"));
			enter(f.tile);
			ImageView image = previewImage(f);
			List<Tooltip> tooltips = image.getProperties().values().stream().filter(Tooltip.class::isInstance)
					.map(Tooltip.class::cast).collect(Collectors.toList());
			assertEquals(1, tooltips.size());
			Tooltip tooltip = tooltips.get(0);
			assertTrue(tooltip.getGraphic() instanceof ImageView);
			ImageView enlarged = (ImageView) tooltip.getGraphic();
			assertNotSame(image, enlarged);
			assertSame(f.image, enlarged.getImage());
			assertEquals(f.tile.getAccessibleText(), tooltip.getText());
			assertTrue(enlarged.isPreserveRatio());
			assertTrue(enlarged.getFitWidth() > image.getFitWidth());
			assertTrue(enlarged.getFitHeight() > image.getFitHeight());
			assertNull(f.button.getTooltip().getGraphic());
			WritableImage otherImage = new WritableImage(8, 4);
			RobotOptionTile other = new RobotOptionTile("Other limb", otherImage, features("{}"), features("{}"),
					() -> features("{}"), f.preview, () -> {
					});
			enter(other);
			assertSame(otherImage, enlarged.getImage());
			assertEquals(other.getAccessibleText(), tooltip.getText());
			f.preview.clear(other);
			assertNull(enlarged.getImage());
			assertFalse(tooltip.isShowing());
		});
	}

	@Disabled("Opens a UI window")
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
				assertTrue(previewImage(f).isVisible());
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
		return features(
				"{" + FEATURES.stream().map(name -> "\"" + name + "\":" + (name.equals("voltages") ? "[12]" : "2"))
						.collect(java.util.stream.Collectors.joining(",")) + "}");
	}

	private static Stream<Node> descendants(Node node) {
		return Stream.concat(Stream.of(node),
				node instanceof Parent
						? ((Parent) node).getChildrenUnmodifiable().stream().flatMap(RobotFeaturesUiTest::descendants)
						: Stream.empty());
	}

	private static List<Node> nodes(Node root, String cssClass) {
		return descendants(root).filter(node -> node.getStyleClass().contains(cssClass)).collect(Collectors.toList());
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
		return new MouseEvent(type, 0, 0, 0, 0, MouseButton.NONE, 0, false, false, false, false, false, false, false,
				false, false, false, null);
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
		final VBox root = new VBox();

		Fixture(ControllerFeatures supplies, ControllerFeatures needs, Supplier<ControllerFeatures> available) {
			grid.add(provided, 0, 1);
			grid.add(consumed, 1, 1);
			tile = new RobotOptionTile("Example option", image, supplies, needs, available, preview,
					activations::incrementAndGet);
			root.getChildren().addAll(tile, grid);
			button = (Button) only(tile, "robot-option-button");
			scene = new Scene(root);
		}
	}
}
