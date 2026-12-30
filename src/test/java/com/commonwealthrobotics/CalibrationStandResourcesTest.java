package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

class CalibrationStandResourcesTest {
	@Test
	void standButtonIsBesideMakeRobotOnTheFirstRobotLabTab() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("MainWindow.fxml")) {
			assertNotNull(input);
			Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input);
			Element makeRobot = findById(document, "Button", "makeRobotButton");
			Element stand = findById(document, "Button", "calibrationStandButton");
			assertSame(makeRobot.getParentNode(), stand.getParentNode());
			assertSame(stand, nextElement(makeRobot));
			assertEquals("HBox", stand.getParentNode().getParentNode().getNodeName());
			Element pane = findById(document, "TabPane", "robotLabTabPane");
			Node tab = stand.getParentNode();
			while (tab != null && !"Tab".equals(tab.getNodeName()))
				tab = tab.getParentNode();
			assertNotNull(tab);
			assertSame(pane.getElementsByTagName("Tab").item(0), tab);
			assertSame(pane, tab.getParentNode().getParentNode());
			assertEquals("%mainwindow.calibration_stand", stand.getAttribute("text"));
			assertEquals("%mainwindow.calibration_stand",
					((Element) stand.getElementsByTagName("Tooltip").item(0)).getAttribute("text"));
			assertEquals(1, stand.getElementsByTagName("ImageView").getLength());
			assertEquals("false", stand.getAttribute("visible"));
			assertEquals("false", stand.getAttribute("managed"));
			assertNotNull(MainController.class.getDeclaredField("calibrationStandButton"));
		}
	}

	@Test
	void allLanguageBundlesDefineBothKeysExactlyOnceWithNonemptyValues() throws Exception {
		try (Stream<Path> files = Files.list(Paths.get("src/main/resources/lang"))) {
			List<Path> bundles = files.filter(path -> path.getFileName().toString().startsWith("Messages"))
					.filter(path -> path.toString().endsWith(".properties")).collect(Collectors.toList());
			assertEquals(61, bundles.size());
			for (Path path : bundles) {
				Map<String, Integer> occurrences = new HashMap<>();
				Properties properties = new Properties() {
					@Override
					public synchronized Object put(Object key, Object value) {
						occurrences.merge((String) key, 1, Integer::sum);
						return super.put(key, value);
					}
				};
				try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
					properties.load(reader);
				}
				for (String key : new String[]{"CalibrationStand", "mainwindow.calibration_stand"}) {
					assertEquals(Integer.valueOf(1), occurrences.get(key), path + ": " + key);
					assertFalse(properties.getProperty(key).codePoints().allMatch(Character::isWhitespace),
							path + ": " + key);
				}
			}
		}
	}

	@Test
	void bundledIconHasExpectedDimensionsVisiblePixelsAndTransparency() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("light/calibrationStand.png")) {
			assertNotNull(input);
			BufferedImage image = ImageIO.read(input);
			assertNotNull(image);
			assertEquals(96, image.getWidth());
			assertEquals(96, image.getHeight());
			assertTrue(image.getColorModel().hasAlpha());
			boolean transparent = false;
			boolean visible = false;
			for (int y = 0; y < image.getHeight(); y++)
				for (int x = 0; x < image.getWidth(); x++) {
					int alpha = image.getRGB(x, y) >>> 24;
					transparent |= alpha == 0;
					visible |= alpha > 0;
				}
			assertTrue(transparent, "Icon needs a transparent background");
			assertTrue(visible, "Icon must not be entirely transparent");
		}
		String css = new String(
				Files.readAllBytes(Paths.get("src/main/resources/com/commonwealthrobotics/stylesheet.css")),
				StandardCharsets.UTF_8);
		assertTrue(css.matches("(?s).*#calibrationStandButton\\s+\\.image-view\\s*\\{[^}]*"
				+ "-fx-image:\\s*url\\(\"light/calibrationStand\\.png\"\\);[^}]*\\}.*"));
	}

	private static Element findById(Document document, String tag, String id) {
		NodeList candidates = document.getElementsByTagName(tag);
		for (int i = 0; i < candidates.getLength(); i++) {
			Element candidate = (Element) candidates.item(i);
			if (id.equals(candidate.getAttribute("fx:id")))
				return candidate;
		}
		throw new AssertionError("Missing " + tag + ": " + id);
	}

	private static Node nextElement(Node node) {
		Node next = node.getNextSibling();
		while (next != null && next.getNodeType() != Node.ELEMENT_NODE)
			next = next.getNextSibling();
		return next;
	}
}
