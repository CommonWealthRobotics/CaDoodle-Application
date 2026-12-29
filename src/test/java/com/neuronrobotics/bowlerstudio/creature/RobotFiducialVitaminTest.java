package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotKinematicsReplay;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.transform.Affine;

class RobotFiducialVitaminTest {
	@Test
	void manualVitaminsKeepWorldPoseAcrossSnapshotsSerializationAndReplacement() throws Exception {
		Fixture f = new Fixture();
		VitaminLocation vitamin = vitamin("manual", pose(5, -7, 9, 26));
		f.base.addVitamin(vitamin);
		TransformNR fixedF = f.base.getFiducialToGlobalTransform();
		TransformNR world = f.world(vitamin);
		TransformNR original = vitamin.getLocation().copy();
		SetRobotFiducial first = f.relocate(pose(43, -12, 28, -67));
		TransformNR afterFirst = vitamin.getLocation().copy();
		SetRobotFiducial second = f.relocate(pose(-21, 32, -8, 51));
		assertPose(world, f.world(vitamin));
		assertSame(fixedF, f.base.getFiducialToGlobalTransform());
		Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
		SetRobotFiducial loaded = gson.fromJson(gson.toJson(second), SetRobotFiducial.class);
		loaded.setCaDoodleFile(f.file);
		f.base.getVitamins().clear();
		VitaminLocation replacement = vitamin("manual", new TransformNR());
		f.base.addVitamin(replacement);
		for (int i = 0; i < 3; i++) {
			loaded.undo();
			assertPose(afterFirst, replacement.getLocation());
			first.undo();
			assertPose(original, replacement.getLocation());
			assertPose(world, f.world(replacement));
			first.redo();
			loaded.redo();
			assertPose(world, f.world(replacement));
		}
		Element xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new ByteArrayInputStream(replacement.getXML().getBytes(StandardCharsets.UTF_8)))
				.getDocumentElement();
		assertPose(replacement.getLocation(), new VitaminLocation(xml).getLocation());
	}

	@Test
	void lateControllerRegistrationAndRepeatedBuildsDoNotCompoundCreationPoses() throws Exception {
		Fixture f = new Fixture();
		TransformNR creation = pose(8, -3, 14, 37);
		AddRobotController early = f.controller("early", creation);
		TransformNR earlyWorld = RobotBodyTransforms.worldFromRoot(f.base).times(creation);
		SetRobotFiducial first = f.relocate(pose(-34, 25, 17, -54));
		assertTrue(f.base.getVitamins().isEmpty());
		TransformNR lateCreation = pose(-6, 13, 2, -19);
		AddRobotController late = f.controller("late", lateCreation);
		TransformNR lateWorld = RobotBodyTransforms.worldFromRoot(f.base).times(lateCreation);
		SetRobotFiducial second = f.relocate(pose(63, -27, 11, 79));
		for (int i = 0; i < 3; i++) {
			f.build();
			assertEquals(2, f.base.getVitamins().size());
			assertPose(earlyWorld, f.world(f.find("early")));
			assertPose(lateWorld, f.world(f.find("late")));
			assertPose(creation, early.getVitamins("ignored").get(0).getLocation());
			assertPose(lateCreation, late.getVitamins("ignored").get(0).getLocation());
			f.file.setCurrentIndex(3);
			second.undo();
			assertPose(earlyWorld, f.world(f.find("early")));
			assertPose(lateCreation, f.find("late").getLocation());
			f.build();
			assertPose(earlyWorld, f.world(f.find("early")));
			assertPose(lateWorld, f.world(f.find("late")));
			second.redo();
			f.file.setCurrentIndex(4);
		}
		f.file.setCurrentIndex(1);
		second.undo();
		first.undo();
		assertPose(creation, f.find("early").getLocation());
		List<VitaminLocation> rebased = RobotKinematicsReplay.controllerVitamins(early, "ignored",
				f.file.getOperations());
		assertPose(creation, rebased.get(0).getLocation());
	}

	@Test
	void cursorExcludesFutureRedefinitionsEvenWhenUndoFlagWasNotRestored() throws Exception {
		Fixture f = new Fixture();
		TransformNR creation = pose(1, 4, -3, 28);
		AddRobotController controller = f.controller("controller", creation);
		f.relocate(pose(50, 20, -30, 61));
		f.file.setCurrentIndex(0);
		assertPose(creation, RobotKinematicsReplay.controllerVitamins(controller, "ignored", f.file.getOperations())
				.get(0).getLocation());
	}

	@Test
	void cachedSourceGeometryUsesCurrentVitaminPoseAndOffsetWithoutReloading() throws Exception {
		Fixture f = new Fixture();
		VitaminLocation vitamin = vitamin("cached", pose(6, -4, 9, 28));
		f.base.addVitamin(vitamin);
		CSG source = new Cube(2, 4, 6).toCSG();
		HashMap<VitaminLocation, CSG> cache = new HashMap<>();
		cache.put(vitamin, source);
		MobileBaseCadManager renderer = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		Field field = MobileBaseCadManager.class.getDeclaredField("vitaminCad");
		field.setAccessible(true);
		field.set(renderer, cache);
		Affine parent = new Affine();
		TransformNR offset = pose(-2, 5, 11, -17);
		CSG before = renderer.getVitamin(f.file.getCsgDBinstance(), vitamin, parent, offset);
		f.relocate(pose(-43, 26, 8, 64));
		CSG after = renderer.getVitamin(f.file.getCsgDBinstance(), vitamin, parent, offset);
		CSG expected = source.transformed(TransformFactory.nrToCSG(vitamin.getLocation()))
				.transformed(TransformFactory.nrToCSG(offset));
		assertArrayEquals(expected.getVertices(), after.getVertices(), 0.00001);
		assertNotSame(before, after);
		assertSame(parent, after.getManipulator());
		assertSame(source, cache.get(vitamin));
		assertEquals(1, cache.size());
		assertEquals(-1, source.getMinX(), 0.00001);
	}

	private static VitaminLocation vitamin(String name, TransformNR local) {
		return new VitaminLocation(false, name, "offline-type", "offline-size", local);
	}

	private static TransformNR pose(double x, double y, double z, double angle) {
		return new TransformNR(x, y, z, new RotationNR(17, -23, angle));
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 0.00001);
	}

	private static class Fixture {
		final CaDoodleFile file = new CaDoodleFile();
		final MobileBase base = new MobileBase() {
			@Override
			public boolean isAvailable() {
				return true;
			}
		};
		final RuntimeException boundary = new RuntimeException("Offline render boundary");
		final MobileBaseBuilder builder;

		Fixture() {
			base.setGitSelfSource(new String[]{"offline", "robot.xml"});
			base.setRobotToFiducialTransform(pose(7, -9, 11, -32));
			RobotBodyTransforms.setPose(base, pose(-13, 19, 5, 47));
			MobileBaseCadManager renderer = mock(MobileBaseCadManager.class);
			doThrow(boundary).when(renderer).render();
			builder = new MobileBaseBuilder(file.getCsgDBinstance(), base) {
				@Override
				public MobileBaseCadManager getCadManager() {
					return renderer;
				}

				@Override
				protected boolean requiresActuatorAllocation() {
					return false;
				}
			};
			file.getRobots().put("robot", builder);
		}

		AddRobotController controller(String name, TransformNR creation) {
			AddRobotController operation = new AddRobotController().setLocation(creation.copy());
			ControllerOption descriptor = mock(ControllerOption.class);
			ArrayList<VitaminLocation> cached = new ArrayList<>(Arrays.asList(vitamin(name, creation.copy())));
			when(descriptor.getVitamins(any(TransformNR.class), anyString())).thenReturn(cached);
			operation.setController(descriptor);
			operation.setCaDoodleFile(file);
			file.getOperations().add(operation);
			file.setCurrentIndex(file.getOperations().size());
			builder.addController(operation);
			return operation;
		}

		SetRobotFiducial relocate(TransformNR world) {
			SetRobotFiducial operation = new SetRobotFiducial().setRobotName("robot").setLocation(world);
			operation.setCaDoodleFile(file);
			file.getOperations().add(operation);
			file.setCurrentIndex(file.getOperations().size());
			operation.process(Collections.emptyList());
			return operation;
		}

		TransformNR world(VitaminLocation vitamin) {
			return RobotBodyTransforms.worldFromRoot(base).times(vitamin.getLocation());
		}

		VitaminLocation find(String name) {
			return base.getVitamins().stream().filter(v -> v.getName().equals(name)).findFirst().get();
		}

		void build() {
			assertSame(boundary, assertThrows(RuntimeException.class, () -> builder.build(file.getCsgDBinstance())));
		}
	}
}
