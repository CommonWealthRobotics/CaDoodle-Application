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
import org.w3c.dom.NodeList;

class BowlerScriptResourcesTest {
	@Test
	void everyLanguageHasOneTooltipAndOperationLabel() throws Exception {
		try (Stream<Path> files = Files.list(Paths.get("src/main/resources/lang"))) {
			List<Path> bundles = files.filter(path -> path.getFileName().toString().startsWith("Messages"))
					.filter(path -> path.toString().endsWith(".properties")).collect(Collectors.toList());
			assertTrue(bundles.size() > 1);
			for (Path path : bundles) {
				List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
				try (InputStream input = Files.newInputStream(path)) {
					PropertyResourceBundle bundle = new PropertyResourceBundle(
							new InputStreamReader(input, StandardCharsets.UTF_8));
					for (String key : new String[]{"ConvertToBowlerScript", "mainwindow.convert_to_bowler_script"}) {
						assertEquals(1, lines.stream().filter(line -> line.startsWith(key + "=")).count(),
								path + ": " + key);
						assertFalse(bundle.getString(key).trim().isEmpty(), path + ": " + key);
					}
				}
			}
		}
	}

	@Test
	void buttonUsesTranslatedTooltipScriptIconAndControllerAction() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("MainWindow.fxml")) {
			assertNotNull(input);
			NodeList buttons = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
					.getElementsByTagName("Button");
			Element button = findButton(buttons, "convertToBowlerScriptButton");
			assertEquals("#onConvertToBowlerScript", button.getAttribute("onAction"));
			assertEquals("%mainwindow.convert_to_bowler_script",
					((Element) button.getElementsByTagName("Tooltip").item(0)).getAttribute("text"));
			assertEquals("image-bowler-script",
					((Element) button.getElementsByTagName("ImageView").item(0)).getAttribute("styleClass"));
			assertNotNull(MainController.class.getDeclaredField("convertToBowlerScriptButton"));
			assertNotNull(
					MainController.class.getDeclaredMethod("onConvertToBowlerScript", javafx.event.ActionEvent.class));
		}
	}

	@Test
	void bundledScriptIconDecodesWithTransparencyAndStylesheetMapping() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("light/bowler-script.png")) {
			assertNotNull(input);
			BufferedImage image = ImageIO.read(input);
			assertNotNull(image);
			assertEquals(128, image.getWidth());
			assertEquals(128, image.getHeight());
			assertTrue(image.getColorModel().hasAlpha());
			assertEquals(0, image.getRGB(0, 0) >>> 24);
			assertTrue((image.getRGB(24, 64) >>> 24) > 0);
		}
		String css = new String(
				Files.readAllBytes(Paths.get("src/main/resources/com/commonwealthrobotics/stylesheet.css")),
				StandardCharsets.UTF_8);
		assertTrue(css.matches(
				"(?s).*\\.image-bowler-script\\s*\\{\\s*-fx-image:\\s*url\\(\"light/bowler-script.png\"\\);\\s*\\}.*"));
		assertTrue(Files.isRegularFile(Paths.get("imageSource/bowler-script.svg")));
		assertTrue(Files.isRegularFile(Paths.get("imageSource/bowler-script-dark.svg")));
	}

	private static Element findButton(NodeList buttons, String id) {
		for (int i = 0; i < buttons.getLength(); i++) {
			Element candidate = (Element) buttons.item(i);
			if (id.equals(candidate.getAttribute("fx:id")))
				return candidate;
		}
		throw new AssertionError("Missing button: " + id);
	}
}
