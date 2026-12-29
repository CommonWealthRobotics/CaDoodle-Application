package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;

class RobotFiducialPlacementTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void newBodyCreatesRobotThenArmsOnlyItsSelectedObjectsAndConfirmsOnePlacement() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			f.placement.start(f.scene);
			assertTrue(f.operations.isEmpty());
			f.drain();
			assertEquals(1, f.operations.size());
			assertTrue(f.operations.get(0) instanceof MakeRobot);
			assertEquals(Collections.singletonList("body"), f.allowed);
			assertEquals(3, f.indicators.size());
			verify(f.session).selectAllFromCurrentState(Collections.singletonList("body"));
			f.confirm.accept("body", new TransformNR(2, 3, 4));
			f.drain();
			assertEquals(2, f.operations.size());
			assertTrue(f.operations.get(1) instanceof SetRobotFiducial);
		});
	}

	@Test
	void repeatingButtonUsesExistingRobotAndDiscardsEarlierClickCallback() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			f.placement.start(f.scene);
			f.drain();
			BiConsumer<String, TransformNR> old = f.confirm;
			f.placement.start(f.scene);
			f.drain();
			old.accept("body", new TransformNR());
			assertTrue(f.operations.isEmpty());
			f.confirm.accept("body", new TransformNR(5, 6, 7));
			f.drain();
			assertEquals(1, f.operations.size());
			assertTrue(f.operations.get(0) instanceof SetRobotFiducial);
		});
	}

	@Test
	void escapeCancelsQueuedPreparationAndActivePlacementWithoutDeletingCreatedRobot() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			f.placement.start(f.scene);
			f.escape();
			f.drain();
			assertTrue(f.operations.isEmpty());
			f.placement.start(f.scene);
			f.drain();
			BiConsumer<String, TransformNR> stale = f.confirm;
			f.escape();
			stale.accept("body", new TransformNR());
			f.drain();
			assertEquals(1, f.operations.size());
			assertTrue(f.operations.get(0) instanceof MakeRobot);
			assertEquals(1, f.robots.size());
		});
	}

	@Test
	void selectionChangeProjectReplacementAndOtherOperationsInvalidateQueuedPlacement() throws Exception {
		onFx(() -> {
			Fixture selection = new Fixture(true);
			selection.placement.start(selection.scene);
			selection.names = Collections.singletonList("other");
			selection.placement.selectionChanged();
			selection.drain();
			assertFalse(selection.armed);
			Fixture project = new Fixture(true);
			project.placement.start(project.scene);
			when(project.project.get()).thenReturn(mock(CaDoodleFile.class));
			project.drain();
			assertFalse(project.armed);
			Fixture operation = new Fixture(true);
			operation.placement.start(operation.scene);
			operation.placement.operationStarted();
			operation.drain();
			assertFalse(operation.armed);
		});
	}

	@Test
	void emptyAndMixedRobotSelectionsCannotCreateOrMoveAnUnintendedRobot() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			f.names = Collections.emptyList();
			f.placement.start(f.scene);
			f.drain();
			assertFalse(f.armed);
			f.names = Arrays.asList("body", "other");
			f.parts.add(new Cube(2).toCSG().setName("other"));
			f.placement.start(f.scene);
			f.drain();
			assertTrue(f.operations.isEmpty());
			assertFalse(f.armed);
		});
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final ActiveProject project = mock(ActiveProject.class);
		final WorkplaneManager workplane = mock(WorkplaneManager.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final Scene scene = new Scene(new VBox());
		final Deque<Runnable> work = new ArrayDeque<>();
		final List<CaDoodleOperation> operations = new ArrayList<>();
		final List<CSG> parts = new ArrayList<>();
		final HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		final RobotFiducialPlacement placement;
		List<String> names = Collections.singletonList("body");
		List<String> allowed = Collections.emptyList();
		List<CSG> indicators = Collections.emptyList();
		boolean armed;
		BiConsumer<String, TransformNR> confirm = (name, pose) -> fail("Picker is not armed");
		Runnable cancelled = () -> {
		};

		Fixture(boolean existing) {
			CSG body = new Cube(4).toCSG().setName("body");
			parts.add(body);
			if (existing) {
				body.setMobileBaseName("robot");
				robots.put("robot", mock(MobileBaseBuilder.class));
			}
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			when(file.getCurrentState()).thenReturn(parts);
			when(file.getRobots()).thenReturn(robots);
			when(session.selectedSnapshot()).thenAnswer(call -> new ArrayList<>(names));
			doAnswer(call -> {
				work.addLast((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
			placement = new RobotFiducialPlacement(session, project, workplane, () -> {
			}, ignored -> RobotFiducialMarker.arrange(new Cube(2).toCSG()));
			when(project.addOp(any())).thenAnswer(call -> {
				CaDoodleOperation operation = (CaDoodleOperation) call.getArguments()[0];
				operations.add(operation);
				placement.operationStarted();
				if (operation instanceof MakeRobot) {
					String name = ((MakeRobot) operation).getName();
					robots.put(name, mock(MobileBaseBuilder.class));
					body.setMobileBaseName(name);
				}
				return new Thread();
			});
			doAnswer(call -> {
				allowed = new ArrayList<>((java.util.Collection<String>) call.getArguments()[0]);
				indicators = (List<CSG>) call.getArguments()[1];
				confirm = (BiConsumer<String, TransformNR>) call.getArguments()[2];
				cancelled = (Runnable) call.getArguments()[3];
				armed = true;
				return null;
			}).when(workplane).pickObjectContact(anyCollection(), anyList(), any(), any());
			doAnswer(call -> {
				if (armed) {
					armed = false;
					cancelled.run();
				}
				return null;
			}).when(workplane).cancel();
		}

		void drain() {
			while (!work.isEmpty())
				work.removeFirst().run();
		}

		void escape() {
			Event.fireEvent(scene,
					new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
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
