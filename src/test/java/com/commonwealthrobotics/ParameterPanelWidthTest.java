package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.PropertyResourceBundle;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;

import com.neuronrobotics.bowlerstudio.BowlerStudio;

import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;

class ParameterPanelWidthTest {
	@BeforeAll
	static void startFx() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
		assertTrue(started.await(15, TimeUnit.SECONDS));
	}

	@Test
	void widerSnapControlsDoNotStretchTheRightAlignedParameterPanel() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			FXMLLoader loader = new FXMLLoader(getClass().getResource("MainWindow.fxml"));
			try (InputStream input = getClass().getResourceAsStream("/lang/Messages_en.properties")) {
				loader.setResources(new PropertyResourceBundle(new InputStreamReader(input, StandardCharsets.UTF_8)));
			}
			GridPane overlay = loader.load(new ByteArrayInputStream(overlayFxml()));
			AnchorPane holder = (AnchorPane) loader.getNamespace().get("shapeConfigurationHolder");
			@SuppressWarnings("unchecked")
			ComboBox<String> snap = (ComboBox<String>) loader.getNamespace().get("snapGrid");
			snap.getItems().addAll("1.0000 mm", "1.5875 mm 1/16 inch");
			snap.getSelectionModel().selectFirst();
			StackPane root = new StackPane(overlay);
			root.getStylesheets().add(getClass().getResource("stylesheet.css").toExternalForm());
			root.setStyle("-fx-font-size: 14pt");
			new Scene(root, 1200, 800);
			for (double width : new double[]{1200, 900}) {
				root.resize(width, 800);
				root.applyCss();
				root.layout();
				assertTrue(snap.getParent().getParent().getLayoutBounds().getWidth() > holder.prefWidth(-1),
						"The footer must be wider to exercise the shared-column constraint");
				assertEquals(holder.prefWidth(-1), holder.getWidth(), 1,
						"The parameter panel must use its own preferred width");
				assertEquals(overlay.getWidth(), holder.getBoundsInParent().getMaxX(), 1,
						"The narrower panel must remain aligned to the viewport's right edge");
			}
			return null;
		});
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private byte[] overlayFxml() throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		Document original;
		try (InputStream input = getClass().getResourceAsStream("MainWindow.fxml")) {
			original = factory.newDocumentBuilder().parse(input);
		}
		Document isolated = factory.newDocumentBuilder().newDocument();
		NodeList instructions = original.getChildNodes();
		for (int i = 0; i < instructions.getLength(); i++) {
			org.w3c.dom.Node node = instructions.item(i);
			if (node.getNodeType() == org.w3c.dom.Node.PROCESSING_INSTRUCTION_NODE)
				isolated.appendChild(isolated.importNode(node, true));
		}
		NodeList elements = original.getElementsByTagName("GridPane");
		for (int i = 0; i < elements.getLength(); i++) {
			Element element = (Element) elements.item(i);
			if (!"buttonGrid".equals(element.getAttribute("fx:id")))
				continue;
			Element root = (Element) isolated.importNode(element, true);
			root.setAttribute("xmlns", "http://javafx.com/javafx/25");
			root.setAttribute("xmlns:fx", "http://javafx.com/fxml/1");
			removeEventHandlers(root);
			isolated.appendChild(root);
			ByteArrayOutputStream output = new ByteArrayOutputStream();
			TransformerFactory.newInstance().newTransformer().transform(new DOMSource(isolated),
					new StreamResult(output));
			return output.toByteArray();
		}
		throw new AssertionError("The overlay grid must exist in MainWindow.fxml");
	}

	private static void removeEventHandlers(Element element) {
		NamedNodeMap attributes = element.getAttributes();
		for (int i = attributes.getLength() - 1; i >= 0; i--) {
			String name = attributes.item(i).getNodeName();
			if (name.startsWith("on"))
				element.removeAttribute(name);
		}
		NodeList children = element.getChildNodes();
		for (int i = 0; i < children.getLength(); i++) {
			if (children.item(i) instanceof Element)
				removeEventHandlers((Element) children.item(i));
		}
	}
}
