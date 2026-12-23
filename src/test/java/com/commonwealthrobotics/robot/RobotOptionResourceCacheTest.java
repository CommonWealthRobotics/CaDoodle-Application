package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.LimbType;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.TabPane;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

class RobotOptionResourceCacheTest extends JavaFxTest {
	@Test
	void selectionRestoresCachedTilesWithoutRebuildingResources() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.load();
			Node controller = f.controllers.getChildren().get(0);
			Node leg = f.legs.getChildren().get(0);
			Node arm = f.arms.getChildren().get(0);
			Node wheel = f.wheels.getChildren().get(0);
			for (int i = 0; i < 3; i++) {
				for (GridPane grid : f.grids())
					grid.getChildren().clear();
				f.load();
				assertEquals(Arrays.asList(controller), f.controllers.getChildren());
				assertEquals(Arrays.asList(leg), f.legs.getChildren());
				assertEquals(Arrays.asList(arm), f.arms.getChildren());
				assertEquals(Arrays.asList(wheel), f.wheels.getChildren());
			}
			verify(f.controller).build(f.file);
			for (LimbOption option : f.options)
				verify(option).build(f.file);
			assertEquals(4, ((ArrayList<?>) f.get("optionTiles")).size());
		});
	}

	@Test
	void failedControllerDoesNotBlockLimbsAndCanBeRetried() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			doThrow(new IllegalStateException("Unavailable controller image")).doNothing().when(f.controller)
					.build(f.file);
			f.load();
			assertTrue(f.controllers.getChildren().isEmpty());
			assertEquals(1, f.arms.getChildren().size());
			assertEquals(1, f.legs.getChildren().size());
			assertEquals(1, f.wheels.getChildren().size());
			f.load();
			assertEquals(1, f.controllers.getChildren().size());
			verify(f.controller, times(2)).build(f.file);
			for (LimbOption option : f.options)
				verify(option).build(f.file);
		});
	}

	@Test
	void physicsBeforeQueuedAttachmentRetainsResourcesUntilNextSelection() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = new Fixture();
			fixture.set(f);
			FutureTask<Void> loading = new FutureTask<>(() -> {
				f.load();
				return null;
			});
			new Thread(loading, "Option resource loading test").start();
			loading.get(10, TimeUnit.SECONDS);
			when(f.session.isPhysicsActive()).thenReturn(true);
		});
		onFx(() -> {
			Fixture f = fixture.get();
			for (GridPane grid : f.grids())
				assertTrue(grid.getChildren().isEmpty());
			when(f.session.isPhysicsActive()).thenReturn(false);
			f.load();
			for (GridPane grid : f.grids())
				assertEquals(1, grid.getChildren().size());
			verify(f.controller).build(f.file);
			for (LimbOption option : f.options)
				verify(option).build(f.file);
		});
	}

	@Test
	void failedLimbDoesNotHideOtherCategoriesAndCanLoadOnNextSelection() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			doThrow(new IllegalStateException("Unavailable limb mesh")).doNothing().when(f.options.get(0))
					.build(f.file);
			f.load();
			assertEquals(1, f.controllers.getChildren().size());
			assertEquals(1, f.legs.getChildren().size());
			assertEquals(1, f.wheels.getChildren().size());
			assertTrue(f.arms.getChildren().isEmpty());
			f.load();
			assertEquals(1, f.arms.getChildren().size());
			verify(f.options.get(0), times(2)).build(f.file);
			verify(f.options.get(1)).build(f.file);
			verify(f.options.get(2)).build(f.file);
		});
	}

	@Test
	void checkedBuildFailureIsNotPublishedAsAReadyLimb() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			doThrow(new IOException("Missing cached mesh")).doNothing().when(f.options.get(1)).build(f.file);
			f.load();
			assertTrue(f.legs.getChildren().isEmpty());
			f.load();
			assertEquals(1, f.legs.getChildren().size());
			verify(f.options.get(1), times(2)).build(f.file);
		});
	}

	@Test
	void physicsInterruptionKeepsBuiltResourcesForReselection() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			doAnswer(call -> {
				when(f.session.isPhysicsActive()).thenReturn(true);
				return null;
			}).when(f.options.get(0)).build(f.file);
			f.load();
			assertTrue(f.arms.getChildren().isEmpty());
			when(f.session.isPhysicsActive()).thenReturn(false);
			f.load();
			assertEquals(1, f.arms.getChildren().size());
			assertEquals(1, f.legs.getChildren().size());
			assertEquals(1, f.wheels.getChildren().size());
			verify(f.options.get(0)).build(f.file);
		});
	}

	private static final class Fixture {
		final RobotLab lab = mock(RobotLab.class, CALLS_REAL_METHODS);
		final SelectionSession session = mock(SelectionSession.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final ControllerOption controller = mock(ControllerOption.class);
		final ArrayList<LimbOption> options = new ArrayList<>();
		final GridPane controllers = new GridPane();
		final GridPane arms = new GridPane();
		final GridPane legs = new GridPane();
		final GridPane wheels = new GridPane();

		Fixture() throws Exception {
			ActiveProject project = mock(ActiveProject.class);
			when(project.get()).thenReturn(file);
			when(controller.getType()).thenReturn("controller");
			when(controller.getProvides()).thenReturn(new ControllerFeatures());
			when(controller.getImage()).thenReturn(new WritableImage(1, 1));
			for (LimbType type : new LimbType[]{LimbType.arm, LimbType.leg, LimbType.wheel}) {
				LimbOption option = mock(LimbOption.class);
				when(option.getName()).thenReturn(type.name());
				when(option.getType()).thenReturn(type);
				when(option.getProvides()).thenReturn(new ControllerFeatures());
				when(option.getImage()).thenReturn(new WritableImage(1, 1));
				options.add(option);
			}
			set("session", session);
			set("ap", project);
			set("controllers", new ArrayList<>(Arrays.asList(controller)));
			set("limbOptions", options);
			set("controllerGrid", controllers);
			set("armsOptionGrid", arms);
			set("legsOptionGrid", legs);
			set("wheelOptionGrid", wheels);
			set("optionTiles", new ArrayList<RobotOptionTile>());
			set("optionResources", new RobotOptionResources());
			set("optionPreview", new RobotOptionPreview(new GridPane(), new VBox(), new VBox()));
			set("robotLabTabPane", new TabPane());
		}

		GridPane[] grids() {
			return new GridPane[]{controllers, arms, legs, wheels};
		}

		void load() throws Exception {
			invoke("setupControllersPanel");
			invoke("setupLimbsPanel");
		}

		void invoke(String name) throws Exception {
			Method method = RobotLab.class.getDeclaredMethod(name);
			method.setAccessible(true);
			method.invoke(lab);
		}

		void set(String name, Object value) throws Exception {
			Field field = RobotLab.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(lab, value);
		}

		Object get(String name) throws Exception {
			Field field = RobotLab.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(lab);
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
		task.get(20, TimeUnit.SECONDS);
	}
}
