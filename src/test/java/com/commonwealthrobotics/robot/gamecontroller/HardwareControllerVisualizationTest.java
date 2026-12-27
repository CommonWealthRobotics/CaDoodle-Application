package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Circle;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HardwareControllerVisualizationTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	@Test
	void previewDoesNotSendInputAndHardwareUpdatesVisualsAndOutput() throws Exception {
		onFx(() -> {
			List<String> events = new ArrayList<>();
			FxmlJogWidget widget = new FxmlJogWidget((axis, value) -> events.add(axis + ":" + value));
			Pane stick = (Pane) widget.getNode().lookup("#leftStick");
			Circle knob = (Circle) stick.getChildren().get(1);
			Button a = (Button) widget.getNode().lookup("#a");
			widget.setMappingPreview(true);
			widget.visualize("l-joy-left-right", -1);
			widget.visualize("a-mode", 1);
			assertTrue(knob.getTranslateX() < 0);
			assertTrue(a.getOpacity() < 1);
			assertTrue(events.isEmpty());
			assertEquals(0, widget.getValue("a-mode"));
			widget.setMappingPreview(false);
			widget.setHardwareConnected(true);
			widget.acceptHardwareValue("l-joy-left-right", 1);
			widget.acceptHardwareValue("a-mode", 1);
			assertTrue(knob.getTranslateX() > 0);
			assertEquals(1, widget.getValue("a-mode"));
			assertEquals(2, events.size());
			widget.setHardwareConnected(false);
			assertEquals(0, knob.getTranslateX());
			assertEquals(1, a.getOpacity());
			assertEquals(0, widget.getValue("a-mode"));
			assertEquals(4, events.size());
		});
	}

	@Test
	void pairedButtonsShowSignedInputAndRejectInvalidHardwareValues() throws Exception {
		onFx(() -> {
			FxmlJogWidget widget = new FxmlJogWidget((axis, value) -> {
			});
			Button left = (Button) widget.getNode().lookup("#left");
			Button right = (Button) widget.getNode().lookup("#right");
			widget.acceptHardwareValue("arrow-left-right", -1);
			assertTrue(left.getOpacity() < right.getOpacity());
			widget.acceptHardwareValue("arrow-left-right", 1);
			assertTrue(right.getOpacity() < left.getOpacity());
			assertThrows(IllegalArgumentException.class, () -> widget.acceptHardwareValue("a-mode", Float.NaN));
			assertThrows(IllegalArgumentException.class, () -> widget.acceptHardwareValue("a-mode", 2));
			widget.reset();
			assertEquals(1, right.getOpacity());
		});
	}
}
