package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;

import javafx.application.Platform;
import javafx.scene.shape.Cylinder;

class BezierPhysicsVisibilityTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void hidingPhysicsControlsPreservesSelectionAndSkipsAllLayoutDependencies() throws Exception {
		FutureTask<Void> action = new FutureTask<>(() -> {
			SelectionSession session = mock(SelectionSession.class);
			when(session.isPhysicsActive()).thenReturn(true);
			BezierHandleController controller = mock(BezierHandleController.class, CALLS_REAL_METHODS);
			Cylinder first = new Cylinder();
			Cylinder second = new Cylinder();
			set(controller, "session", session);
			set(controller, "selected", true);
			set(controller, "handles", new BezierControlHandle[0]);
			set(controller, "lines", new Cylinder[]{first, second});
			BezierHandleControllers controllers = new BezierHandleControllers();
			controllers.register(mock(BezierLoftOperation.class), () -> controller);
			controllers.hideEditingControls();
			verify(controller, never()).setSelected(anyBoolean());
			controller.setSelected(false);
			controller.setDisplayObject("other");
			controller.refresh();
			controllers.updateControls();
			assertTrue((Boolean) field("selected").get(controller));
			assertFalse(first.isVisible());
			assertFalse(second.isVisible());
			verify(session, never()).getMeshes();
			return null;
		});
		Platform.runLater(action);
		action.get(10, TimeUnit.SECONDS);
	}

	private static Field field(String name) throws Exception {
		Field field = BezierHandleController.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void set(BezierHandleController controller, String name, Object value) throws Exception {
		field(name).set(controller, value);
	}
}
