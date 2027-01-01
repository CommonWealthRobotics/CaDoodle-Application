package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Window;

class PhysicsCameraInputTest extends JavaFxTest {
	@Test
	void heldKeysAreTimeBasedAndAutoRepeatDoesNotMultiplySpeed() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			try {
				f.key(KeyCode.UP, true);
				f.key(KeyCode.UP, true);
				f.key(KeyCode.LEFT, true);
				f.input.pulse(0);
				f.input.pulse(250_000_000L);
				f.input.pulse(1_000_000_000L);
				assertEquals(300, f.zoom, 1e-8);
				assertEquals(-60, f.orbit, 1e-8);
				f.key(KeyCode.UP, false);
				f.key(KeyCode.LEFT, false);
				f.input.pulse(2_000_000_000L);
				assertEquals(300, f.zoom, 1e-8);
				assertEquals(-60, f.orbit, 1e-8);
			} finally {
				f.input.stop();
			}
		});
	}

	@Test
	void oppositeKeysAndIndependentControllerHoldsCancel() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			try {
				f.key(KeyCode.UP, true);
				f.key(KeyCode.DOWN, true);
				f.key(KeyCode.LEFT, true);
				f.key(KeyCode.RIGHT, true);
				f.input.pulse(0);
				f.input.pulse(1_000_000_000L);
				assertEquals(0, f.zoom);
				assertEquals(0, f.orbit);
				f.key(KeyCode.DOWN, false);
				f.key(KeyCode.RIGHT, false);
				assertTrue(f.input.onControllerEvent("arrow-up-down", 1));
				assertTrue(f.input.onControllerEvent("arrow-left-right", 1));
				f.input.pulse(2_000_000_000L);
				assertEquals(0, f.zoom);
				assertEquals(0, f.orbit);
				f.input.onControllerEvent("arrow-up-down", 0);
				f.input.onControllerEvent("arrow-left-right", 0);
				f.input.pulse(3_000_000_000L);
				assertEquals(300, f.zoom);
				assertEquals(-60, f.orbit);
			} finally {
				f.input.stop();
			}
		});
	}

	@Test
	void controllerAxesPreserveSignMagnitudeAndRejectUnrelatedOrInvalidValues() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			try {
				assertFalse(f.input.onControllerEvent("other", 1));
				assertFalse(f.input.onControllerEvent(null, 1));
				assertFalse(f.input.onControllerEvent("arrow-up-down", Float.NaN));
				assertFalse(f.input.onControllerEvent("arrow-left-right", Float.POSITIVE_INFINITY));
				f.input.onControllerEvent("arrow-up-down", -0.5f);
				f.input.onControllerEvent("arrow-left-right", -1);
				f.input.pulse(0);
				f.input.pulse(1_000_000_000L);
				assertEquals(150, f.zoom);
				assertEquals(-60, f.orbit);
				f.input.onControllerEvent("arrow-up-down", 2);
				f.input.onControllerEvent("arrow-left-right", 2);
				f.input.pulse(2_000_000_000L);
				assertEquals(-150, f.zoom);
				assertEquals(0, f.orbit);
			} finally {
				f.input.stop();
			}
		});
	}

	@Test
	void textEntryModifiersAndUnrelatedKeysAreNotIntercepted() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			try {
				for (int modifier = 0; modifier < 4; modifier++) {
					KeyEvent event = new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.UP, modifier == 0,
							modifier == 1, modifier == 2, modifier == 3);
					assertFalse(f.fire(event));
				}
				assertFalse(f.fire(key(KeyCode.A, true)));
				TextField field = new TextField();
				TextArea area = new TextArea();
				f.root.getChildren().addAll(field, area);
				int[] reachedEditor = {0};
				field.addEventFilter(KeyEvent.KEY_PRESSED, event -> reachedEditor[0]++);
				area.addEventFilter(KeyEvent.KEY_PRESSED, event -> reachedEditor[0]++);
				Event.fireEvent(field, key(KeyCode.UP, true));
				Event.fireEvent(area, key(KeyCode.DOWN, true));
				assertEquals(2, reachedEditor[0]);
				f.input.pulse(0);
				f.input.pulse(1_000_000_000L);
				assertEquals(0, f.zoom);
				f.root.setFocusTraversable(true);
				f.root.requestFocus();
				assertSame(f.root, f.scene.getFocusOwner());
				f.key(KeyCode.UP, true);
				assertFalse(f.fire(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", KeyCode.UP, true, false, false, false)));
				f.input.pulse(2_000_000_000L);
				assertEquals(0, f.zoom);
			} finally {
				f.input.stop();
			}
		});
	}

	@Test
	void stopAndSceneReplacementRemoveFiltersAndClearBothSources() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			try {
				f.key(KeyCode.DOWN, true);
				f.input.onControllerEvent("arrow-left-right", 1);
				f.input.start(new Scene(new Group()));
				assertFalse(f.fire(key(KeyCode.UP, true)));
				f.input.pulse(0);
				f.input.pulse(1_000_000_000L);
				assertEquals(0, f.zoom);
				assertEquals(0, f.orbit);
				f.input.stop();
				f.input.stop();
				assertFalse(f.input.onControllerEvent("arrow-up-down", -1));
				f.input.start(f.scene);
				f.input.pulse(2_000_000_000L);
				f.input.pulse(3_000_000_000L);
				assertEquals(0, f.zoom);
				f.key(KeyCode.RIGHT, true);
				f.input.start(f.scene);
				f.input.pulse(4_000_000_000L);
				assertEquals(60, f.orbit);
			} finally {
				f.input.stop();
			}
		});
	}

	@Test
	void losingWindowFocusOrDetachingClearsHolds() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			TestWindow window = new TestWindow();
			try {
				window.attach(f.scene);
				window.focus(true);
				f.key(KeyCode.UP, true);
				f.input.onControllerEvent("arrow-left-right", 1);
				window.focus(false);
				assertFalse(f.fire(key(KeyCode.UP, true)));
				assertFalse(f.input.onControllerEvent("arrow-up-down", -1));
				window.focus(true);
				f.input.pulse(0);
				f.input.pulse(1_000_000_000L);
				assertEquals(0, f.zoom);
				assertEquals(0, f.orbit);
				f.key(KeyCode.UP, true);
				f.input.onControllerEvent("arrow-left-right", 1);
				window.attach(null);
				f.input.pulse(2_000_000_000L);
				f.input.pulse(3_000_000_000L);
				assertEquals(0, f.zoom);
				assertEquals(0, f.orbit);
			} finally {
				f.input.stop();
				window.attach(null);
			}
		});
	}

	private static KeyEvent key(KeyCode code, boolean pressed) {
		return new KeyEvent(pressed ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, "", "", code, false, false, false,
				false);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static final class TestWindow extends Window {
		void attach(Scene scene) {
			setScene(scene);
		}

		void focus(boolean focused) {
			com.sun.javafx.stage.WindowHelper.setFocused(this, focused);
		}
	}

	private static final class Fixture {
		final Group root = new Group();
		final Scene scene = new Scene(root);
		double zoom;
		double orbit;
		final PhysicsCameraInput input = new PhysicsCameraInput(value -> zoom += value, value -> orbit += value);

		Fixture() {
			input.start(scene);
		}

		void key(KeyCode code, boolean pressed) {
			assertTrue(fire(PhysicsCameraInputTest.key(code, pressed)));
		}

		boolean fire(KeyEvent event) {
			boolean[] reached = {false};
			javafx.event.EventHandler<KeyEvent> listener = ignored -> reached[0] = true;
			root.addEventFilter(event.getEventType(), listener);
			Event.fireEvent(root, event);
			root.removeEventFilter(event.getEventType(), listener);
			return !reached[0];
		}
	}
}
