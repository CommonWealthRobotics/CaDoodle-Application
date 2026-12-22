package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.layout.Pane;

class EditorPanelSuppressionTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void repeatedSuppressionPreservesVisibilityLayoutAndOriginalDisabledStates() throws Exception {
		onFx(() -> {
			EditorPanelSuppression mode = new EditorPanelSuppression();
			Pane enabled = new Pane();
			Pane disabled = new Pane();
			disabled.setDisable(true);
			disabled.setVisible(false);
			disabled.setManaged(false);
			Pane robotControls = new Pane(new Button("Start"), new Button("Gamepad"));
			mode.setSuppressed(true, enabled, disabled, null);
			mode.setSuppressed(true, enabled, disabled);
			assertTrue(enabled.isVisible());
			assertTrue(enabled.isManaged());
			assertTrue(enabled.isDisable());
			assertFalse(disabled.isVisible());
			assertFalse(disabled.isManaged());
			assertFalse(robotControls.isDisabled());
			mode.setSuppressed(false);
			mode.setSuppressed(false);
			assertFalse(enabled.isDisable());
			assertTrue(disabled.isDisable());
			assertFalse(disabled.isVisible());
			assertFalse(disabled.isManaged());
		});
	}

	@Test
	void inheritedDisabledStateIsNotStoredAsThePanelsOwnState() throws Exception {
		onFx(() -> {
			EditorPanelSuppression mode = new EditorPanelSuppression();
			Pane panel = new Pane();
			Pane parent = new Pane(panel);
			parent.setDisable(true);
			assertTrue(panel.isDisabled());
			assertFalse(panel.isDisable());
			mode.setSuppressed(true, panel);
			mode.setSuppressed(false);
			assertFalse(panel.isDisable());
			assertTrue(panel.isDisabled());
			parent.setDisable(false);
			assertFalse(panel.isDisabled());
		});
	}

	@Test
	void descendantUpdatesAndNewSuppressionCyclesKeepTheirOwnDisabledStates() throws Exception {
		onFx(() -> {
			EditorPanelSuppression mode = new EditorPanelSuppression();
			Button child = new Button();
			Pane panel = new Pane(child);
			mode.setSuppressed(true, panel);
			assertTrue(child.isDisabled());
			assertFalse(child.isDisable());
			child.setDisable(true);
			mode.setSuppressed(false);
			assertTrue(child.isDisable());
			assertFalse(panel.isDisable());
			panel.setDisable(true);
			mode.setSuppressed(true, panel);
			mode.setSuppressed(false);
			assertTrue(panel.isDisable());
		});
	}

	@Test
	void directSceneGraphUpdatesRequireTheFxThread() {
		assertThrows(IllegalStateException.class, () -> new EditorPanelSuppression().setSuppressed(true));
	}

	@Test
	void exemptionReleasesPreviouslySuppressedAncestorsAndPreservesSiblingSuppression() throws Exception {
		onFx(() -> {
			EditorPanelSuppression mode = new EditorPanelSuppression();
			Pane cube = new Pane();
			Button editor = new Button();
			Pane navigation = new Pane(cube, editor);
			Pane overlay = new Pane(navigation);
			mode.setSuppressed(true, overlay);
			assertTrue(cube.isDisabled());
			mode.setSuppressedExcept(true, cube, overlay);
			mode.setSuppressedExcept(true, cube, overlay);
			assertFalse(overlay.isDisable());
			assertFalse(navigation.isDisable());
			assertFalse(cube.isDisabled());
			assertTrue(editor.isDisabled());
			Button faceLoadedLater = new Button();
			cube.getChildren().add(faceLoadedLater);
			assertFalse(faceLoadedLater.isDisabled());
			mode.setSuppressedExcept(false, cube, overlay);
			assertFalse(editor.isDisable());
			assertFalse(cube.isDisabled());
		});
	}

	@Test
	void exemptionRestoresOwnedDescendantFlagsWithoutEnablingPreviouslyDisabledControls() throws Exception {
		onFx(() -> {
			EditorPanelSuppression mode = new EditorPanelSuppression();
			Button face = new Button();
			Button unavailableFace = new Button();
			unavailableFace.setDisable(true);
			Pane cube = new Pane(face, unavailableFace);
			Button editor = new Button();
			Pane overlay = new Pane(cube, editor);
			mode.setSuppressed(true, face);
			mode.setSuppressedExcept(true, cube, overlay, face);
			assertFalse(face.isDisabled());
			assertTrue(unavailableFace.isDisable());
			assertTrue(editor.isDisabled());
			mode.setSuppressed(false);
			assertFalse(editor.isDisable());
			assertTrue(unavailableFace.isDisable());
		});
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
