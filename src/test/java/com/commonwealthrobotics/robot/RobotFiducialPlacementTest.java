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
import org.mockito.InOrder;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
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
	void creationReportsCutterButKeepsBodySelectedAndRegeneratesTheCreatorOnConfirmation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(false);
			f.placement.start(f.scene);
			assertTrue(f.operations.isEmpty());
			f.drain();
			assertEquals(1, f.operations.size());
			MakeRobot creation = (MakeRobot) f.operations.get(0);
			assertEquals(Collections.singletonList(creation.getName()), creation.getNamesAddedInThisOperation());
			assertEquals(2, f.parts.size());
			assertTrue(CaDoodleFile.getByName(f.parts, creation.getName()).isHole());
			assertEquals(Collections.singletonList("body"), f.names);
			assertEquals(f.names, f.allowed);
			assertEquals(3, f.indicators.size());
			verify(f.session).selectAllFromCurrentState(Collections.singletonList("body"));
			TransformNR picked = new TransformNR(2, 3, 4, new RotationNR(17, 25, -13));
			TransformNR expected = f.base.getFiducialToGlobalTransform().inverse().times(picked);
			f.confirm.accept("body", picked);
			f.drain();
			assertEquals(1, f.operations.size());
			assertEquals(Collections.singletonList(creation), f.replayed);
			assertPose(expected, creation.getFiducialLocation());
			assertPose(picked, RobotBodyTransforms.worldFromRoot(f.base));
			assertTrue(creation.hasFiducialLocation());
			InOrder order = inOrder(f.project);
			order.verify(f.project).regenerateFrom(f.file, creation);
			order.verify(f.project).save();
		});
	}

	@Test
	void repeatingButtonUpdatesSameCreationAndDiscardsEarlierClickCallback() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			MakeRobot creation = (MakeRobot) f.timeline.get(0);
			CSG originalBody = worldBody(f);
			f.placement.start(f.scene);
			f.drain();
			BiConsumer<String, TransformNR> old = f.confirm;
			f.placement.start(f.scene);
			f.drain();
			old.accept("body", new TransformNR());
			assertTrue(f.replayed.isEmpty());
			for (TransformNR picked : Arrays.asList(new TransformNR(5, 6, 7, new RotationNR(15, -30, 42)),
					new TransformNR(-9, 2, 11, new RotationNR(-20, 17, -65)))) {
				f.confirm.accept("body", picked);
				f.drain();
				assertPose(picked, RobotBodyTransforms.worldFromRoot(f.base));
				CSG body = worldBody(f);
				assertEquals(originalBody.getMinX(), body.getMinX(), 1e-8);
				assertEquals(originalBody.getMaxX(), body.getMaxX(), 1e-8);
				assertEquals(originalBody.getMinY(), body.getMinY(), 1e-8);
				assertEquals(originalBody.getMaxY(), body.getMaxY(), 1e-8);
				assertEquals(originalBody.getMinZ(), body.getMinZ(), 1e-8);
				assertEquals(originalBody.getMaxZ(), body.getMaxZ(), 1e-8);
				assertEquals(1, f.timeline.size());
				assertTrue(f.operations.isEmpty());
				f.placement.start(f.scene);
				f.drain();
			}
			f.placement.cancel();
			assertEquals(Arrays.asList(creation, creation), f.replayed);
			verify(f.project, times(2)).save();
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
			assertTrue(f.replayed.isEmpty());
			verify(f.project, never()).save();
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

	@Test
	void replacementPreservesTheLiveGlobalBodyPoseAcrossCreatorRegeneration() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			TransformNR initial = f.base.getFiducialToGlobalTransform().copy();
			TransformNR live = new TransformNR(75, -30, 18, new RotationNR(31, -27, 16));
			RobotBodyTransforms.setPose(f.base, live);
			CSG before = CaDoodleFile.getByName(f.parts, "body")
					.transformed(com.neuronrobotics.bowlerstudio.physics.TransformFactory
							.nrToCSG(RobotBodyTransforms.worldFromRoot(f.base)));
			TransformNR picked = live.times(initial.inverse()).times(new TransformNR(1, 1, 2));
			f.placement.start(f.scene);
			f.drain();
			f.confirm.accept("body", picked);
			f.drain();
			assertPose(live, f.base.getFiducialToGlobalTransform());
			assertPose(picked, RobotBodyTransforms.worldFromRoot(f.base));
			CSG after = CaDoodleFile.getByName(f.parts, "body")
					.transformed(com.neuronrobotics.bowlerstudio.physics.TransformFactory
							.nrToCSG(RobotBodyTransforms.worldFromRoot(f.base)));
			assertEquals(before.getMinX(), after.getMinX(), 1e-8);
			assertEquals(before.getMaxX(), after.getMaxX(), 1e-8);
			assertEquals(before.getMinY(), after.getMinY(), 1e-8);
			assertEquals(before.getMaxY(), after.getMaxY(), 1e-8);
			assertEquals(before.getMinZ(), after.getMinZ(), 1e-8);
			assertEquals(before.getMaxZ(), after.getMaxZ(), 1e-8);
			verify(f.project).save();
		});
	}

	@Test
	void disabledRegenerationLeavesCreatorDataAndSaveStateUnchanged() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			MakeRobot creation = (MakeRobot) f.timeline.get(0);
			f.placement.start(f.scene);
			f.drain();
			when(f.project.isDisableRegenerate()).thenReturn(true);
			f.confirm.accept("body", new TransformNR(10, 20, 30));
			f.drain();
			assertFalse(creation.hasFiducialLocation());
			assertTrue(f.replayed.isEmpty());
			verify(f.project, never()).save();
		});
	}

	@Test
	void projectReplacementDuringRegenerationDoesNotSaveOrSelectTheNewProject() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(true);
			f.placement.start(f.scene);
			f.drain();
			when(f.project.regenerateFrom(eq(f.file), any(CaDoodleOperation.class))).thenAnswer(call -> {
				when(f.project.get()).thenReturn(mock(CaDoodleFile.class));
				return new Thread();
			});
			f.confirm.accept("body", new TransformNR(10, 20, 30));
			f.drain();
			verify(f.project, never()).save();
			verify(f.session, never()).selectAll(any(Iterable.class));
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
		final ArrayList<CaDoodleOperation> timeline = new ArrayList<>();
		final List<MakeRobot> replayed = new ArrayList<>();
		final List<CSG> parts = new ArrayList<>();
		final List<CSG> beforeCreation = Collections.singletonList(new Cube(4).toCSG().setName("body"));
		final HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
		final MobileBase base = new MobileBase();
		final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		final RobotFiducialPlacement placement;
		List<String> names = Collections.singletonList("body");
		List<String> allowed = Collections.emptyList();
		List<CSG> indicators = Collections.emptyList();
		boolean armed;
		BiConsumer<String, TransformNR> confirm = (name, pose) -> fail("Picker is not armed");
		Runnable cancelled = () -> {
		};

		Fixture(boolean existing) throws Exception {
			parts.addAll(beforeCreation);
			base.setGlobalToFiducialTransform(new TransformNR(20, -10, 7, new RotationNR(12, 33, -17)));
			base.setRobotToFiducialTransform(new TransformNR(3, 2, 1));
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			when(file.getCurrentState()).thenReturn(parts);
			when(file.getRobots()).thenReturn(robots);
			when(file.getOperations()).thenReturn(timeline);
			when(file.getCurrentIndex()).thenAnswer(call -> timeline.size());
			when(file.opToIndex(any())).thenAnswer(call -> timeline.indexOf(call.getArguments()[0]));
			when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
			when(builder.getMobileBase()).thenReturn(base);
			when(builder.build(file.getCsgDBinstance())).thenReturn(base);
			when(session.selectedSnapshot()).thenAnswer(call -> new ArrayList<>(names));
			doAnswer(call -> {
				work.addLast((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
			placement = new RobotFiducialPlacement(session, project, workplane, () -> {
			}, ignored -> RobotFiducialMarker.arrange(new Cube(2).toCSG()), this::newCreation);
			when(project.addOp(any())).thenAnswer(call -> {
				MakeRobot operation = (MakeRobot) call.getArguments()[0];
				operations.add(operation);
				placement.operationStarted();
				install(operation);
				placement.selectionChanged();
				return new Thread();
			});
			when(project.regenerateFrom(eq(file), any(CaDoodleOperation.class))).thenAnswer(call -> {
				MakeRobot creation = (MakeRobot) call.getArguments()[1];
				replayed.add(creation);
				placement.operationStarted();
				List<CSG> result = creation.process(beforeCreation);
				parts.clear();
				parts.addAll(result);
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
			if (existing)
				install(newCreation());
		}

		MakeRobot newCreation() {
			return new MakeRobot() {
				@Override
				public MobileBaseBuilder getBuilder() {
					return Fixture.this.builder;
				}

				@Override
				protected CSG createFiducial(String name, MobileBase model) {
					return RobotFiducialGeometry.capture(RobotFiducialMarker.arrange(new Cube(2).toCSG()))
							.createHole(name, getName()).setManipulator(RobotBodyTransforms.root(model))
							.setIsMotionLock(true).setIsAlwaysShow(false);
				}
			};
		}

		void install(MakeRobot creation) {
			creation.setCaDoodleFile(file);
			creation.setNames(Collections.singletonList("body"));
			timeline.add(creation);
			List<CSG> result = creation.process(beforeCreation);
			parts.clear();
			parts.addAll(result);
			robots.put(creation.getName(), builder);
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

	private static CSG worldBody(Fixture fixture) throws Exception {
		return CaDoodleFile.getByName(fixture.parts, "body")
				.transformed(com.neuronrobotics.bowlerstudio.physics.TransformFactory
						.nrToCSG(RobotBodyTransforms.worldFromRoot(fixture.base)));
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		assertEquals(0, expected.getMatrixTransform().minus(actual.getMatrixTransform()).normF(), 1e-8);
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
