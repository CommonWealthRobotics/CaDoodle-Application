package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.EditorPanelSuppression;
import com.commonwealthrobotics.controls.SelectionSession;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Accordion;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

class MainControllerSuppressionTest {
	private final List<Fixture> fixtures = new ArrayList<>();

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@AfterEach
	void releaseMode() throws Exception {
		onFx(() -> {
			MainController.setSuppressionMode(false);
			for (Fixture fixture : fixtures) {
				fixture.controller.unregisterPanelSuppression();
				fixture.stage.close();
			}
		});
	}

	@Test
	void requestBeforeRegistrationAppliesToPanelsWithoutHidingButtonsOrRobotControls() throws Exception {
		onFx(() -> {
			MainController.setSuppressionMode(true);
			assertTrue(MainController.isSuppressionMode());
			Fixture f = fixture();
			assertFalse(f.toolbar.isDisable());
			f.controller.registerPanelSuppression();
			for (Node panel : f.panels) {
				assertTrue(panel.isDisable());
				assertTrue(panel.isVisible());
				assertTrue(panel.isManaged());
			}
			assertFalse(f.physicsButton.isDisabled());
			assertFalse(f.gamepadButton.isDisabled());
			MainController.setSuppressionMode(false);
			assertFalse(MainController.isSuppressionMode());
			for (Node panel : f.panels)
				assertFalse(panel.isDisable());
			verify(f.session, never()).clearSelection();
			verify(f.session, never()).setPhysicsActive(anyBoolean());
		});
	}

