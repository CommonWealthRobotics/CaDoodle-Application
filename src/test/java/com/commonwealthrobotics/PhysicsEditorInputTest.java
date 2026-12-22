package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.EditorPanelSuppression;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import java.util.EnumSet;
import javafx.scene.shape.MeshView;

class PhysicsEditorInputTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void editingHotkeysAreIgnoredWithoutConsumingVirtualControllerInput() throws Exception {
		SelectionSession session = mock(SelectionSession.class);
		when(session.isPhysicsActive()).thenReturn(true);
		MainController controller = controller();
		set(controller, "session", session);
		for (KeyCode code : new KeyCode[]{KeyCode.A, KeyCode.DELETE, KeyCode.ESCAPE, KeyCode.UP, KeyCode.TAB}) {
			KeyEvent event = new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, true, false, false);
			controller.handleEditorKeyPressed(event);
			assertFalse(event.isConsumed());
		}
		for (String key : new String[]{"a", "l", "m", "c", "v", "x", "z"}) {
			KeyEvent event = new KeyEvent(KeyEvent.KEY_TYPED, key, "", KeyCode.UNDEFINED, false, true, false, false);
			controller.handleEditorKeyTyped(event);
			assertFalse(event.isConsumed());
		}
		verify(session, atLeastOnce()).isPhysicsActive();
		verifyNoMoreInteractions(session);
	}

	@Test
	void backgroundPressNeverInvokesCancelCallbackAndDragNeverSelects() throws Exception {
		onFx(() -> {
			SelectionSession session = mock(SelectionSession.class);
			when(session.isPhysicsActive()).thenReturn(true);
			SelectionBox box = mock(SelectionBox.class, CALLS_REAL_METHODS);
			set(box, "session", session);
			MeshView plane = new MeshView();
			box.setSelectionPlane(plane);
			Runnable cancel = mock(Runnable.class);
			box.setPressEvent(event -> cancel.run());
			MouseEvent press = new MouseEvent(MouseEvent.MOUSE_PRESSED, 10, 10, 10, 10, MouseButton.PRIMARY, 1, false,
					false, false, false, true, false, false, false, false, false, null);
			Event.fireEvent(plane, press);
			box.dragged(press);
			box.released(press);
			assertTrue(box.checkOverlap(null).isEmpty());
			verifyZeroInteractions(cancel);
			verify(session, never()).selectAll(any(Iterable.class));
			verify(session, never()).getMeshes();
			verify(session, never()).getSelectable();
		});
	}

	@Test
	void cancelItselfDoesNotQueueEditorWorkDuringPhysics() throws Exception {
		SelectionSession session = mock(SelectionSession.class);
		when(session.isPhysicsActive()).thenReturn(true);
		MainController controller = controller();
		set(controller, "session", session);
		Method cancel = MainController.class.getDeclaredMethod("cancel");
		cancel.setAccessible(true);
		cancel.invoke(controller);
		verify(session, never()).submit(any(Runnable.class));
		verify(session, never()).clearSelection();
	}

	@Test
	void editorPanelsStayVisibleAndRestoreDisabledStateWithoutSuppressingRobotLab() throws Exception {
		onFx(() -> {
			SelectionSession session = mock(SelectionSession.class);
			when(session.isPhysicsActive()).thenReturn(true);
			MainController controller = controller();
			set(controller, "session", session);
			javafx.scene.layout.GridPane toolbar = new javafx.scene.layout.GridPane();
			javafx.scene.layout.AnchorPane timeline = new javafx.scene.layout.AnchorPane();
			timeline.setVisible(false);
			timeline.setManaged(false);
			timeline.setDisable(true);
			javafx.scene.layout.AnchorPane robotLab = new javafx.scene.layout.AnchorPane();
			set(controller, "controlBar", toolbar);
			set(controller, "timelineHolder", timeline);
			set(controller, "RobotLabHolder", robotLab);
			Method update = MainController.class.getDeclaredMethod("updatePanelSuppression");
			update.setAccessible(true);
			update.invoke(controller);
			assertTrue(toolbar.isVisible());
			assertTrue(toolbar.isDisabled());
			assertTrue(robotLab.isVisible());
			assertFalse(robotLab.isDisabled());
			update.invoke(controller);
			when(session.isPhysicsActive()).thenReturn(false);
			update.invoke(controller);
			assertTrue(toolbar.isVisible());
			assertFalse(toolbar.isDisable());
			assertFalse(timeline.isVisible());
			assertFalse(timeline.isManaged());
			assertTrue(timeline.isDisable());
			assertTrue(robotLab.isVisible());
		});
	}

	private static MainController controller() throws Exception {
		MainController controller = mock(MainController.class, CALLS_REAL_METHODS);
		set(controller, "heldKeys", EnumSet.noneOf(KeyCode.class));
		set(controller, "editorPanelSuppression", new EditorPanelSuppression());
		return controller;
	}

	private static void set(Object target, String name, Object value) throws Exception {
		Class<?> type = target instanceof MainController ? MainController.class : SelectionBox.class;
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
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
