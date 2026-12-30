package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.google.gson.Gson;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.LimbType;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Group;
import javafx.scene.PerspectiveCamera;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.MeshView;
import javafx.stage.Stage;

@Disabled("Opens a UI window")
class RobotPlacementCancellationTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@ParameterizedTest
	@CsvSource({"limb,false,false", "limb,true,false", "controller,false,false", "controller,true,false",
			"limb,false,true", "limb,true,true", "controller,false,true", "controller,true,true"})
	void escapeCancelsActiveOrQueuedPlacementFromDrawerOrViewport(String kind, boolean cancelBeforeActivation,
			boolean fromViewport) throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> fixture.set(new Fixture(kind)));
		Fixture f = fixture.get();
		try {
			onFx(() -> {
				f.button.requestFocus();
				f.button.fire();
			});
			if (!cancelBeforeActivation) {
				f.drain();
				onFx(() -> {
					assertTrue(f.workplane.isActive());
					assertTrue(f.indicator.isVisible());
				});
			}
			onFx(() -> {
				if (fromViewport)
					f.viewport.requestFocus();
				else
					assertTrue(f.button.isFocused(), "Reproduce Escape while focus remains in the robot drawer");
				Event.fireEvent(fromViewport ? f.viewport : f.button,
						new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
			});
			f.drain();
			onFx(() -> {
				assertFalse(f.workplane.isActive(),
						"Escape must also prevent queued activation from restarting placement");
				assertEquals(SpriteDisplayMode.Default, f.mode.get());
				if (!cancelBeforeActivation)
					assertFalse(f.indicator.isVisible());
				f.workplane.doClickEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
						false, false, false, false, true, false, false, false, false, false, null));
			});
			f.drain();
			verify(f.project, never()).addOp(any(CaDoodleOperation.class));
		} finally {
			onFx(() -> {
				f.lab.onCancel();
				f.workplane.cancel();
				f.stage.close();
			});
		}
	}

	@ParameterizedTest
	@CsvSource({"limb,false", "limb,true", "controller,false", "controller,true"})
	void confirmedPlacementStillAddsOneOperationAndReleasesEscapeHandler(String kind, boolean cancelEarlierRequest)
			throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> fixture.set(new Fixture(kind)));
		Fixture f = fixture.get();
		TransformNR pose = new TransformNR(10, 20, 30);
		try {
			onFx(() -> {
				f.button.fire();
				if (cancelEarlierRequest) {
					Event.fireEvent(f.button,
							new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
					f.button.fire();
				}
			});
			f.drain();
			onFx(() -> {
				assertTrue(f.workplane.isActive());
				f.workplane.setCurrentAbsolutePose(pose);
				f.workplane.doClickEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
						false, false, false, false, true, false, false, false, false, false, null));
			});
			f.drain();
			ArgumentCaptor<CaDoodleOperation> added = ArgumentCaptor.forClass(CaDoodleOperation.class);
			verify(f.project, times(1)).addOp(added.capture());
			TransformNR actual;
			TransformNR expected;
			if ("limb".equals(kind)) {
				assertTrue(added.getValue() instanceof AddRobotLimb);
				actual = ((AddRobotLimb) added.getValue()).getLocation();
				expected = pose.times(LimbOption.LimbRotationOffset);
			} else {
				assertTrue(added.getValue() instanceof AddRobotController);
				actual = ((AddRobotController) added.getValue()).getLocation();
				expected = pose;
			}
			for (int row = 0; row < 4; row++)
				for (int col = 0; col < 4; col++)
					assertEquals(expected.getMatrixTransform().get(row, col), actual.getMatrixTransform().get(row, col),
							1e-9);
			onFx(() -> {
				assertFalse(f.workplane.isActive());
				assertFalse(f.indicator.isVisible());
				assertEquals(SpriteDisplayMode.Default, f.mode.get());
				AtomicInteger escaped = new AtomicInteger();
				f.stage.getScene().addEventHandler(KeyEvent.KEY_PRESSED, event -> escaped.incrementAndGet());
				Event.fireEvent(f.button,
						new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
				assertEquals(1, escaped.get(), "Finished placement must no longer intercept Escape");
			});
		} finally {
			onFx(() -> {
				f.lab.onCancel();
				f.workplane.cancel();
				f.stage.close();
			});
		}
	}

	@ParameterizedTest
	@CsvSource({"limb", "controller"})
	void staleClickTeardownCannotCancelTheReplacementPlacement(String kind) throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> fixture.set(new Fixture(kind)));
		Fixture f = fixture.get();
		AtomicReference<Runnable> staleClick = new AtomicReference<>();
		try {
			onFx(() -> f.button.fire());
			f.drain();
			onFx(() -> {
				f.workplane.doClickEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
						false, false, false, false, true, false, false, false, false, false, null));
				staleClick.set(f.queued.removeFirst());
				Event.fireEvent(f.button,
						new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
				f.button.fire();
			});
			f.drain();
			staleClick.get().run();
			onFx(() -> {
				assertTrue(f.workplane.isActive(),
						"A cancelled placement's queued click must not tear down its replacement");
				assertTrue(f.indicator.isVisible());
				assertEquals(SpriteDisplayMode.PLACING, f.mode.get());
			});
			verify(f.project, never()).addOp(any(CaDoodleOperation.class));
		} finally {
			onFx(() -> {
				f.lab.onCancel();
				f.workplane.cancel();
				f.stage.close();
			});
		}
	}

	@ParameterizedTest
	@CsvSource({"limb", "controller"})
	void replacedPlacementDoesNotKeepInterceptingAnotherModesKeys(String kind) throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> fixture.set(new Fixture(kind)));
		Fixture f = fixture.get();
		try {
			onFx(() -> f.button.fire());
			f.drain();
			onFx(() -> {
				f.workplane.setOnSelectEvent(() -> {
				});
				f.workplane.activate();
				f.workplane.cancel();
				AtomicInteger escaped = new AtomicInteger();
				f.stage.getScene().addEventHandler(KeyEvent.KEY_PRESSED, event -> escaped.incrementAndGet());
				Event.fireEvent(f.button,
						new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
				assertEquals(1, escaped.get());
			});
			verify(f.project, never()).addOp(any(CaDoodleOperation.class));
		} finally {
			onFx(() -> {
				f.lab.onCancel();
				f.workplane.cancel();
				f.stage.close();
			});
		}
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final ActiveProject project = mock(ActiveProject.class);
		final Deque<Runnable> queued = new ArrayDeque<>();
		final AtomicReference<SpriteDisplayMode> mode = new AtomicReference<>(SpriteDisplayMode.Default);
		final MeshView indicator = new MeshView();
		final Group viewport = new Group();
		final WorkplaneManager workplane;
		final RobotLab lab;
		final Button button;
		final Stage stage = new Stage();

		Fixture(String kind) throws Exception {
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(camera.getCamera()).thenReturn(new PerspectiveCamera());
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getOverlayPane()).thenReturn(new Pane());
			viewport.setFocusTraversable(true);
			when(engine.getRoot()).thenReturn(viewport);
			when(engine.getWorkplaneGroup()).thenReturn(mock(GridHolder.class));
			when(engine.createTexturedWorkplane(anyDouble(), anyDouble())).thenReturn(mock(GridHolder.class));
			when(session.getMeshes()).thenReturn(new HashMap<CSG, SelectionSession.MeshHolder>());
			when(session.getControls()).thenReturn(mock(ControlSprites.class));
			when(project.get()).thenReturn(mock(CaDoodleFile.class));
			when(project.addOp(any(CaDoodleOperation.class))).thenReturn(new Thread());
			doAnswer(invocation -> {
				queued.addLast((Runnable) invocation.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
			doAnswer(invocation -> {
				mode.set((SpriteDisplayMode) invocation.getArguments()[0]);
				return null;
			}).when(session).setMode(any(SpriteDisplayMode.class));
			workplane = new WorkplaneManager(project, engine, session);
			session.workplane = workplane;
			GridPane controllerGrid = new GridPane();
			GridPane limbGrid = new GridPane();
			GridPane previewGrid = new GridPane();
			VBox provided = new VBox();
			VBox consumed = new VBox();
			previewGrid.add(provided, 0, 1);
			previewGrid.add(consumed, 1, 1);
			Tab body = new Tab("Body", new VBox());
			Tab options = new Tab("Options", new VBox(controllerGrid, limbGrid, previewGrid));
			VBox scriptsContent = new VBox();
			Tab scripts = new Tab("Scripts", new ScrollPane(scriptsContent));
			Tab advanced = new Tab("Advanced", new VBox());
			TabPane tabs = new TabPane(body, options, scripts, advanced);
			lab = new RobotLab(session, project, new VBox(), new Button(), new Button(), tabs, body, options, scripts,
					scriptsContent, advanced, new GridPane(), controllerGrid, previewGrid, workplane, new VBox(),
					new GridPane(), provided, consumed, new GridPane(), new GridPane(), limbGrid, engine,
					mock(RulerManager.class), mock(ControlSprites.class));
			// Supply test options directly; skip asynchronous catalog loading.
			queued.clear();
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			ControllerFeatures capacity = new Gson().fromJson("{servoChannels:8}", ControllerFeatures.class);
			when(builder.getCapibilities()).thenAnswer(invocation -> capacity.copy());
			Field builderField = RobotLab.class.getDeclaredField("builder");
			builderField.setAccessible(true);
			builderField.set(lab, builder);
			CSG shape = mock(CSG.class);
			when(shape.newMesh()).thenReturn(indicator);
			when(shape.getColor()).thenReturn(Color.GRAY);
			GridPane grid;
			if ("limb".equals(kind)) {
				LimbOption option = mock(LimbOption.class);
				when(option.getName()).thenReturn("Servo wheel");
				when(option.getType()).thenReturn(LimbType.wheel);
				when(option.getConsumes())
						.thenReturn(new Gson().fromJson("{servoChannels:1}", ControllerFeatures.class));
				when(option.getImage()).thenReturn(new WritableImage(4, 4));
				when(option.getIndicator()).thenReturn(shape);
				Method setup = RobotLab.class.getDeclaredMethod("setupAddLimbButton", LimbOption.class, int.class,
						int.class, GridPane.class);
				setup.setAccessible(true);
				setup.invoke(lab, option, 0, 0, limbGrid);
				grid = limbGrid;
			} else {
				ControllerOption option = mock(ControllerOption.class);
				when(option.getType()).thenReturn("Micro:BIT ElecFreak");
				when(option.getProvides()).thenReturn(capacity);
				when(option.getImage()).thenReturn(new WritableImage(4, 4));
				when(option.getIndicator()).thenReturn(shape);
				Method setup = RobotLab.class.getDeclaredMethod("setupAddControllerButton", ControllerOption.class,
						int.class, int.class);
				setup.setAccessible(true);
				setup.invoke(lab, option, 0, 0);
				grid = controllerGrid;
			}
			button = (Button) ((VBox) grid.getChildren().get(0)).getChildren().get(0);
			stage.setScene(new Scene(new VBox(tabs, viewport), 600, 600));
			tabs.getSelectionModel().select(options);
			stage.show();
			stage.requestFocus();
		}

		void drain() throws Exception {
			Runnable task;
			while ((task = queued.pollFirst()) != null) {
				task.run();
				onFx(() -> {
				});
			}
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
		task.get(30, TimeUnit.SECONDS);
	}
}
