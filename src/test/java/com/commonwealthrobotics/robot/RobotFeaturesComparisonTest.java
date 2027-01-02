package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.RobotPanelLayout;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.PerspectiveCamera;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.Scene;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

class RobotFeaturesComparisonTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void robotInformationTabUsesOneSharedComparisonGrid() throws Exception {
		NodeList grids = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(RobotLab.class.getResource("/com/commonwealthrobotics/MainWindow.fxml").toExternalForm())
				.getElementsByTagName("GridPane");
		int matches = 0;
		for (int i = 0; i < grids.getLength(); i++) {
			Element grid = (Element) grids.item(i);
			if (!"robotFeaturesComparison".equals(grid.getAttribute("fx:id")))
				continue;
			matches++;
			Element parentGrid = (Element) grid.getParentNode().getParentNode();
			assertEquals("RobotBasePanel", parentGrid.getAttribute("fx:id"));
			assertEquals("5", grid.getAttribute("GridPane.rowIndex"));
		}
		assertEquals(1, matches);
	}

	@Test
	void scriptTabContentsSurviveHidingAndRestoringRobotTabs() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			FXMLLoader loader = loadRobotLabHolder();
			TabPane tabs = (TabPane) loader.getNamespace().get("robotLabTabPane");
			Tab head = (Tab) loader.getNamespace().get("headTab");
			Tab scripts = (Tab) loader.getNamespace().get("robotScriptsTab");
			Tab advanced = (Tab) loader.getNamespace().get("advancedTab");
			VBox content = (VBox) loader.getNamespace().get("robotScriptsContent");
			assertNotNull(scripts);
			assertNotNull(content);
			int headIndex = tabs.getTabs().indexOf(head);
			assertTrue(headIndex >= 0);
			assertSame(scripts, tabs.getTabs().get(headIndex + 1));
			assertSame(advanced, tabs.getTabs().get(headIndex + 2));
			assertTrue(scripts.getContent() instanceof ScrollPane);
			ScrollPane scroll = (ScrollPane) scripts.getContent();
			assertSame(content, scroll.getContent());
			List<Tab> declaredTabs = new ArrayList<>(tabs.getTabs());
			RobotLab lab = createRobotLab(loader);
			List<Tab> withoutRobot = new ArrayList<>(declaredTabs);
			withoutRobot.remove(scripts);
			assertEquals(withoutRobot, tabs.getTabs());
			Method visibility = RobotLab.class.getDeclaredMethod("updateRobotTabs", boolean.class);
			visibility.setAccessible(true);
			visibility.invoke(lab, true);
			assertEquals(declaredTabs.subList(0, declaredTabs.size() - 1),
					tabs.getTabs().subList(0, declaredTabs.size() - 1));
			assertSame(advanced, tabs.getTabs().get(tabs.getTabs().size() - 1));
			assertEquals(declaredTabs.size() + 2, tabs.getTabs().size());
			List<Tab> initializedTabs = new ArrayList<>(tabs.getTabs());
			for (Tab added : initializedTabs.subList(declaredTabs.size() - 1, initializedTabs.size() - 1)) {
				assertFalse(added.isClosable());
				assertTrue(added.getContent() instanceof ScrollPane);
				assertNotNull(added.getGraphic());
			}
			assertSame(scroll, scripts.getContent());
			assertSame(content, scroll.getContent());
			assertFalse(content.getChildren().isEmpty(), "Controller must render into the declared content");
			visibility.invoke(lab, true);
			assertEquals(initializedTabs, tabs.getTabs(), "Showing existing tabs must not duplicate them");
			refreshPanels(lab);
			assertEquals(withoutRobot, tabs.getTabs());
			assertSame(scroll, scripts.getContent());
			assertSame(content, scroll.getContent());
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	@ParameterizedTest
	@ValueSource(ints = {10, 14, 20})
	void matchingFeaturesShareRowsAndBlankCellsFillTheSameHeight(int fontPoints) throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			comparison.setStyle("-fx-font-size: " + fontPoints + "pt;");
			ControllerFeatures supplied = features(
					"{servoChannels:8,motorChannels:2,analogSensorChannels:8,voltages:[5],batteryPeakWatt:4.44,batteryWattHour:1.48}");
			ControllerFeatures consumed = features("{servoChannels:3,cameras:1,voltages:[5],batteryPeakWatt:5.12}");
			RobotFeaturesView.renderSummary(supplied, Arrays.asList(consumed), comparison);
			Scene scene = new Scene(comparison, 620, 900);
			scene.getStylesheets()
					.add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			comparison.applyCss();
			comparison.resize(620, 900);
			comparison.layout();
			int rows = 0;
			for (RobotFeaturesView.Feature feature : RobotFeaturesView.Feature.values()) {
				List<Node> cells = cells(comparison, feature);
				if (!feature.isPresent(supplied) && !feature.isPresent(consumed)) {
					assertTrue(cells.isEmpty());
					continue;
				}
				rows++;
				assertEquals(2, cells.size(), feature.name());
				Node left = cells.get(0);
				Node right = cells.get(1);
				assertEquals(0, GridPane.getColumnIndex(left));
				assertEquals(1, GridPane.getColumnIndex(right));
				assertEquals(GridPane.getRowIndex(left), GridPane.getRowIndex(right));
				assertEquals(left.getBoundsInParent().getMinY(), right.getBoundsInParent().getMinY(), 1e-9,
						feature.name());
				assertEquals(left.getBoundsInParent().getHeight(), right.getBoundsInParent().getHeight(), 1e-9,
						feature.name());
				assertTrue(right.getBoundsInParent().getHeight() > 0);
				assertEquals(!feature.isPresent(supplied), left.getStyleClass().contains("robot-feature-placeholder"));
				boolean runtime = feature == RobotFeaturesView.Feature.CAPACITY && supplied.getBatteryWattHours() > 0;
				assertEquals(!feature.isPresent(consumed) && !runtime,
						right.getStyleClass().contains("robot-feature-placeholder"));
				for (Node cell : cells) {
					if (cell.getStyleClass().contains("robot-feature-placeholder")) {
						assertTrue(((Region) cell).getChildrenUnmodifiable().isEmpty());
						assertNull(((Region) cell).getBackground());
						assertTrue(cell.isManaged());
						assertTrue(cell.isMouseTransparent());
					}
				}
			}
			assertEquals(7, rows);
		});
	}

	@Test
	void noConsumptionKeepsBlankComparisonColumnAndRebuildReplacesOldRows() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			ControllerFeatures supplied = features("{servoChannels:8,motorChannels:2}");
			RobotFeaturesView.renderSummary(supplied, Collections.<ControllerFeatures>emptyList(), comparison);
			assertTrue(comparison.isVisible());
			assertTrue(comparison.isManaged());
			assertEquals(6, comparison.getChildren().size());
			for (RobotFeaturesView.Feature feature : Arrays.asList(RobotFeaturesView.Feature.SERVOS,
					RobotFeaturesView.Feature.MOTORS))
				assertTrue(cells(comparison, feature).get(1).getStyleClass().contains("robot-feature-placeholder"));
			RobotFeaturesView.renderSummary(supplied, Arrays.asList(features("{motorChannels:1}")), comparison);
			assertEquals(6, comparison.getChildren().size());
			assertFalse(cells(comparison, RobotFeaturesView.Feature.MOTORS).get(1).getStyleClass()
					.contains("robot-feature-placeholder"));
			RobotFeaturesView.renderSummary(new ControllerFeatures(), Collections.<ControllerFeatures>emptyList(),
					comparison);
			assertFalse(comparison.isVisible());
			assertFalse(comparison.isManaged());
		});
	}

	@Test
	void hoverFeatureListsStillOmitEmptyRows() throws Exception {
		onFx(() -> {
			VBox provided = new VBox();
			VBox consumed = new VBox();
			ControllerFeatures supplied = features("{servoChannels:8,motorChannels:2}");
			RobotFeaturesView.render(supplied, features("{servoChannels:1}"), supplied, provided, consumed);
			assertEquals(2, provided.getChildren().size());
			assertEquals(1, consumed.getChildren().size());
			assertEquals(RobotFeaturesView.Feature.SERVOS, consumed.getChildren().get(0).getUserData());
		});
	}

	@Test
	void exhaustedProvidedValuesAreMarkedForThemeStylingAndClearWhenCapacityReturns() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			for (RobotFeaturesView.Feature feature : RobotFeaturesView.Feature.values()) {
				if (feature == RobotFeaturesView.Feature.VOLTAGE)
					continue;
				ControllerFeatures supplied = features("{" + feature.cssName + ":2}");
				for (int used : new int[]{1, 2, 3, 1, 0}) {
					RobotFeaturesView.renderSummary(supplied,
							Arrays.asList(features("{" + feature.cssName + ":" + used + "}")), comparison);
					List<Node> pair = cells(comparison, feature);
					assertEquals(used >= 2, pair.get(0).getStyleClass().contains("robot-feature-fully-consumed"),
							feature.name());
					assertFalse(pair.get(1).getStyleClass().contains("robot-feature-fully-consumed"));
					assertTrue(pair.get(0).getStyle().isEmpty(), "The theme supplies the color");
				}
			}
			ControllerFeatures voltage = features("{voltages:[5]}");
			RobotFeaturesView.renderSummary(voltage, Arrays.asList(voltage), comparison);
			assertFalse(cells(comparison, RobotFeaturesView.Feature.VOLTAGE).get(0).getStyleClass()
					.contains("robot-feature-fully-consumed"));
		});
	}

	@Test
	void themeControlsTheExhaustedProvidedTextColor() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			ControllerFeatures supplied = features("{servoChannels:8}");
			RobotFeaturesView.renderSummary(supplied, Arrays.asList(supplied), comparison);
			Scene scene = new Scene(comparison, 500, 200);
			scene.getStylesheets()
					.add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			comparison.applyCss();
			List<Node> pair = cells(comparison, RobotFeaturesView.Feature.SERVOS);
			HBox provided = (HBox) pair.get(0);
			HBox consumed = (HBox) pair.get(1);
			assertNotNull(provided.getBackground());
			Label providedText = (Label) provided.getChildren().get(1);
			Label consumedText = (Label) consumed.getChildren().get(1);
			assertNotEquals(consumedText.getTextFill(), providedText.getTextFill());
			assertTrue(providedText.getStyle().isEmpty());
		});
	}

	@Test
	void mainPanelLabelsFitWhenUserWidensStableDrawer() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			FXMLLoader loader = loadRobotLabHolder();
			AnchorPane holder = loader.getRoot();
			new RobotPanelLayout(holder, (TabPane) loader.getNamespace().get("robotLabTabPane"));
			GridPane comparison = (GridPane) loader.getNamespace().get("robotFeaturesComparison");
			VBox mainPanel = (VBox) loader.getNamespace().get("baseRobotBox");
			mainPanel.getChildren().remove(loader.getNamespace().get("makeRobotButton"));
			StringBuilder json = new StringBuilder("{");
			for (RobotFeaturesView.Feature feature : RobotFeaturesView.Feature.values()) {
				if (json.length() > 1)
					json.append(',');
				json.append(feature.cssName).append(':')
						.append(feature == RobotFeaturesView.Feature.VOLTAGE ? "[5]" : "2");
			}
			ControllerFeatures all = features(json.append('}').toString());
			RobotFeaturesView.renderSummary(all, Arrays.asList(all), comparison);
			HBox window = new HBox(holder, new Region());
			Scene scene = new Scene(window, 1400, 700);
			scene.getStylesheets()
					.add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			double chosenWidth = holder.getPrefWidth();
			for (int fontPoints : new int[]{10, 14, 20}) {
				window.setStyle("-fx-font-size: " + fontPoints + "pt;");
				window.applyCss();
				window.resize(1400, 700);
				window.layout();
				assertEquals(chosenWidth, holder.getWidth(), 0.01);
				chosenWidth = 1200;
				holder.setPrefWidth(chosenWidth);
				window.layout();
				assertEquals(chosenWidth, holder.getWidth(), 0.01);
				assertTrue(comparison.getWidth() >= comparison.prefWidth(-1));
				assertLabelsFit(comparison);
			}
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	@ParameterizedTest
	@Disabled("Opens a UI window")
	@ValueSource(booleans = {false, true})
	void lateControllerInformationPreservesChosenDrawerWidthWithoutSwitchingTabs(boolean initiallyNoRobot)
			throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			FXMLLoader loader = loadRobotLabHolder();
			AnchorPane holder = loader.getRoot();
			GridPane comparison = (GridPane) loader.getNamespace().get("robotFeaturesComparison");
			TabPane tabs = (TabPane) loader.getNamespace().get("robotLabTabPane");
			new RobotPanelLayout(holder, tabs);
			Tab body = (Tab) loader.getNamespace().get("bodyTab");
			RobotLab lab = createRobotLab(loader);
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			AddRobotController controller = new AddRobotController()
					.setController(new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().fromJson(
							"{type:'Micro:BIT ElecFreak',provides:{servoChannels:1}}", ControllerOption.class));
			when(builder.getControllers()).thenReturn(new ArrayList<>(Arrays.asList(controller)));
			when(builder.getLimbs()).thenReturn(new ArrayList<AddRobotLimb>());
			Field builderField = RobotLab.class.getDeclaredField("builder");
			builderField.setAccessible(true);
			if (!initiallyNoRobot)
				builderField.set(lab, builder);
			refreshPanels(lab);
			HBox window = new HBox(holder, new Region());
			window.setStyle("-fx-font-size: 14pt;");
			Scene scene = new Scene(window, 1400, 700);
			scene.getStylesheets()
					.add(RobotLab.class.getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			Stage stage = new Stage();
			try {
				stage.setScene(scene);
				stage.show();
				window.applyCss();
				window.layout();
				double initialPreferredWidth = comparison.prefWidth(-1);
				double chosenWidth = holder.getWidth();
				assertSame(body, tabs.getSelectionModel().getSelectedItem());
				controller.setController(new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().fromJson(
						"{type:'Micro:BIT ElecFreak',provides:{servoChannels:8,analogSensorChannels:8,inertialSensors:1,batteryPeakWatt:4.44,batteryWattHour:1.48,voltages:[3.7,5]}}",
						ControllerOption.class));
				builderField.set(lab, builder);
				refreshPanels(lab);
				window.applyCss();
				window.layout();
				assertTrue(comparison.prefWidth(-1) > initialPreferredWidth,
						"Fixture must require a wider drawer after population");
				assertSame(body, tabs.getSelectionModel().getSelectedItem());
				assertEquals(chosenWidth, holder.getWidth(), 0.01);
				holder.setPrefWidth(1200);
				window.layout();
				assertEquals(1200, holder.getWidth(), 0.01);
				assertSame(body, tabs.getSelectionModel().getSelectedItem());
				assertLabelsFit(comparison);
			} finally {
				stage.close();
			}
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static void refreshPanels(RobotLab lab) throws Exception {
		for (String name : Arrays.asList("setupMainPanel", "setupTabs")) {
			Method refresh = RobotLab.class.getDeclaredMethod(name);
			refresh.setAccessible(true);
			refresh.invoke(lab);
		}
	}

	private static RobotLab createRobotLab(FXMLLoader loader) {
		SelectionSession session = mock(SelectionSession.class);
		when(session.numberSelected()).thenReturn(1);
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(camera.getCamera()).thenReturn(new PerspectiveCamera());
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(engine.getOverlayPane()).thenReturn(new Pane());
		return new RobotLab(session, mock(ActiveProject.class), (VBox) loader.getNamespace().get("baseRobotBox"),
				(Button) loader.getNamespace().get("makeRobotButton"),
				(Button) loader.getNamespace().get("calibrationStandButton"),
				(TabPane) loader.getNamespace().get("robotLabTabPane"), (Tab) loader.getNamespace().get("bodyTab"),
				(Tab) loader.getNamespace().get("headTab"), (Tab) loader.getNamespace().get("robotScriptsTab"),
				(VBox) loader.getNamespace().get("robotScriptsContent"), (Tab) loader.getNamespace().get("advancedTab"),
				(GridPane) loader.getNamespace().get("RobotBasePanel"),
				(GridPane) loader.getNamespace().get("controllerGrid"),
				(GridPane) loader.getNamespace().get("controllerFeaturesGrid"), mock(WorkplaneManager.class),
				(VBox) loader.getNamespace().get("controllersVBox"),
				(GridPane) loader.getNamespace().get("robotFeaturesComparison"),
				(VBox) loader.getNamespace().get("optionProvide"), (VBox) loader.getNamespace().get("optionsConsume"),
				(GridPane) loader.getNamespace().get("wheelOptionGrid"),
				(GridPane) loader.getNamespace().get("legsOptionGrid"),
				(GridPane) loader.getNamespace().get("armsOptionGrid"), engine, mock(RulerManager.class),
				mock(ControlSprites.class));
	}

	private static void assertLabelsFit(Node node) {
		if (node instanceof Label) {
			Label label = (Label) node;
			assertTrue(label.getWidth() + 1 >= label.prefWidth(-1), "Label must fit: " + label.getText());
		}
		if (node instanceof Parent)
			for (Node child : ((Parent) node).getChildrenUnmodifiable())
				assertLabelsFit(child);
	}

	private static FXMLLoader loadRobotLabHolder() throws Exception {
		NodeList panes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(RobotLab.class.getResource("/com/commonwealthrobotics/MainWindow.fxml").toExternalForm())
				.getElementsByTagName("AnchorPane");
		Element holder = null;
		for (int i = 0; i < panes.getLength(); i++) {
			Element pane = (Element) panes.item(i);
			if ("RobotLabHolder".equals(pane.getAttribute("fx:id")))
				holder = pane;
		}
		assertNotNull(holder);
		holder.setAttribute("xmlns:fx", "http://javafx.com/fxml/1");
		NodeList buttons = holder.getElementsByTagName("Button");
		for (int i = 0; i < buttons.getLength(); i++)
			((Element) buttons.item(i)).removeAttribute("onAction");
		Transformer transformer = TransformerFactory.newInstance().newTransformer();
		transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
		StringWriter markup = new StringWriter();
		transformer.transform(new DOMSource(holder), new StreamResult(markup));
		String imports = "<?import java.lang.String?><?import javafx.scene.control.*?><?import javafx.scene.layout.*?>"
				+ "<?import javafx.geometry.Insets?><?import javafx.scene.text.Font?><?import javafx.scene.image.ImageView?>";
		FXMLLoader loader = new FXMLLoader();
		loader.setResources(ResourceBundle.getBundle("lang.Messages", Locale.ENGLISH));
		loader.load(new ByteArrayInputStream((imports + markup).getBytes(StandardCharsets.UTF_8)));
		return loader;
	}

	@Test
	void runtimeUsesCombinedConsumedPeakWattsOppositeRatedCapacity() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			RobotFeaturesView.renderSummary(features("{batteryWattHour:6,batteryPeakWatt:100}"),
					Arrays.asList(features("{batteryPeakWatt:1}"), features("{batteryPeakWatt:2}")), comparison);
			List<Node> pair = cells(comparison, RobotFeaturesView.Feature.CAPACITY);
			assertEquals(GridPane.getRowIndex(pair.get(0)), GridPane.getRowIndex(pair.get(1)));
			HBox runtime = (HBox) pair.get(1);
			assertTrue(runtime.getStyleClass().contains("robot-estimated-runtime"));
			assertEquals(RobotText.text("robot.feature.estimatedRuntime"),
					((Label) runtime.getChildren().get(2)).getText());
			assertEquals(RobotText.number(2, 2) + " " + RobotText.text("robot.unit.hours"),
					((Label) runtime.getChildren().get(1)).getText());
		});
	}

	@Test
	void zeroPeakDemandShowsLocalizedNoLoadInsteadOfAnInvalidRuntime() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			RobotFeaturesView.renderSummary(features("{batteryWattHour:6,batteryPeakWatt:100}"),
					Collections.<ControllerFeatures>emptyList(), comparison);
			HBox runtime = (HBox) cells(comparison, RobotFeaturesView.Feature.CAPACITY).get(1);
			assertEquals(RobotText.text("robot.runtime.noLoad"), ((Label) runtime.getChildren().get(1)).getText());
		});
	}

	@Test
	void runtimeRefreshesWithCapacityAndLoadEvenWhenPowerRatingIsExceeded() throws Exception {
		onFx(() -> {
			GridPane comparison = new GridPane();
			double[][] cases = {{2, 4, 0.5}, {4, 4, 1}, {4, 8, 0.5}};
			for (double[] values : cases) {
				RobotFeaturesView.renderSummary(features("{batteryWattHour:" + values[0] + ",batteryPeakWatt:4}"),
						Arrays.asList(features("{batteryPeakWatt:" + values[1] + "}")), comparison);
				HBox runtime = (HBox) cells(comparison, RobotFeaturesView.Feature.CAPACITY).get(1);
				assertEquals(RobotText.number(values[2], 2) + " " + RobotText.text("robot.unit.hours"),
						((Label) runtime.getChildren().get(1)).getText());
			}
		});
	}

	@Test
	void hoverStillDisplaysEnergyRequirementsInsteadOfRuntime() throws Exception {
		onFx(() -> {
			VBox provided = new VBox();
			VBox consumed = new VBox();
			ControllerFeatures supply = features("{batteryWattHour:2,batteryPeakWatt:4}");
			RobotFeaturesView.render(supply, features("{batteryWattHour:1,batteryPeakWatt:2}"), supply, provided,
					consumed);
			for (Node row : consumed.getChildren()) {
				assertFalse(row.getStyleClass().contains("robot-estimated-runtime"));
				if (row.getUserData() == RobotFeaturesView.Feature.CAPACITY)
					assertEquals(RobotText.text("robot.feature.batteryWattHour"),
							((Label) ((HBox) row).getChildren().get(2)).getText());
			}
		});
	}

	@Test
	void summaryAndHoverRowsPutValuesBeforeLabels() throws Exception {
		onFx(() -> {
			ControllerFeatures supplied = features(
					"{servoChannels:8,voltages:[5],batteryPeakWatt:4.44,batteryWattHour:1.48}");
			ControllerFeatures needs = features("{servoChannels:3,voltages:[5],batteryPeakWatt:2}");
			GridPane comparison = new GridPane();
			RobotFeaturesView.renderSummary(supplied, Arrays.asList(needs), comparison);
			VBox provided = new VBox();
			VBox consumed = new VBox();
			RobotFeaturesView.render(supplied, needs, supplied, provided, consumed);
			for (Node node : comparison.getChildren()) {
				if (node.getUserData() instanceof RobotFeaturesView.Feature
						&& !node.getStyleClass().contains("robot-feature-placeholder")) {
					RobotFeaturesView.Feature feature = (RobotFeaturesView.Feature) node.getUserData();
					HBox row = (HBox) node;
					String label = row.getStyleClass().contains("robot-estimated-runtime")
							? RobotText.text("robot.feature.estimatedRuntime")
							: feature.label();
					assertEquals(label, ((Label) row.getChildren().get(2)).getText());
					assertFalse(((Label) row.getChildren().get(1)).getText().isEmpty());
				}
			}
			for (VBox column : Arrays.asList(provided, consumed)) {
				for (Node node : column.getChildren()) {
					RobotFeaturesView.Feature feature = (RobotFeaturesView.Feature) node.getUserData();
					HBox row = (HBox) node;
					assertEquals(feature.amount(column == provided ? supplied : needs),
							((Label) row.getChildren().get(1)).getText());
					assertEquals(feature.label(), ((Label) row.getChildren().get(2)).getText());
				}
			}
		});
	}

	private static List<Node> cells(GridPane comparison, RobotFeaturesView.Feature feature) {
		List<Node> cells = new ArrayList<>();
		for (Node node : comparison.getChildren())
			if (node.getUserData() == feature)
				cells.add(node);
		return cells;
	}

	private static ControllerFeatures features(String json) {
		return new Gson().fromJson(json, ControllerFeatures.class);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
}
