package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

class RobotPanelLayoutTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void contentCannotExpandDrawerOrDisplaceViewport() throws Exception {
		onFx(() -> {
			Fixture fixture = new Fixture();
			fixture.layout();
			double viewportWidth = fixture.viewport.getWidth();
			StringBuilder trace = new StringBuilder();
			for (int i = 0; i < 2000; i++)
				trace.append("at script.Cad.generate(Cad.groovy:123) ");
			fixture.trace.setText(trace.toString());
			fixture.content.getChildren().add(new Label(trace.toString()));
			fixture.layout();
			assertEquals(RobotPanelLayout.DEFAULT_WIDTH, fixture.holder.getWidth(), 0.01);
			assertEquals(viewportWidth, fixture.viewport.getWidth(), 0.01);
			assertEquals(RobotPanelLayout.DEFAULT_WIDTH - RobotPanelLayout.HANDLE_WIDTH, fixture.tabs.getWidth(), 0.01);
			assertNotNull(fixture.holder.getClip());
			fixture.tabs.getSelectionModel().select(1);
			fixture.layout();
			assertEquals(RobotPanelLayout.DEFAULT_WIDTH, fixture.holder.getWidth(), 0.01);
		});
	}

	@Test
	void rightEdgeDragCanExceedTreeWidthLimitAndSurvivesClosing() throws Exception {
		onFx(() -> {
			Fixture fixture = new Fixture();
			fixture.layout();
			Region handle = (Region) fixture.holder.getChildren().get(1);
			drag(handle, 100, 140);
			fixture.layout();
			assertEquals(RobotPanelLayout.DEFAULT_WIDTH + 40, fixture.holder.getWidth(), 0.01);
			fixture.panel.setOpen(false);
			fixture.layout();
			assertFalse(fixture.holder.isVisible());
			assertFalse(fixture.holder.isManaged());
			assertEquals(1000, fixture.viewport.getWidth(), 0.01);
			fixture.panel.setOpen(true);
			fixture.layout();
			assertEquals(RobotPanelLayout.DEFAULT_WIDTH + 40, fixture.holder.getWidth(), 0.01);
			drag(handle, 100, 600);
			fixture.layout();
			assertEquals(RobotPanelLayout.DEFAULT_WIDTH + 540, fixture.holder.getWidth(), 0.01);
			drag(handle, 100, -10000);
			fixture.layout();
			assertEquals(RobotPanelLayout.MIN_WIDTH, fixture.holder.getWidth(), 0.01);
			fixture.root.resize(160, 600);
			fixture.root.layout();
			assertEquals(RobotPanelLayout.MIN_WIDTH, fixture.holder.getWidth(), 0.01);
		});
	}

	private static void drag(Region handle, double start, double end) {
		handle.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, start));
		handle.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, end));
	}

	private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x) {
		return new MouseEvent(type, x, 10, x, 10, MouseButton.PRIMARY, 1, false, false, false, false, true, false,
				false, false, false, false, null);
	}

	private static class Fixture {
		final TextArea trace = new TextArea();
		final VBox content = new VBox(trace);
		final TabPane tabs = new TabPane(new Tab("Scripts", content), new Tab("Robot", new VBox()));
		final AnchorPane holder = new AnchorPane(tabs);
		final Region viewport = new Region();
		final HBox root = new HBox(holder, viewport);
		final RobotPanelLayout panel;

		Fixture() {
			AnchorPane.setTopAnchor(tabs, 0.0);
			AnchorPane.setBottomAnchor(tabs, 0.0);
			AnchorPane.setLeftAnchor(tabs, 0.0);
			AnchorPane.setRightAnchor(tabs, 0.0);
			HBox.setHgrow(viewport, Priority.ALWAYS);
			panel = new RobotPanelLayout(holder, tabs);
			new Scene(root, 1000, 600);
		}

		void layout() {
			root.applyCss();
			root.layout();
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
