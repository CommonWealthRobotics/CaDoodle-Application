package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WalkingSpeedControlTest {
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

	private static ResourceBundle resources(Locale locale) {
		return new ListResourceBundle() {
			@Override
			public Locale getLocale() {
				return locale;
			}

			@Override
			protected Object[][] getContents() {
				return new Object[][]{{"robot.controller.speed.label", "Walking speed (m/s)"},
						{"robot.controller.speed.invalid", "localized invalid"},
						{"robot.controller.speed.unsupported", "localized unsupported"}};
			}
		};
	}

	private static TextField input(WalkingSpeedControl control) {
		return (TextField) control.lookup("#walkingSpeedInput");
	}

	private static Label feedback(WalkingSpeedControl control) {
		return (Label) control.lookup("#walkingSpeedFeedback");
	}

	private static void enter(WalkingSpeedControl control, String text) {
		input(control).setText(text);
		input(control).fireEvent(new ActionEvent());
	}

	@Test
	void startsUnsupportedAndCannotCommitUntilEnabled() throws Exception {
		onFx(() -> {
			List<Double> writes = new ArrayList<>();
			WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.US), 0.1, writes::add);
			assertTrue(input(control).isDisabled());
			assertEquals("localized unsupported", feedback(control).getText());
			enter(control, "0.5");
			assertTrue(writes.isEmpty());
			assertEquals(0.1, control.getWalkingSpeedMetersPerSecond());
			control.setSupported(true);
			assertFalse(input(control).isDisabled());
			assertFalse(feedback(control).isVisible());
			assertEquals("0.1", input(control).getText());
		});
	}

	@Test
	void enterCommitsLocalizedDecimalAndNotifiesOnceAfterSave() throws Exception {
		onFx(() -> {
			for (Locale locale : Arrays.asList(Locale.US, Locale.GERMANY)) {
				List<String> events = new ArrayList<>();
				WalkingSpeedControl control = new WalkingSpeedControl(resources(locale), 0.1,
						speed -> events.add("save:" + speed));
				control.setSpeedListener(speed -> {
					assertEquals(speed, control.getWalkingSpeedMetersPerSecond());
					events.add("running:" + speed);
				});
				control.setSupported(true);
				String text = locale.equals(Locale.GERMANY) ? "0,25" : "0.25";
				input(control).setText(text);
				assertTrue(events.isEmpty());
				enter(control, text);
				enter(control, text);
				assertEquals(Arrays.asList("save:0.25", "running:0.25"), events);
				assertFalse(feedback(control).isVisible());
			}
		});
	}

	@Test
	void repeatedSupportedNotificationPreservesAnUncommittedDraft() throws Exception {
		onFx(() -> {
			List<Double> writes = new ArrayList<>();
			WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.US), .1, writes::add);
			control.setSupported(true);
			input(control).setText("0.");
			control.setSupported(true);
			assertEquals("0.", input(control).getText());
			assertTrue(writes.isEmpty());
		});
	}

	@Test
	void profileDetachingDuringCommitKeepsItsUnsupportedExplanation() throws Exception {
		onFx(() -> {
			WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.US), .1, speed -> {
			});
			control.setSupported(true);
			control.setSpeedListener(speed -> control.setSupported(false));
			enter(control, "0.2");
			assertTrue(input(control).isDisabled());
			assertTrue(feedback(control).isVisible());
			assertEquals("localized unsupported", feedback(control).getText());
		});
	}

	@Test
	void invalidAndIncompleteEditsPreserveLastValidValueAndShowLocalizedFeedback() throws Exception {
		onFx(() -> {
			List<Double> writes = new ArrayList<>();
			List<Double> running = new ArrayList<>();
			WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.US), 0.1, writes::add);
			control.setSpeedListener(running::add);
			control.setSupported(true);
			enter(control, "0.25");
			for (String text : new String[]{"", " ", "-", ".", "0", "-0", "-1", "NaN", "Infinity", "∞", "1e999",
					"0.5oops", "1,000", "0,5"}) {
				enter(control, text);
				assertEquals(0.25, control.getWalkingSpeedMetersPerSecond(), text);
				assertEquals(Arrays.asList(0.25), writes, text);
				assertEquals(Arrays.asList(0.25), running, text);
				assertTrue(feedback(control).isVisible(), text);
				assertEquals("localized invalid", feedback(control).getText());
			}
			enter(control, "0.75");
			assertEquals(Arrays.asList(0.25, 0.75), writes);
			assertFalse(feedback(control).isVisible());
			control.setSupported(false);
			enter(control, "1");
			assertEquals(0.75, control.getWalkingSpeedMetersPerSecond());
			control.setSupported(true);
			assertEquals("0.75", input(control).getText());
		});
	}

	@Test
	void germanParserRejectsGroupingAndTrailingCharacters() throws Exception {
		onFx(() -> {
			List<Double> writes = new ArrayList<>();
			WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.GERMANY), 0.1, writes::add);
			control.setSupported(true);
			for (String text : new String[]{"1.000", "0.25", "0,25m/s", ","}) {
				enter(control, text);
				assertTrue(writes.isEmpty(), text);
				assertEquals(0.1, control.getWalkingSpeedMetersPerSecond());
			}
		});
	}

	@Disabled("Opens a UI window")
	@Test
	void focusLossCommitsValidEditAndPreservesValueForInvalidEdit() throws Exception {
		onFx(() -> {
			List<Double> writes = new ArrayList<>();
			WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.US), 0.1, writes::add);
			control.setSupported(true);
			Button other = new Button("Other");
			Stage stage = new Stage();
			stage.setScene(new Scene(new VBox(control, other)));
			try {
				stage.show();
				input(control).requestFocus();
				assertTrue(input(control).isFocused());
				input(control).setText("0.4");
				other.requestFocus();
				assertEquals(Arrays.asList(0.4), writes);
				input(control).requestFocus();
				input(control).setText("-");
				other.requestFocus();
				assertEquals(Arrays.asList(0.4), writes);
				assertEquals(0.4, control.getWalkingSpeedMetersPerSecond());
				assertTrue(feedback(control).isVisible());
			} finally {
				stage.close();
			}
		});
	}

	@Test
	void formattingPreservesFinitePositiveExtremesOnCommit() throws Exception {
		onFx(() -> {
			for (double value : new double[]{Double.MIN_VALUE, Double.MAX_VALUE}) {
				List<Double> writes = new ArrayList<>();
				WalkingSpeedControl control = new WalkingSpeedControl(resources(Locale.US), value, writes::add);
				control.setSupported(true);
				input(control).fireEvent(new ActionEvent());
				assertEquals(value, control.getWalkingSpeedMetersPerSecond());
				assertTrue(writes.isEmpty());
				assertFalse(feedback(control).isVisible());
			}
		});
	}
}
