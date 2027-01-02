package com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICadoodleSaveStatusUpdate;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.scene.paint.Color;
import javafx.scene.transform.Affine;

class CalibrationStandBaseMoveTest extends JavaFxTest {
	@TempDir
	Path directory;

	@Test
	void committedBaseMovesRegenerateOnlyTheAffectedStandAndKeepPriorSnapshots() throws Exception {
		Fixture f = new Fixture(directory);
		Robot first = f.robot("first");
		Robot second = f.robot("second");
		CountingStand stand = new CountingStand(first);
		CountingStand other = new CountingStand(second);
		f.append(stand);
		f.append(other);
		List<CSG> before = f.file.getCurrentState();
		CSG old = named(before, stand.getName());
		old.setIsHide(true).setColor(Color.CORNFLOWERBLUE).setUserDefinedName("My support");
		MoveCenter move = f.move(first, new TransformNR(40, -15, 20));
		List<CSG> after = f.file.getCurrentState();
		CSG regenerated = named(after, stand.getName());
		assertEquals(2, stand.calls);
		assertEquals(1, other.calls);
		assertEquals(40, regenerated.getBounds().getCenterX(), 1e-8);
		assertEquals(40, f.file.getBounds(Collections.singletonList(regenerated)).getCenterX(), 1e-8);
		assertEquals(0, old.getBounds().getCenterX(), 1e-8);
		assertNotSame(old, regenerated);
		assertTrue(regenerated.isHide());
		assertEquals(Color.CORNFLOWERBLUE, regenerated.getColor());
		assertEquals("My support", regenerated.getUserDefinedName());
		assertEquals(0, named(after, other.getName()).getBounds().getCenterX(), 1e-8);
		int calls = stand.calls;
		f.file.regenerateFrom(move).join();
		assertEquals(calls + 1, stand.calls);
		assertEquals(40, named(f.file.getCurrentState(), stand.getName()).getBounds().getCenterX(), 1e-8);
		f.append(new MoveCenter().setNames(Arrays.asList(first.body.getName(), second.body.getName()), f.file)
				.setLocation(new TransformNR(10, 0, 0)));
		assertEquals(calls + 2, stand.calls);
		assertEquals(2, other.calls);
		assertEquals(50, named(f.file.getCurrentState(), stand.getName()).getBounds().getCenterX(), 1e-8);
		assertEquals(10, named(f.file.getCurrentState(), other.getName()).getBounds().getCenterX(), 1e-8);
		f.healthy();
	}

