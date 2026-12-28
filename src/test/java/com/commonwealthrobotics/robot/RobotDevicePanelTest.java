package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.VBox;

class RobotDevicePanelTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void deviceImagesHaveEightyPixelFitBoxesAndButtonsDispatchTheirOwnActions() throws Exception {
		onFx(() -> {
			RobotDevicePanel panel = new RobotDevicePanel();
			AtomicInteger first = new AtomicInteger();
			AtomicInteger second = new AtomicInteger();
			panel.addDevice("Controller 1", new WritableImage(10, 10), () -> false, first::incrementAndGet);
			panel.addDevice("Limb 1", new WritableImage(10, 10), () -> false, second::incrementAndGet);
			assertTrue(panel.isVisible());
			assertTrue(panel.isManaged());
			Button controller = button(panel, 0);
			for (int i = 0; i < 2; i++) {
				Button device = button(panel, i);
				ImageView image = (ImageView) device.getGraphic();
				assertEquals(80, image.getFitWidth());
				assertEquals(80, image.getFitHeight());
			}
			controller.fire();
			assertEquals(1, first.get());
			assertEquals(0, second.get());
			button(panel, 1).fire();
			assertEquals(1, first.get());
			assertEquals(1, second.get());
		});
	}

	@Test
	void modeIndicatorFollowsActivationToggleAndRebuildAfterCancel() throws Exception {
		onFx(() -> {
			RobotDevicePanel panel = new RobotDevicePanel();
			AtomicBoolean moving = new AtomicBoolean();
			Runnable toggle = () -> moving.set(!moving.get());
			panel.addDevice("Controller", new WritableImage(10, 10), moving::get, toggle);
			Label mode = (Label) tile(panel, 0).getChildren().get(1);
			assertFalse(mode.isVisible());
			assertFalse(mode.isManaged());
			button(panel, 0).fire();
			assertTrue(mode.isVisible());
			assertTrue(mode.isManaged());
			button(panel, 0).fire();
			assertFalse(mode.isVisible());
			button(panel, 0).fire();
			moving.set(false);
			panel.clear();
			assertFalse(panel.isManaged());
			assertTrue(panel.getChildren().isEmpty());
			panel.addDevice("Controller", new WritableImage(10, 10), moving::get, toggle);
			assertFalse(tile(panel, 0).getChildren().get(1).isVisible());
		});
	}

	private static VBox tile(RobotDevicePanel panel, int index) {
		return (VBox) panel.getChildren().get(index);
	}

	private static Button button(RobotDevicePanel panel, int index) {
		return (Button) tile(panel, index).getChildren().get(0);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
