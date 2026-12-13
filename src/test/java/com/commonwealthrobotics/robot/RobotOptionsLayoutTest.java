package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Arrays;
import java.util.ResourceBundle;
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
import org.w3c.dom.Element;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

class RobotOptionsLayoutTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {});
		Platform.setImplicitExit(false);
	}

	@Test
	void optionsTabContainsOnlyTheSharedSplitAndNoPerTypeScrollPanes() throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
				RobotLab.class.getResource("/com/commonwealthrobotics/MainWindow.fxml").toExternalForm());
		NodeList tabs = document.getElementsByTagName("Tab");
		Element optionsTab = null;
		for (int i = 0; i < tabs.getLength(); i++) {
			Element tab = (Element) tabs.item(i);
			if ("headTab".equals(tab.getAttribute("fx:id")))
				optionsTab = tab;
		}
		assertNotNull(optionsTab);
		assertEquals(2, optionsTab.getElementsByTagName("ScrollPane").getLength());
		assertEquals(1, optionsTab.getElementsByTagName("SplitPane").getLength());
		Element split = (Element) optionsTab.getElementsByTagName("SplitPane").item(0);
		assertSame(optionsTab, split.getParentNode().getParentNode());
		for (String id : Arrays.asList("controllerGrid", "armsOptionGrid", "legsOptionGrid", "wheelOptionGrid",
				"controllerFeaturesGrid")) {
			int matches = 0;
			NodeList grids = optionsTab.getElementsByTagName("GridPane");
			for (int i = 0; i < grids.getLength(); i++)
				if (id.equals(((Element) grids.item(i)).getAttribute("fx:id")))
					matches++;
			assertEquals(1, matches, id);
		}
	}

	@Test
	void buttonBrowserAndDetailsScrollIndependentlyWithResizableDivider() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			FXMLLoader loader = loaderForOptionsSplit();
			SplitPane split = loader.getRoot();
			assertEquals(Orientation.VERTICAL, split.getOrientation());
			assertEquals(2, split.getItems().size());
			ScrollPane browser = (ScrollPane) split.getItems().get(0);
			ScrollPane details = (ScrollPane) split.getItems().get(1);
			assertTrue(browser.isFitToWidth());
			assertTrue(details.isFitToWidth());
			assertInstanceOf(VBox.class, browser.getContent());
			for (String id : Arrays.asList("controllerGrid", "armsOptionGrid", "legsOptionGrid", "wheelOptionGrid")) {
				GridPane grid = (GridPane) loader.getNamespace().get(id);
				assertSame(browser.getContent(), grid.getParent());
				for (int i = 0; i < 36; i++) {
					Button button = new Button("Option " + i);
					button.setMinHeight(70);
					grid.add(button, i % 3, i / 3);
				}
			}
			GridPane featureGrid = (GridPane) loader.getNamespace().get("controllerFeaturesGrid");
			assertSame(featureGrid, details.getContent());
			VBox features = (VBox) loader.getNamespace().get("optionsConsume");
			for (int i = 0; i < 50; i++)
				features.getChildren().add(new Label("Feature " + i));
			Stage stage = new Stage();
			try {
				stage.setScene(new Scene(split, 380, 600));
				stage.show();
				split.applyCss();
				split.layout();
				assertTrue(browser.getContent().getLayoutBounds().getHeight() > browser.getViewportBounds().getHeight());
				assertTrue(details.getContent().getLayoutBounds().getHeight() > details.getViewportBounds().getHeight());
				browser.setVvalue(1);
				assertEquals(0, details.getVvalue(), 1e-9);
				details.setVvalue(0.5);
				assertEquals(1, browser.getVvalue(), 1e-9);
				double before = split.getDividerPositions()[0];
				split.setDividerPositions(0.7);
				split.layout();
				assertTrue(split.getDividerPositions()[0] > before);
				assertEquals(1, browser.getVvalue(), 1e-9);
				assertEquals(0.5, details.getVvalue(), 1e-9);
			} finally {
				stage.close();
			}
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static FXMLLoader loaderForOptionsSplit() throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
				RobotLab.class.getResource("/com/commonwealthrobotics/MainWindow.fxml").toExternalForm());
		NodeList splits = document.getElementsByTagName("SplitPane");
		Element target = null;
		for (int i = 0; i < splits.getLength(); i++) {
			Element element = (Element) splits.item(i);
			if ("robotOptionsSplit".equals(element.getAttribute("fx:id")))
				target = element;
		}
		assertNotNull(target, "The RobotLab options and details must share a SplitPane");
		target.setAttribute("xmlns:fx", "http://javafx.com/fxml/1");
		Transformer transformer = TransformerFactory.newInstance().newTransformer();
		transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
		StringWriter markup = new StringWriter();
		transformer.transform(new DOMSource(target), new StreamResult(markup));
		String imports = "<?import javafx.scene.control.*?><?import javafx.scene.layout.*?>"
				+ "<?import javafx.geometry.Insets?><?import javafx.scene.text.Font?>";
		FXMLLoader loader = new FXMLLoader();
		loader.setResources(new ResourceBundle() {
			@Override
			protected Object handleGetObject(String key) {
				return key;
			}

			@Override
			public Enumeration<String> getKeys() {
				return Collections.enumeration(Arrays.asList("mainwindow.controllers", "mainwindow.arms", "mainwindow.legs",
						"mainwindow.wheels", "mainwindow.provides", "mainwindow.consumes"));
			}
		});
		// Load the actual tab fragment without constructing the application controller.
		byte[] fxml = (imports + markup).getBytes(StandardCharsets.UTF_8);
		loader.load(new ByteArrayInputStream(fxml));
		return loader;
	}
}