	@Test
	void droppingTheBaseAlsoRegeneratesItsStand() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		CountingStand stand = new CountingStand(robot);
		f.append(stand);
		f.append(new MoveCenter().setNames(Collections.singletonList(robot.body.getName()), f.file)
				.setDropMode(new TransformNR()));
		assertEquals(2, stand.calls);
		assertEquals(-55, robot.base.getFiducialToGlobalTransform().getZ(), 1e-8);
		assertEquals(5, named(f.file.getCurrentState(), stand.getName()).getBounds().getCenterZ(), 1e-8);
		f.healthy();
	}

	@Test
	void undoRedoAndTimelineJumpsRestoreStandContextWithoutRegeneration() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		CountingStand stand = new CountingStand(robot);
		f.append(stand);
		f.move(robot, new TransformNR(35, 0, 0));
		int calls = stand.calls;
		int restored = stand.restores;
		f.file.back();
		assertEquals(restored + 1, stand.restores);
		assertEquals(0, named(f.file.getCurrentState(), stand.getName()).getBounds().getCenterX(), 1e-8);
		f.file.forward();
		assertEquals(restored + 2, stand.restores);
		assertEquals(35, named(f.file.getCurrentState(), stand.getName()).getBounds().getCenterX(), 1e-8);
		f.file.moveToOpIndex(1);
		f.file.moveToOpIndex(2);
		assertEquals(restored + 4, stand.restores);
		assertEquals(calls, stand.calls);
		assertEquals(3, f.file.getOperations().size());
		f.healthy();
	}

	@Test
	void controllerGeometryMovesDoNotRegenerateStandsAndFutureStandRunsOnlyAtItsOwnStep() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		CountingStand stand = new CountingStand(robot);
		f.append(stand);
		f.append(new MoveCenter().setNames(Collections.singletonList(robot.controller.getName()), f.file)
				.setGeometryOnly().setLocation(new TransformNR(10, 0, 0)));
		assertEquals(1, stand.calls);
		assertEquals(0, robot.base.getFiducialToGlobalTransform().getX(), 0);
		MoveCenter move = f.move(robot, new TransformNR(20, 0, 0));
		CountingStand future = new CountingStand(robot);
		f.append(future);
		int calls = future.calls;
		f.file.regenerateFrom(move).join();
		assertEquals(calls + 1, future.calls);
		assertEquals(3, stand.calls);
		f.healthy();
	}

	@Test
	void repeatedMoveUsesItsExecutingOccurrenceAndDeletedSupportsStayDeleted() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		MoveCenter repeated = f.move(robot, new TransformNR(20, 0, 0));
		CountingStand stand = new CountingStand(robot);
		f.append(stand);
		f.append(repeated);
		assertEquals(2, stand.calls);
		String removed = stand.getName() + "_1";
		f.append(new RemoveOutputs(Collections.singleton(removed)));
		f.move(robot, new TransformNR(10, 0, 0));
		assertFalse(names(f.file.getCurrentState()).contains(removed));
		assertEquals(30, named(f.file.getCurrentState(), stand.getName()).getBounds().getCenterX(), 1e-8);
		f.append(new RemoveOutputs(new HashSet<>(stand.getNamesAddedInThisOperation())));
		int calls = stand.calls;
		f.move(robot, new TransformNR(10, 0, 0));
		assertEquals(calls, stand.calls);
		assertTrue(Collections.disjoint(names(f.file.getCurrentState()), stand.getOwnedOutputNames()));
		f.healthy();
	}

	@Test
	void realStandRebuildsFromMovedBodyButStaysOnGroundAndPreservesCurveEdits() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		CalibrationStand stand = new CalibrationStand().setRobotName(robot.name);
		f.append(stand);
		assertTrue(stand.getConnectionFailures().isEmpty(), stand.getConnectionFailures().toString());
		BezierLoftOperation loft = stand.getLofts().get(0);
		Vector3d offset = new Vector3d(3, 5, 7);
		loft.commitControlPoints(loft.getEditor().get().getControlOne(), point(loft.getContact2(), offset));
		TransformNR oldContact = loft.getContact2().copy();
		CSG previousGround = named(f.file.getCurrentState(), stand.getName());
		double groundHeight = previousGround.getMinZ();
		TransformNR delta = TransformFactory.csgToNR(new Transform().translate(30, -10, 20).rotZ(35));
		f.move(robot, delta);
		assertTrue(stand.getConnectionFailures().isEmpty(), stand.getConnectionFailures().toString());
		assertEquals(groundHeight, named(f.file.getCurrentState(), stand.getName()).getMinZ(), 1e-8);
		assertNotSame(previousGround, named(f.file.getCurrentState(), stand.getName()));
		assertPose(delta.times(oldContact), loft.getContact2());
		assertPoint(point(loft.getContact2(), offset), loft.getEditor().get().getControlTwo());
		loft.getEditor().get().awaitSaves();
		byte[] saved = Files.readAllBytes(loft.getFile().toPath());
		f.file.back();
		assertPose(oldContact, loft.getContact2());
		assertArrayEquals(saved, Files.readAllBytes(loft.getFile().toPath()));
		f.file.forward();
		assertPose(delta.times(oldContact), loft.getContact2());
		assertPoint(point(loft.getContact2(), offset), loft.getEditor().get().getControlTwo());
		assertArrayEquals(saved, Files.readAllBytes(loft.getFile().toPath()));
		f.healthy();
	}

	private static final class Fixture {
		final ICadoodleSaveStatusUpdate status = mock(ICadoodleSaveStatusUpdate.class);
		final CaDoodleFile file;

		Fixture(Path directory) {
			VitaminBomManager bom = mock(VitaminBomManager.class);
			File thumbnail = mock(File.class);
			when(thumbnail.exists()).thenReturn(true);
			when(thumbnail.delete()).thenReturn(true);
			file = new CaDoodleFile() {
				@Override
				public VitaminBomManager getBom() {
					return bom;
				}

				@Override
				public void updateBoM() {
				}

				@Override
				public synchronized File getTimelineImageFile(CaDoodleOperation operation) {
					return thumbnail;
				}
			};
			file.setSelf(directory.resolve("stand-move.doodle").toFile());
			file.setSaveUpdate(status);
		}

		Robot robot(String name) throws Exception {
			Robot robot = new Robot(file, name);
			append(robot);
			return robot;
		}

		void append(CaDoodleOperation operation) throws Exception {
			int index = file.getCurrentIndex();
			file.addOperation(operation).join();
			assertEquals(index + 1, file.getCurrentIndex());
			healthy();
		}

		MoveCenter move(Robot robot, TransformNR delta) throws Exception {
			MoveCenter move = new MoveCenter().setNames(Collections.singletonList(robot.body.getName()), file)
					.setLocation(delta);
			append(move);
			return move;
		}

		void healthy() {
			verify(status, never()).onFailure(any(Throwable.class));
		}
	}

	private static final class Robot extends CaDoodleOperation {
		final String name;
		final MobileBase base = new MobileBase();
		final CSG body;
		final CSG marker;
		final CSG controller;

		Robot(CaDoodleFile file, String name) {
			this.name = name;
			base.setRobotToFiducialTransform(new TransformNR(0, 0, 60, RotationNR.getRotationX(180)));
			Affine root = new Affine(1, 0, 0, 0, 0, -1, 0, 0, 0, 0, -1, 60);
			base.setRootListener(root);
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			when(builder.getMobileBase()).thenReturn(base);
			file.getRobots().put(name, builder);
			body = new Cube(40, 30, 10).toCSG().setName(name + "-body").setMobileBaseName(name).setManipulator(root);
			CSG pin = new Cylinder(3.2, 3.2, 15.2, 12).toCSG().movez(-7.6);
			marker = RobotFiducialGeometry.capture(Arrays.asList(pin, pin.movex(8), pin.movey(8)))
					.createHole(name + "-marker", name).setManipulator(root);
			controller = new Cube(1).toCSG().setName(name + "-controller").setIsHole(true).setMobileBaseName(name)
					.setManipulator(root);
		}

		@Override
		public String getType() {
			return "test robot";
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Arrays.asList(body.getName(), marker.getName(), controller.getName());
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			RobotBodyTransforms.setPose(base, new TransformNR());
			List<CSG> result = new ArrayList<>(incoming);
			result.addAll(Arrays.asList(body, marker, controller));
			return result;
		}
	}

	private static final class CountingStand extends CalibrationStand {
		final Robot robot;
		int calls;
		int restores;

		CountingStand(Robot robot) {
			this.robot = robot;
			setRobotName(robot.name);
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			calls++;
			na.clear();
			List<CSG> result = new ArrayList<>(incoming);
			for (String name : Arrays.asList(getName(), getName() + "_1")) {
				addNameInThisOperation(name);
				result.add(new Cube(1).toCSG()
						.transformed(TransformFactory.nrToCSG(RobotBodyTransforms.worldFromRoot(robot.base)))
						.setName(name));
			}
			recordGeneratedOutputs(result);
			return result;
		}

		@Override
		void restoreSnapshot(CalibrationStandSnapshot snapshot) {
			restores++;
			super.restoreSnapshot(snapshot);
		}
	}

	private static final class RemoveOutputs extends CaDoodleOperation {
		final Set<String> removed;
		RemoveOutputs(Set<String> removed) {
			this.removed = removed;
		}

		@Override
		public String getType() {
			return "test remove";
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Collections.emptyList();
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			List<CSG> result = new ArrayList<>();
			for (CSG shape : incoming)
				if (!removed.contains(shape.getName()))
					result.add(shape);
			return result;
		}
	}

	private static CSG named(List<CSG> shapes, String name) {
		return shapes.stream().filter(shape -> name.equals(shape.getName())).findFirst()
				.orElseThrow(() -> new AssertionError("Missing stand output " + name));
	}

	private static Set<String> names(List<CSG> shapes) {
		Set<String> result = new HashSet<>();
		for (CSG shape : shapes)
			result.add(shape.getName());
		return result;
	}

	private static Vector3d point(TransformNR frame, Vector3d local) {
		return local.transformed(TransformFactory.nrToCSG(frame));
	}

	private static void assertPoint(Vector3d expected, Vector3d actual) {
		assertEquals(0, expected.minus(actual).magnitude(), 1e-5);
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		assertEquals(0, expected.getMatrixTransform().minus(actual.getMatrixTransform()).normF(), 1e-5);
	}
}
