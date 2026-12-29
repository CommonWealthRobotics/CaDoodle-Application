package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Bounds;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

class TimelineLayoutTest extends JavaFxTest {
	@Test
	void expandedTimelineResistsCompressionFromTallWorkspaceContent() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			Region tallContent = new Region();
			tallContent.setMinHeight(0);
			tallContent.setPrefHeight(2400);
			f.workspace.getChildren().add(tallContent);
			for (double height : new double[]{1000, 750, 600, 500, 420}) {
				f.layout(1400, height);
				f.assertOpenTimelineFits();
				assertTrue(f.workspace.getHeight() < f.workspace.prefHeight(f.workspace.getWidth()),
						"The workspace must yield height to the open timeline");
			}
		});
	}

	@Test
	void closingReleasesTimelineSpaceAndReopeningRestoresItsMinimum() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			for (double height : new double[]{1000, 600, 800, 500}) {
				f.setOpen(true);
				f.layout(1400, height);
				f.assertOpenTimelineFits();
				double openHeight = f.holder.getHeight();
				double workspaceHeight = f.workspace.getHeight();
				f.setOpen(false);
				f.layout(1400, height);
				assertFalse(f.holder.getChildren().contains(f.content));
				assertEquals(f.holder.getInsets().getTop() + f.holder.getInsets().getBottom(), f.holder.getHeight(), 1,
						"A closed timeline must reserve only its border");
				assertEquals(workspaceHeight + openHeight - f.holder.getHeight(), f.workspace.getHeight(), 1,
						"Closing must give the timeline's height back to the workspace");
				f.setOpen(true);
				f.setOpen(true);
				f.layout(1400, height);
				assertEquals(1, f.holder.getChildren().size());
				assertEquals(openHeight, f.holder.getHeight(), 1);
				f.assertOpenTimelineFits();
			}
		});
	}

	@Test
	void initiallyClosedTimelineDoesNotKeepItsExpandedHeight() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.setOpen(false);
			f.layout(1400, 500);
			assertTrue(f.holder.getHeight() <= f.holder.getInsets().getTop() + f.holder.getInsets().getBottom() + 1);
			f.setOpen(true);
			f.layout(1400, 500);
			f.assertOpenTimelineFits();
		});
	}

	private static final class Fixture {
		final AnchorPane root;
		final HBox workspace;
		final AnchorPane holder;
		final GridPane content;
		final Button toggle;
		final MainController controller = mock(MainController.class, CALLS_REAL_METHODS);
		final Method setOpen = MainController.class.getDeclaredMethod("setTimelineOpenState", boolean.class);

		Fixture() throws Exception {
			FXMLLoader loader = loadWindowLayout();
			root = loader.getRoot();
			workspace = (HBox) loader.getNamespace().get("drawerHolder");
			holder = (AnchorPane) loader.getNamespace().get("timelineHolder");
			content = (GridPane) loader.getNamespace().get("timelineGridPane");
			toggle = (Button) loader.getNamespace().get("timelineButton");
			holder.setPrefWidth(32767);
			setField("timelineHolder", holder);
			setField("timelineGridPane", content);
			setField("timelineImage", loader.getNamespace().get("timelineImage"));
			setField("timelineManager", mock(TimelineManager.class));
			setField("timelineOpen", true);
			setOpen.setAccessible(true);
			new Scene(root, 1400, 900);
		}

		void setOpen(boolean open) throws Exception {
			setOpen.invoke(controller, open);
		}

		void layout(double width, double height) {
			// Resize the window root directly; avoid window-manager timing in layout checks.
			root.resize(width, height);
			root.applyCss();
			root.layout();
		}

		void assertOpenTimelineFits() {
			Bounds bounds = holder.localToScene(holder.getBoundsInLocal());
			assertTrue(bounds.getMinY() >= 0, bounds.toString());
			assertTrue(bounds.getMaxY() <= root.getHeight() + 1, "Timeline extends beyond the window: " + bounds);
			assertTrue(holder.getHeight() >= holder.prefHeight(holder.getWidth()) - 1,
					"The open timeline must retain its preferred height");
			Bounds grid = content.localToScene(content.getBoundsInLocal());
			assertTrue(grid.getMaxY() <= root.getHeight() + 1, "Timeline content extends beyond the window: " + grid);
			Bounds button = toggle.localToScene(toggle.getBoundsInLocal());
			assertTrue(button.getMinY() >= 0 && button.getMaxY() <= root.getHeight() + 1,
					"The timeline toggle must remain reachable");
		}

		private void setField(String name, Object value) throws Exception {
			Field field = MainController.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(controller, value);
		}
	}

	private static FXMLLoader loadWindowLayout() throws Exception {
		URL location = MainController.class.getResource("MainWindow.fxml");
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(location.toExternalForm());
		NodeList elements = document.getElementsByTagName("*");
		for (int i = 0; i < elements.getLength(); i++) {
			Element element = (Element) elements.item(i);
			NamedNodeMap attributes = element.getAttributes();
			for (int j = attributes.getLength() - 1; j >= 0; j--) {
				org.w3c.dom.Node attribute = attributes.item(j);
				if (attribute.getNodeName().startsWith("on") && attribute.getNodeValue().startsWith("#"))
					element.removeAttribute(attribute.getNodeName());
			}
		}
		StringWriter markup = new StringWriter();
		TransformerFactory.newInstance().newTransformer().transform(new DOMSource(document), new StreamResult(markup));
		FXMLLoader loader = new FXMLLoader(location, ResourceBundle.getBundle("lang.Messages", Locale.ENGLISH));
		loader.load(new ByteArrayInputStream(markup.toString().getBytes(StandardCharsets.UTF_8)));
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
		task.get(30, TimeUnit.SECONDS);
	}
}
