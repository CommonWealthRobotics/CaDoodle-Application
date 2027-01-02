package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;

class RobotBodyMovePreviewTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void previewsMoveTheLiveBaseAndUnselectedControllerWithoutAccumulation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			TransformNR start = f.base.getFiducialToGlobalTransform().copy();
			TransformNR local = f.base.getRobotToFiducialTransform().copy();
			MeshView bodyMesh = f.body.newMesh();
			MeshView controllerMesh = f.controller.newMesh();
			Point3D initialBody = bodyMesh.localToParent(0, 0, 0);
			Point3D initialController = controllerMesh.localToParent(0, 0, 0);
			Object root = f.body.getManipulator();
			f.preview.select(f.file, Collections.singletonList("body"));
			assertTrue(f.preview.handles(f.body));
			assertTrue(f.preview.handles(f.controller));
			for (double x : new double[]{5, 12, -3}) {
				TransformNR delta = new TransformNR(x, 4, -2, new RotationNR(0, 20, 0));
				f.preview.apply(delta);
				assertPose(delta.times(start), f.base.getFiducialToGlobalTransform());
				assertPose(local, f.base.getRobotToFiducialTransform());
				assertPoint(delta, initialBody, bodyMesh.localToParent(0, 0, 0));
				assertPoint(delta, initialController, controllerMesh.localToParent(0, 0, 0));
				assertSame(root, f.base.getRootListener());
			}
			f.preview.clear();
			assertPose(start, f.base.getFiducialToGlobalTransform());
			assertEquals(initialBody, bodyMesh.localToParent(0, 0, 0));
			assertEquals(initialController, controllerMesh.localToParent(0, 0, 0));
		});
	}

	@Test
	void restoreBeforeHistoryCommitAppliesWorldDeltaExactlyOnce() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			List<String> names = Arrays.asList("body", "controller");
			TransformNR start = f.base.getFiducialToGlobalTransform().copy();
			TransformNR workplane = new TransformNR(50, -20, 7, new RotationNR(10, 40, -15));
			TransformNR delta = workplane.times(new TransformNR(7, -3, 11)).times(workplane.inverse());
			f.preview.select(f.file, names);
			f.preview.apply(delta);
			TransformNR previewPose = f.base.getFiducialToGlobalTransform().copy();
			f.preview.clear();
			assertPose(start, f.base.getFiducialToGlobalTransform());
			MoveCenter move = new MoveCenter().setLocation(delta).setNames(names, f.file);
			move.setCaDoodleFile(f.file);
			move.process(f.state);
			assertPose(previewPose, f.base.getFiducialToGlobalTransform());
			move.undo();
			assertPose(start, f.base.getFiducialToGlobalTransform());
			move.redo();
			assertPose(previewPose, f.base.getFiducialToGlobalTransform());
		});
	}

	@Test
	void movingOnlyTheControllerMovesItsBaseWithoutBakingGeometry() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			assertRootMove(f, f.controller);
		});
	}

	@Test
	void rootManipulatorDeterminesOwnershipWithoutRobotMetadata() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			CSG selected = new Cube(2).toCSG().setName("root-only");
			selected.setManipulator(RobotBodyTransforms.root(f.base));
			f.state.add(selected);
			assertRootMove(f, selected);
		});
	}

	@Test
	void rootManipulatorOverridesStaleRobotAndLimbMetadata() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			MobileBase other = new MobileBase();
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			when(builder.getMobileBase()).thenReturn(other);
			f.file.getRobots().put("other", builder);
			CSG selected = new Cube(2).toCSG().setName("stale-metadata");
			selected.setManipulator(RobotBodyTransforms.root(f.base));
			selected.setMobileBaseName("other");
			selected.setLimbName("old-leg");
			f.state.add(selected);
			TransformNR otherStart = other.getFiducialToGlobalTransform().copy();
			assertRootMove(f, selected);
			assertPose(otherStart, other.getFiducialToGlobalTransform());
		});
	}

	private static void assertRootMove(Fixture f, CSG selected) throws Exception {
		List<String> names = Collections.singletonList(selected.getName());
		TransformNR start = f.base.getFiducialToGlobalTransform().copy();
		TransformNR delta = new TransformNR(7, -3, 11, new RotationNR(15, 35, -20));
		assertPose(RobotBodyTransforms.worldFromRoot(f.base), RobotBodyTransforms.worldFromLocal(f.file, selected));
		f.preview.select(f.file, names);
		assertTrue(f.preview.hasTargets());
		assertTrue(f.preview.handles(selected));
		f.preview.apply(delta);
		assertPose(delta.times(start), f.base.getFiducialToGlobalTransform());
		f.preview.clear();
		assertPose(start, f.base.getFiducialToGlobalTransform());
		MoveCenter move = new MoveCenter().setLocation(delta).setNames(names, f.file);
		move.setCaDoodleFile(f.file);
		List<CSG> result = move.process(f.state);
		assertPose(delta.times(start), f.base.getFiducialToGlobalTransform());
		assertSame(selected, result.get(f.state.indexOf(selected)));
		move.undo();
		assertPose(start, f.base.getFiducialToGlobalTransform());
		move.redo();
		assertPose(delta.times(start), f.base.getFiducialToGlobalTransform());
	}

	@Test
	void idleIdentityDoesNotCapturePoseBeforeGamepadMovement() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.preview.select(f.file, Collections.singletonList("body"));
			f.preview.apply(new TransformNR());
			TransformNR moved = new TransformNR(80, 9, 15, new RotationNR(0, 30, 0));
			RobotBodyTransforms.setPose(f.base, moved);
			TransformNR delta = new TransformNR(2, 3, 4);
			f.preview.apply(delta);
			assertPose(delta.times(moved), f.base.getFiducialToGlobalTransform());
			f.preview.restore();
			assertPose(moved, f.base.getFiducialToGlobalTransform());
		});
	}

	@Test
	void selectionChangeCancelsOldPreviewAndLimbOnlySelectionKeepsItsOwnManipulator() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			CSG limb = new Cube(2).toCSG().setName("limb");
			Affine link = new Affine();
			limb.setManipulator(link);
			limb.setMobileBaseName("robot");
			limb.setLimbName("leg");
			f.state.add(limb);
			CSG ordinary = new Cube(2).toCSG().setName("ordinary");
			f.state.add(ordinary);
			TransformNR start = f.base.getFiducialToGlobalTransform().copy();
			f.preview.select(f.file, Collections.singletonList("body"));
			assertTrue(f.preview.handles(limb));
			assertFalse(f.preview.handles(ordinary));
			f.preview.apply(new TransformNR(4, 0, 0));
			f.preview.select(f.file, Collections.singletonList("limb"));
			assertPose(start, f.base.getFiducialToGlobalTransform());
			assertFalse(f.preview.handles(limb));
			f.preview.apply(new TransformNR(40, 0, 0));
			assertPose(start, f.base.getFiducialToGlobalTransform());
			assertSame(link, limb.getManipulator());
		});
	}

	@Test
	void liveRootMovementKeepsControlBoundsAtTheDragBaselineUntilCommit() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.preview.select(f.file, Collections.singletonList("body"));
			eu.mihosoft.vrl.v3d.Bounds before = new Cube(4).toCSG().getBounds();
			f.preview.captureBounds(before);
			f.preview.apply(new TransformNR(20, 0, 0));
			f.preview.captureBounds(new Cube(4).toCSG().movex(20).getBounds());
			assertSame(before, f.preview.bounds().get());
			f.preview.clear();
			assertFalse(f.preview.bounds().isPresent());
		});
	}

	@Test
	void bodyMoveStopsDriverAndRebasesTipsWithoutChangingArticulation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			java.io.File fixture = new java.io.File(
					"BowlerStudio/libraries/bowler-script-kernel/testStepFiles/limb-redo/robot.xml");
			org.w3c.dom.Element xml = (org.w3c.dom.Element) javax.xml.parsers.DocumentBuilderFactory.newInstance()
					.newDocumentBuilder().parse(fixture).getElementsByTagName("leg").item(0);
			String device = "body-home-test-" + java.util.UUID.randomUUID();
			org.w3c.dom.NodeList links = xml.getElementsByTagName("link");
			for (int i = 0; i < links.getLength(); i++) {
				org.w3c.dom.Element link = (org.w3c.dom.Element) links.item(i);
				assertEquals("virtual", link.getElementsByTagName("type").item(0).getTextContent());
				link.getElementsByTagName("deviceName").item(0).setTextContent(device);
			}
			com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics leg = spy(
					new com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics(null, xml));
			try {
				double[] joints = new double[leg.getNumberOfLinks()];
				Arrays.fill(joints, 15);
				doReturn(joints).when(leg).getCurrentJointSpaceVector();
				leg.setRobotToFiducialTransform(new TransformNR(8, -10, 4, new RotationNR(5, 20, 10)));
				leg.setCurrentPoseTarget(new TransformNR(-900, -800, -700));
				f.base.getLegs().add(leg);
				java.util.concurrent.atomic.AtomicReference<TransformNR> closedAt = new java.util.concurrent.atomic.AtomicReference<>();
				f.base.setWalkingDriveEngine(new com.neuronrobotics.sdk.addons.kinematics.IDriveEngine() {
					@Override
					public void DriveArc(MobileBase source, TransformNR delta, double seconds) {
					}

					@Override
					public void close() {
						closedAt.set(f.base.getFiducialToGlobalTransform().copy());
					}
				});
				TransformNR before = f.base.getFiducialToGlobalTransform().copy();
				TransformNR after = new TransformNR(40, 65, -12, new RotationNR(-10, 30, 20));
				RobotBodyTransforms.setPose(f.base, after);
				assertPose(before, closedAt.get());
				TransformNR expected = after.times(f.base.getRobotToFiducialTransform())
						.times(leg.getRobotToFiducialTransform()).times(leg.forwardKinematics(joints));
				assertPose(expected, leg.getCurrentPoseTarget());
				assertPose(expected, leg.getCurrentTaskSpaceTransform());
				verify(leg, never()).setDesiredTaskSpaceTransform(any(TransformNR.class), anyDouble());
			} finally {
				leg.disconnect();
				leg.getFactory().getVirtual(device).disconnect();
			}
		});
	}

	private static final class Fixture {
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final MobileBase base = new MobileBase();
		final RobotBodyMovePreview preview = new RobotBodyMovePreview();
		final List<CSG> state = new ArrayList<>();
		final CSG body;
		final CSG controller;

		Fixture() {
			when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
			when(file.getCurrentState()).thenReturn(state);
			when(file.getOperations()).thenReturn(new ArrayList<>());
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			when(builder.getMobileBase()).thenReturn(base);
			HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
			robots.put("robot", builder);
			when(file.getRobots()).thenReturn(robots);
			base.setRobotToFiducialTransform(new TransformNR(2, 3, 4, new RotationNR(0, -15, 0)));
			RobotBodyTransforms.setPose(base, new TransformNR(10, 20, 30, new RotationNR(0, 35, 0)));
			body = RobotBodyTransforms.attach(file, new Cube(4).toCSG().setName("body"), "robot", base);
			controller = RobotBodyTransforms.attach(file, new Cube(2).toCSG().movex(12).setName("controller"), "robot", base);
			state.add(body);
			state.add(controller);
		}
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 1e-8);
	}

	private static void assertPoint(TransformNR delta, Point3D before, Point3D after) {
		TransformNR expected = delta.times(new TransformNR(before.getX(), before.getY(), before.getZ()));
		assertEquals(expected.getX(), after.getX(), 1e-8);
		assertEquals(expected.getY(), after.getY(), 1e-8);
		assertEquals(expected.getZ(), after.getZ(), 1e-8);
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
