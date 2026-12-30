package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.robot.RobotLab;
import com.neuronrobotics.bowlerstudio.creature.PhysicsWidget;
import com.neuronrobotics.bowlerstudio.physics.MaterialCatalogFixture;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.PerspectiveCamera;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.MeshView;

class CaDoodleFreeBodyDisplayTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void robotLabPhysicsStepMovesTheSelectionSessionsDisplayMesh() throws Exception {
		File previousWorkspace = ScriptingEngine.getWorkspace();
		AtomicReference<RobotLab> lab = new AtomicReference<>();
		AtomicReference<Tab> advanced = new AtomicReference<>();
		AtomicReference<MeshView> display = new AtomicReference<>();
		CountDownLatch running = new CountDownLatch(1);
		CountDownLatch paused = new CountDownLatch(1);
		CountDownLatch moved = new CountDownLatch(1);
		try {
			ScriptingEngine.setWorkspace(directory.toFile());
			MaterialCatalogFixture.install();
			onFx(() -> {
				CSG ground = new Cube(100, 100, 10).toCSG().toZMax();
				CSG free = new Cube(10).toCSG().toZMin().movez(20);
				MeshView cached = free.getMesh();
				display.set(free.newMesh());
				assertNotSame(cached, display.get());
				SelectionSession session = mock(SelectionSession.class);
				HashMap<CSG, SelectionSession.MeshHolder> meshes = new HashMap<>();
				meshes.put(free, session.new MeshHolder(display.get(), free.newMesh(true), free.getBounds()));
				meshes.put(ground, session.new MeshHolder(ground.newMesh(), ground.newMesh(true), ground.getBounds()));
				when(session.getMeshes()).thenReturn(meshes);
				when(session.isRobotLabOpen()).thenReturn(true);
				when(session.getSelectedCSG(any())).thenReturn(Collections.emptyList());
				// Suppress catalog initialization; retain the real constructor and physics controls;
				doNothing().when(session).submit(any(Runnable.class));
				CaDoodleFile file = mock(CaDoodleFile.class);
				when(file.getMyProjectName()).thenReturn("Free body display");
				when(file.getCurrentState()).thenReturn(Arrays.asList(ground, free));
				when(file.getMobileBases()).thenReturn(new ArrayList<MobileBase>());
				when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
				when(file.isInitialized()).thenReturn(true);
				when(file.getSelf()).thenReturn(directory.resolve("display.doodle").toFile());
				ActiveProject project = mock(ActiveProject.class);
				when(project.get()).thenReturn(file);
				when(project.isOpen()).thenReturn(true);
				BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
				VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
				when(camera.getCamera()).thenReturn(new PerspectiveCamera());
				when(engine.getFlyingCamera()).thenReturn(camera);
				when(engine.getOverlayPane()).thenReturn(new Pane());
				Tab body = new Tab("Body", new VBox());
				Tab head = new Tab("Head", new VBox());
				VBox scriptsContent = new VBox();
				Tab scripts = new Tab("Scripts", new ScrollPane(scriptsContent));
				advanced.set(new Tab("Advanced"));
				TabPane tabs = new TabPane(body, head, scripts, advanced.get());
				lab.set(new RobotLab(session, project, new VBox(), new Button(), new Button(), tabs, body, head,
						scripts, scriptsContent, advanced.get(), new GridPane(), new GridPane(), new GridPane(),
						mock(WorkplaneManager.class), new VBox(), new GridPane(), new VBox(), new VBox(),
						new GridPane(), new GridPane(), new GridPane(), engine, mock(RulerManager.class),
						mock(ControlSprites.class)));
				verify(session).submit(any(Runnable.class));
			});
			onFx(() -> {
				Button pause = button(advanced.get().getContent(), "pause");
				pause.disabledProperty().addListener((observable, previous, disabled) -> {
					if (!disabled)
						running.countDown();
				});
				button(advanced.get().getContent(), "start").fire();
			});
			assertTrue(running.await(30, TimeUnit.SECONDS), "Native physics must enable Pause");
			onFx(() -> {
				Button step = button(advanced.get().getContent(), "step");
				step.disabledProperty().addListener((observable, previous, disabled) -> {
					if (!disabled)
						paused.countDown();
				});
				button(advanced.get().getContent(), "pause").fire();
			});
			assertTrue(paused.await(10, TimeUnit.SECONDS), "Pause completes without blocking JavaFX");
			onFx(() -> {
				Button step = button(advanced.get().getContent(), "step");
				assertFalse(step.isDisabled(), "Pause must enable a single physics step");
				double initialZ = display.get().getLocalToParentTransform().getTz();
				display.get().localToParentTransformProperty().addListener((observable, previous, next) -> {
					if (next.getTz() < initialZ)
						moved.countDown();
				});
				step.fire();
			});
			assertTrue(moved.await(10, TimeUnit.SECONDS),
					"A native physics step must lower the actual MeshHolder display, not only CSG.getMesh()");
		} finally {
			try {
				onFx(() -> {
					if (lab.get() != null) {
						PhysicsWidget widget = find(advanced.get().getContent(), PhysicsWidget.class);
						if (widget != null) {
							widget.stop();
							widget.close();
						}
						closeField(lab.get(), "physicsPanel");
						closeField(lab.get(), "controllerScript");
						closeField(lab.get(), "baseJog");
					}
				});
			} finally {
				ScriptingEngine.setWorkspace(previousWorkspace);
			}
		}
	}

	private static Button button(Node node, String action) {
		Button result = findButton(node, "physics-" + action + "-icon");
		assertNotNull(result, "Physics control: " + action);
		return result;
	}

	private static Button findButton(Node node, String iconClass) {
		if (node instanceof Button) {
			Button button = (Button) node;
			if (button.getGraphic() != null && button.getGraphic().getStyleClass().contains(iconClass))
				return button;
		}
		if (node instanceof Parent) {
			for (Node child : ((Parent) node).getChildrenUnmodifiable()) {
				Button found = findButton(child, iconClass);
				if (found != null)
					return found;
			}
		}
		return null;
	}

	private static <T> T find(Node node, Class<T> type) {
		if (type.isInstance(node))
			return type.cast(node);
		if (node instanceof Parent) {
			for (Node child : ((Parent) node).getChildrenUnmodifiable()) {
				T found = find(child, type);
				if (found != null)
					return found;
			}
		}
		return null;
	}

	private static void closeField(RobotLab lab, String name) throws Exception {
		Field field = RobotLab.class.getDeclaredField(name);
		field.setAccessible(true);
		((AutoCloseable) field.get(lab)).close();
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