	@Test
	void externalAndPhysicsRequestsCannotReleaseEachOther() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.timeline.setDisable(true);
			f.controller.registerPanelSuppression();
			f.physics.set(true);
			f.controller.updatePanelSuppression();
			MainController.setSuppressionMode(false);
			assertTrue(f.toolbar.isDisable());
			assertTrue(MainController.isSuppressionMode());
			MainController.setSuppressionMode(true);
			f.physics.set(false);
			f.controller.updatePanelSuppression();
			assertTrue(f.toolbar.isDisable());
			assertTrue(MainController.isSuppressionMode());
			MainController.setSuppressionMode(false);
			assertFalse(f.toolbar.isDisable());
			assertTrue(f.timeline.isDisable());
			assertFalse(f.physicsButton.isDisabled());
		});
	}

	@Test
	void enteringLockoutCollapsesEveryContextSectionIncludingNestedAndDetachedPanes() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			TitledPane nestedFirst = new TitledPane("Nested one", new GridPane());
			TitledPane nestedSecond = new TitledPane("Nested two", new GridPane());
			Accordion nested = new Accordion(nestedFirst, nestedSecond);
			nested.setExpandedPane(nestedFirst);
			nestedSecond.setExpanded(true);
			TitledPane shape = new TitledPane("Shape", new ScrollPane(nested));
			TitledPane material = new TitledPane("Material", new GridPane());
			Accordion context = new Accordion(shape);
			context.setExpandedPane(shape);
			material.setExpanded(true);
			f.set("shapeConfigurationBox", context);
			f.set("shapeConfiguration", shape);
			f.set("materialPanel", material);
			f.controller.registerPanelSuppression();
			MainController.setSuppressionMode(true);
			assertNull(context.getExpandedPane());
			assertNull(nested.getExpandedPane());
			for (TitledPane pane : new TitledPane[]{shape, material, nestedFirst, nestedSecond})
				assertFalse(pane.isExpanded());
			assertTrue(context.isVisible());
			assertFalse(f.physicsButton.isDisabled());
			MainController.setSuppressionMode(false);
			assertFalse(shape.isExpanded());
			assertFalse(material.isExpanded());
			context.setExpandedPane(shape);
			f.physics.set(true);
			f.controller.updatePanelSuppression();
			assertNull(context.getExpandedPane());
			assertFalse(shape.isExpanded());
			f.physics.set(false);
			f.controller.updatePanelSuppression();
			material.setExpanded(true);
			try (MainController.SuppressionLease operation = MainController.acquireSuppression()) {
				assertFalse(material.isExpanded());
			}
		});
	}

	@Test
	void operationLeasesReleaseOnlyTheirOwnRequests() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.controller.registerPanelSuppression();
			try (MainController.SuppressionLease first = MainController.acquireSuppression();
					MainController.SuppressionLease second = MainController.acquireSuppression()) {
				assertTrue(f.toolbar.isDisabled());
				first.close();
				first.close();
				assertTrue(MainController.isSuppressionMode());
				assertTrue(f.toolbar.isDisabled());
				MainController.setSuppressionMode(true);
				second.close();
				assertTrue(f.toolbar.isDisabled());
				MainController.setSuppressionMode(false);
				assertFalse(f.toolbar.isDisabled());
			}
			f.physics.set(true);
			f.controller.updatePanelSuppression();
			try (MainController.SuppressionLease operation = MainController.acquireSuppression()) {
				assertTrue(f.toolbar.isDisabled());
			}
			assertTrue(f.toolbar.isDisabled());
			assertTrue(MainController.isSuppressionMode());
			f.physics.set(false);
			f.controller.updatePanelSuppression();
			assertFalse(f.toolbar.isDisabled());
		});
	}

	@Test
	void operationReceivedBeforeWindowRegistrationStillLocksTheEditor() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			try (MainController.SuppressionLease operation = MainController.acquireSuppression()) {
				assertTrue(MainController.isSuppressionMode());
				f.controller.registerPanelSuppression();
				assertTrue(f.toolbar.isDisabled());
			}
			assertFalse(MainController.isSuppressionMode());
			assertFalse(f.toolbar.isDisabled());
		});
	}

	@Test
	void nestedNavigationCubeRemainsInteractiveWhileNeighboringEditorsAreSuppressed() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			GridPane overlay = (GridPane) f.panels.get(1);
			GridPane navigation = new GridPane();
			Button face = new Button("Front");
			AnchorPane cube = new AnchorPane(face);
			Button neighboringEditor = new Button("Edit");
			Button alreadyDisabled = new Button("Unavailable");
			alreadyDisabled.setDisable(true);
			navigation.getChildren().addAll(cube, neighboringEditor, alreadyDisabled);
			overlay.getChildren().add(navigation);
			f.set("viewControlCubeHolder", cube);
			java.util.concurrent.atomic.AtomicInteger clicks = new java.util.concurrent.atomic.AtomicInteger();
			face.setOnAction(event -> clicks.incrementAndGet());
			f.controller.registerPanelSuppression();
			MainController.setSuppressionMode(true);
			assertFalse(cube.isDisabled());
			assertFalse(face.isDisabled());
			assertTrue(neighboringEditor.isDisabled());
			assertTrue(f.toolbar.isDisabled());
			face.fire();
			assertEquals(1, clicks.get());
			MainController.setSuppressionMode(false);
			f.physics.set(true);
			f.controller.updatePanelSuppression();
			assertFalse(face.isDisabled());
			assertTrue(neighboringEditor.isDisabled());
			face.fire();
			assertEquals(2, clicks.get());
			f.physics.set(false);
			f.controller.updatePanelSuppression();
			assertFalse(neighboringEditor.isDisable());
			assertTrue(alreadyDisabled.isDisable());
		});
	}

	@Test
	void backgroundRequestReturnsWhileFxIsBusyAndChangesPropertiesOnlyOnFx() throws Exception {
		AtomicReference<Fixture> result = new AtomicReference<>();
		AtomicBoolean appliedOnFx = new AtomicBoolean();
		onFx(() -> {
			Fixture f = fixture();
			result.set(f);
			f.controller.registerPanelSuppression();
			f.toolbar.disableProperty()
					.addListener((observable, before, after) -> appliedOnFx.set(Platform.isFxApplicationThread()));
		});
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Platform.runLater(() -> {
			entered.countDown();
			try {
				release.await();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
		});
		assertTrue(entered.await(10, TimeUnit.SECONDS));
		FutureTask<Void> request = new FutureTask<>(() -> MainController.setSuppressionMode(true), null);
		Thread worker = new Thread(request, "panel-suppression-test");
		worker.setDaemon(true);
		try {
			worker.start();
			request.get(2, TimeUnit.SECONDS);
			assertTrue(MainController.isSuppressionMode());
		} finally {
			release.countDown();
		}
		onFx(() -> {
			assertTrue(result.get().toolbar.isDisable());
			assertTrue(appliedOnFx.get());
		});
		MainController.setSuppressionMode(false);
		onFx(() -> assertFalse(result.get().toolbar.isDisable()));
	}

	@Test
	void hidingAnOldWindowDoesNotUnregisterTheCurrentMainWindow() throws Exception {
		onFx(() -> {
			Fixture old = fixture();
			old.controller.registerPanelSuppression();
			Event.fireEvent(old.stage, new WindowEvent(old.stage, WindowEvent.WINDOW_HIDDEN));
			MainController.setSuppressionMode(true);
			assertFalse(old.toolbar.isDisable());
			Fixture current = fixture();
			current.controller.registerPanelSuppression();
			assertTrue(current.toolbar.isDisable());
			Event.fireEvent(old.stage, new WindowEvent(old.stage, WindowEvent.WINDOW_HIDDEN));
			MainController.setSuppressionMode(false);
			assertFalse(current.toolbar.isDisable());
		});
	}

	private Fixture fixture() throws Exception {
		Fixture fixture = new Fixture();
		fixtures.add(fixture);
		return fixture;
	}

	private static final class Fixture {
		final MainController controller = mock(MainController.class, CALLS_REAL_METHODS);
		final SelectionSession session = mock(SelectionSession.class);
		final AtomicBoolean physics = new AtomicBoolean();
		final Stage stage = new Stage();
		final GridPane toolbar = new GridPane();
		final AnchorPane timeline = new AnchorPane();
		final Button physicsButton = new Button("Start");
		final Button gamepadButton = new Button("Gamepad");
		final List<Node> panels;

		Fixture() throws Exception {
			GridPane buttons = new GridPane();
			AnchorPane drawer = new AnchorPane();
			AnchorPane tree = new AnchorPane();
			AnchorPane advanced = new AnchorPane();
			TextField title = new TextField();
			Button newFile = new Button();
			AnchorPane robotLab = new AnchorPane(physicsButton, gamepadButton);
			panels = Arrays.asList(toolbar, buttons, drawer, timeline, tree, advanced, title, newFile);
			set("session", session);
			set("heldKeys", EnumSet.noneOf(KeyCode.class));
			set("newStage", stage);
			set("editorPanelSuppression", new EditorPanelSuppression());
			set("controlBar", toolbar);
			set("buttonGrid", buttons);
			set("drawerArea", drawer);
			set("timelineHolder", timeline);
			set("componentTreeHolder", tree);
			set("AdvancedBooleanOpsMenuHolder", advanced);
			set("fileNameBox", title);
			set("newDoodle", newFile);
			set("RobotLabHolder", robotLab);
			when(session.isPhysicsActive()).thenAnswer(call -> physics.get());
		}

		private void set(String name, Object value) throws Exception {
			Field field = MainController.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(controller, value);
		}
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
		task.get(10, TimeUnit.SECONDS);
	}
}
