package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.google.gson.Gson;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Bounds;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

class RobotDeviceLayoutTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void deviceImagesHaveAnEightyPixelCanvasWithoutShrinkingTheButton() throws Exception {
		onFx(() -> {
			RobotDevicePanel panel = new RobotDevicePanel();
			panel.addDevice("A controller with a long device name", new WritableImage(80, 80), () -> true, () -> {
			});
			StackPane root = new StackPane(panel);
			new Scene(root, 220, 280);
			root.applyCss();
			root.layout();
			Button button = (Button) panel.lookup(".button");
			ImageView image = (ImageView) button.getGraphic();
			assertEquals(80, image.getFitWidth());
			assertEquals(80, image.getFitHeight());
			assertTrue(button.getWidth() >= image.getBoundsInParent().getWidth());
			assertTrue(button.getHeight() >= image.getBoundsInParent().getHeight());
		});
	}

	@Test
	void deviceTilesExpandToKeepNamesAndModeOnSingleLines() throws Exception {
		onFx(() -> {
			RobotDevicePanel panel = new RobotDevicePanel();
			panel.addDevice("A controller name that needs more room than its image", new WritableImage(80, 80),
					() -> true, () -> {
					});
			StackPane root = new StackPane(panel);
			new Scene(root, 240, 240);
			root.applyCss();
			root.layout();
			VBox tile = (VBox) panel.getChildren().get(0);
			for (javafx.scene.Node child : tile.getChildren()) {
				if (!(child instanceof Label))
					continue;
				Label label = (Label) child;
				assertFalse(label.isWrapText());
				assertTrue(label.getWidth() >= label.prefWidth(-1), "The complete label must fit on one line");
			}
		});
	}

	@Test
	void longSummaryAndDeviceNamesKeepLastButtonReachableInNarrowMainPage() throws Exception {
		onFx(() -> {
			FXMLLoader loader = mainPage();
			Region page = loader.getRoot();
			VBox body = (VBox) loader.getNamespace().get("baseRobotBox");
			VBox summaries = (VBox) loader.getNamespace().get("controllersVBox");
			GridPane information = (GridPane) loader.getNamespace().get("RobotBasePanel");
			GridPane capabilities = (GridPane) loader.getNamespace().get("robotFeaturesComparison");
			ControllerFeatures features = new Gson().fromJson(
					"{servoChannels:16,batteryPeakWatt:100,batteryWattHour:20,voltages:[5,12,24]}",
					ControllerFeatures.class);
			RobotFeaturesView.renderSummary(features, Collections.singletonList(features), capabilities);
			for (int i = 0; i < 12; i++) {
				Label summary = new Label(
						"Controller " + i + ": long controller description that wraps across multiple lines");
				summary.setWrapText(true);
				summary.setMinWidth(0);
				summaries.getChildren().add(summary);
			}
			RobotDevicePanel panel = new RobotDevicePanel();
			for (int i = 0; i < 9; i++)
				panel.addDevice("Controller with a long name " + i, new WritableImage(80, 80), () -> true, () -> {
				});
			information.add(panel, 0, 7, GridPane.REMAINING, 1);
			StackPane root = new StackPane(page);
			Scene scene = new Scene(root, 360, 280);
			root.applyCss();
			root.layout();
			assertTrue(summaries.localToScene(summaries.getBoundsInLocal()).getMaxY() <= capabilities
					.localToScene(capabilities.getBoundsInLocal()).getMinY());
			assertTrue(capabilities.localToScene(capabilities.getBoundsInLocal()).getMaxY() <= panel
					.localToScene(panel.getBoundsInLocal()).getMinY());
			int separators = 0;
			for (javafx.scene.Node node : information.getChildren()) {
				if (!(node instanceof Separator))
					continue;
				separators++;
				Separator separator = (Separator) node;
				assertTrue(separator.getWidth() >= information.getWidth() - information.getInsets().getLeft()
						- information.getInsets().getRight() - 1);
				assertTrue(separator.getHeight() > 0);
			}
			assertEquals(2, separators);
			if (page instanceof ScrollPane) {
				((ScrollPane) page).setVvalue(1);
				root.layout();
			}
			Button last = lastButton(panel);
			Bounds bounds = last.localToScene(last.getBoundsInLocal());
			assertTrue(bounds.getMinX() >= 0 && bounds.getMaxX() <= scene.getWidth(), bounds.toString());
			assertTrue(bounds.getMinY() >= 0 && bounds.getMaxY() <= scene.getHeight(), bounds.toString());
			assertTrue(body.getWidth() <= scene.getWidth(), "Tiles that fit the page must flow within its width");
		});
	}

	@Test
	void extraLongSingleLineNamesCanScrollHorizontallyInsteadOfBeingClipped() throws Exception {
		onFx(() -> {
			FXMLLoader loader = mainPage();
			ScrollPane page = loader.getRoot();
			GridPane information = (GridPane) loader.getNamespace().get("RobotBasePanel");
			RobotDevicePanel panel = new RobotDevicePanel();
			panel.addDevice("A controller with a device source name wider than the entire narrow robot lab drawer",
					new WritableImage(80, 80), () -> true, () -> {
					});
			information.add(panel, 0, 7, GridPane.REMAINING, 1);
			StackPane root = new StackPane(page);
			new Scene(root, 240, 280);
			root.applyCss();
			root.layout();
			Label label = (Label) ((VBox) panel.getChildren().get(0)).getChildren().get(2);
			assertTrue(label.getWidth() >= label.prefWidth(-1));
			assertTrue(page.getContent().getLayoutBounds().getWidth() > page.getViewportBounds().getWidth());
			page.setHvalue(1);
			page.setVvalue(1);
			root.layout();
			Bounds viewport = page.lookup(".viewport").localToScene(page.lookup(".viewport").getBoundsInLocal());
			Bounds caption = label.localToScene(label.getBoundsInLocal());
			assertTrue(caption.getMaxX() <= viewport.getMaxX() + 1);
			assertTrue(caption.getMaxX() > viewport.getMinX());
		});
	}

	private static Button lastButton(Parent parent) {
		Button last = null;
		for (javafx.scene.Node child : parent.getChildrenUnmodifiable()) {
			if (child instanceof Button)
				last = (Button) child;
			else if (child instanceof Parent) {
				Button nested = lastButton((Parent) child);
				if (nested != null)
					last = nested;
			}
		}
		return last;
	}

	private static FXMLLoader mainPage() throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(RobotLab.class.getResource("/com/commonwealthrobotics/MainWindow.fxml").toExternalForm());
		NodeList tabs = document.getElementsByTagName("Tab");
		Element target = null;
		for (int i = 0; i < tabs.getLength(); i++) {
			Element tab = (Element) tabs.item(i);
			if (!"bodyTab".equals(tab.getAttribute("fx:id")))
				continue;
			org.w3c.dom.Node content = tab.getElementsByTagName("content").item(0);
			for (org.w3c.dom.Node child = content.getFirstChild(); child != null; child = child.getNextSibling())
				if (child instanceof Element) {
					target = (Element) child;
					break;
				}
		}
		assertNotNull(target);
		target.setAttribute("xmlns:fx", "http://javafx.com/fxml/1");
		NodeList buttons = target.getElementsByTagName("Button");
		for (int i = 0; i < buttons.getLength(); i++)
			((Element) buttons.item(i)).removeAttribute("onAction");
		Transformer transformer = TransformerFactory.newInstance().newTransformer();
		transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
		StringWriter markup = new StringWriter();
		transformer.transform(new DOMSource(target), new StreamResult(markup));
		String imports = "<?import javafx.scene.control.*?><?import javafx.scene.layout.*?>"
				+ "<?import javafx.scene.image.ImageView?><?import javafx.geometry.Insets?>"
				+ "<?import javafx.scene.text.Font?><?import java.lang.String?>";
		FXMLLoader loader = new FXMLLoader();
		loader.setResources(RobotText.bundle());
		loader.load(new ByteArrayInputStream((imports + markup).getBytes(StandardCharsets.UTF_8)));
		return loader;
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(20, TimeUnit.SECONDS);
	}
}
