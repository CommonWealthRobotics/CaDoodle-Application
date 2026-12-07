package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.PropertyResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

class BezierLoftResourcesTest {
	@Test
	void buttonSitsInItsOwnGroupAndCanStartWithoutSelection() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("MainWindow.fxml")) {
			NodeList buttons = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
					.getElementsByTagName("Button");
			Element button = findButton(buttons, "bezierLoftButton");
			assertNotNull(button);
			assertNotEquals("true", button.getAttribute("disable"));
			assertEquals("false", button.getAttribute("visible"));
			assertEquals("${bezierLoftButton.visible}", button.getAttribute("managed"));
			assertEquals("#onBezierLoft", button.getAttribute("onAction"));
			assertNotNull(MainController.class.getDeclaredMethod("onBezierLoft", javafx.event.ActionEvent.class));
			assertNotNull(MainController.class.getDeclaredField("bezierLoftButton"));
			assertEquals("%mainwindow.bezier_loft",
					((Element) button.getElementsByTagName("Tooltip").item(0)).getAttribute("text"));
			assertEquals("bezier-loft-image-view",
					((Element) button.getElementsByTagName("ImageView").item(0)).getAttribute("styleClass"));
			Element separator = previousElement(button);
			assertEquals("Separator", separator.getTagName(), "The loft group starts with its own separator");
			assertEquals("VERTICAL", separator.getAttribute("orientation"));
			assertEquals("hullButton", nextElement(button).getAttribute("fx:id"));
			Element group = (Element) button.getParentNode().getParentNode();
			assertEquals("advancedButtons", group.getAttribute("fx:id"));
		}
	}

	@Test
	void timelineHasADedicatedBezierLoftVisibilityCheckBox() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("MainWindow.fxml")) {
			NodeList boxes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
					.getElementsByTagName("CheckBox");
			Element box = null;
			for (int i = 0; i < boxes.getLength(); i++) {
				Element candidate = (Element) boxes.item(i);
				if ("timelineBezierLoftShow".equals(candidate.getAttribute("fx:id")))
					box = candidate;
			}
			assertNotNull(box, "Timeline needs its own show/hide check box for Bezier loft");
			assertEquals("true", box.getAttribute("selected"));
			assertEquals("bezier-loft-image-view",
					((Element) box.getElementsByTagName("ImageView").item(0)).getAttribute("styleClass"));
			Element parent = (Element) box.getParentNode().getParentNode();
			assertEquals("timelineShowButtons", parent.getAttribute("fx:id"));
			assertNotNull(MainController.class.getDeclaredField("timelineBezierLoftShow"));
			assertNotNull(TimelineManager.class.getDeclaredField("timelineBezierLoftShow"));
		}
	}

	@Test
	void everyLanguageHasTooltipAndTimelineOperationLabels() throws Exception {
		try (Stream<Path> files = Files.list(Paths.get("src/main/resources/lang"))) {
			List<Path> bundles = files.filter(path -> path.getFileName().toString().startsWith("Messages"))
					.filter(path -> path.toString().endsWith(".properties")).collect(Collectors.toList());
			assertTrue(bundles.size() > 1);
			for (Path path : bundles) {
				List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
				try (InputStream input = Files.newInputStream(path)) {
					PropertyResourceBundle bundle = new PropertyResourceBundle(
							new InputStreamReader(input, StandardCharsets.UTF_8));
					for (String key : new String[]{"mainwindow.bezier_loft", "BezierLoft", "BezierLoftOperation",
							"bezier.slices"}) {
						assertEquals(1, lines.stream().filter(line -> line.startsWith(key + "=")).count(),
								path + ": " + key);
						assertFalse(bundle.getString(key).trim().isEmpty(), path + ": " + key);
					}
					assertEquals(bundle.getString("BezierLoft"), bundle.getString("BezierLoftOperation"));
				}
			}
		}
	}

	@Test
	void bundledIconHasTransparencyAndStylesheetMapping() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("light/bezier-loft.png")) {
			assertNotNull(input);
			BufferedImage image = ImageIO.read(input);
			assertNotNull(image);
			assertEquals(128, image.getWidth());
			assertEquals(128, image.getHeight());
			assertTrue(image.getColorModel().hasAlpha());
			assertEquals(0, image.getRGB(0, 0) >>> 24);
		}
		String css = new String(
				Files.readAllBytes(Paths.get("src/main/resources/com/commonwealthrobotics/stylesheet.css")),
				StandardCharsets.UTF_8);
		assertTrue(css.matches(
				"(?s).*\\.bezier-loft-image-view\\s*\\{\\s*-fx-image:\\s*url\\(\"light/bezier-loft.png\"\\);\\s*\\}.*"));
	}

	private static Element findButton(NodeList buttons, String id) {
		for (int i = 0; i < buttons.getLength(); i++) {
			Element candidate = (Element) buttons.item(i);
			if (id.equals(candidate.getAttribute("fx:id")))
				return candidate;
		}
		throw new AssertionError("Missing button: " + id);
	}

	private static Element nextElement(Node node) {
		Node next = node.getNextSibling();
		while (next != null && next.getNodeType() != Node.ELEMENT_NODE)
			next = next.getNextSibling();
		assertNotNull(next);
		return (Element) next;
	}

	private static Element previousElement(Node node) {
		Node previous = node.getPreviousSibling();
		while (previous != null && previous.getNodeType() != Node.ELEMENT_NODE)
			previous = previous.getPreviousSibling();
		assertNotNull(previous);
		return (Element) previous;
	}
}
