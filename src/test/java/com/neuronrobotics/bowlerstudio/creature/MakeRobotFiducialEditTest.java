package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.neuronrobotics.bowlerstudio.creature.RobotMeshVolume.volume;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Group;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotKinematicsReplay;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;

class MakeRobotFiducialEditTest {
	private static final double EPS = 0.00001;
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@Test
	void repeatedEditsRebaseRealLimbAndLiveVitaminsBeforeDefinitionReplay() throws Exception {
		for (boolean modified : new boolean[]{false, true}) {
			Fixture f = new Fixture();
			DHParameterKinematics limb = f.arm();
			AddRobotLimb add = new AddRobotLimb();
			add.setBuilderName(f.make.getName());
			TransformNR local = limb.getRobotToFiducialTransform().copy();
			field(add, "localLocation", local.copy());
			add.setAsAddedBase(local.copy());
			f.add(add);
			if (modified) {
				ModifyLimb edit = new ModifyLimb().setLimb(limb).setBase(local.copy());
				edit.commitCurrentPose();
				edit.setBuilderName(f.make.getName());
				f.add(edit);
			}
			VitaminLocation vitamin = new VitaminLocation(false, "board", "test", "size", pose(3, 2, 1, 15));
			f.base.addVitamin(vitamin);
			TransformNR vitaminWorld = RobotBodyTransforms.worldFromRoot(f.base).times(vitamin.getLocation());
			TransformNR limbWorld = limb.forwardOffset(new TransformNR());
			TransformNR tipWorld = limb.getCurrentTaskSpaceTransform().copy();
			double[] joints = limb.getCurrentJointSpaceVector().clone();
			CSG body = new Cube(30).toCSG().setName("body");
			for (TransformNR next : Arrays.asList(pose(25, -3, 8, 75), pose(-12, 19, 5, -40), pose(25, -3, 8, 75))) {
				f.make.setFiducialLocation(next);
				for (int repeat = 0; repeat < 3; repeat++) {
					List<CSG> output = f.make.process(Collections.singletonList(body));
					assertEquals(2, output.size());
					assertPose(next, f.base.getRobotToFiducialTransform());
					assertPose(limbWorld, limb.forwardOffset(new TransformNR()));
					assertPose(tipWorld, limb.getCurrentTaskSpaceTransform());
					assertPose(vitaminWorld, RobotBodyTransforms.worldFromRoot(f.base).times(vitamin.getLocation()));
					assertArrayEquals(joints, limb.getCurrentJointSpaceVector(), EPS);
					assertBounds(body, world(output.get(0), f.base));
					assertEquals(Collections.singletonList(output.get(1).getName()),
							f.make.getNamesAddedInThisOperation());
				}
			}
		}
	}

	@Test
	void realBuilderReplaysRebasedModificationsAndControllerDescriptors() throws Exception {
		MobileBase base = new MobileBase() {
			@Override
			public boolean isAvailable() {
				return true;
			}
		};
		Fixture f = new Fixture(base, new OfflineMake());
		RobotBodyTransforms.setRootFrame(base, pose(4, 5, 6, 20));
		RobotBodyTransforms.setPose(base, pose(12, 8, 3, -45));
		RuntimeException boundary = new RuntimeException("Offline persistence boundary");
		MobileBaseCadManager renderer = mock(MobileBaseCadManager.class);
		doThrow(boundary).when(renderer).render();
		MobileBaseBuilder realBuilder = new MobileBaseBuilder(f.file.getCsgDBinstance(), base) {
			@Override
			public MobileBaseCadManager getCadManager() {
				return renderer;
			}

			@Override
			protected boolean requiresActuatorAllocation() {
				return false;
			}

			@Override
			public MobileBase build(eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance db) throws Exception {
				try {
					return super.build(db);
				} catch (RuntimeException failure) {
					if (failure != boundary)
						throw failure;
					return base;
				}
			}
		};
		f.make.testBuilder = realBuilder;
		f.file.getRobots().put(f.make.getName(), realBuilder);
		DHParameterKinematics limb = f.arm();
		ModifyLimb modify = new ModifyLimb().setLimb(limb).setBase(limb.getRobotToFiducialTransform().copy());
		modify.setBuilderName(f.make.getName());
		f.add(modify);
		realBuilder.addModification(modify);
		AddRobotController controller = new AddRobotController().setController(controller());
		field(controller, "builderName", f.make.getName());
		field(controller, "localLocation", pose(2, 8, 1, 15));
		f.add(controller);
		realBuilder.addController(controller);
		realBuilder.build(f.file.getCsgDBinstance());
		TransformNR limbWorld = limb.forwardOffset(new TransformNR());
		TransformNR vitaminWorld = RobotBodyTransforms.worldFromRoot(base)
				.times(base.getVitamins().get(0).getLocation());
		for (int i = 0; i < 3; i++) {
			f.make.setFiducialLocation(pose(i * 5, 19, 3, i * 25));
			List<CSG> output = f.make.process(Collections.singletonList(new Cube(30).toCSG().setName("body")));
			assertEquals(2, output.size());
			assertPose(limbWorld, limb.forwardOffset(new TransformNR()));
			assertPose(vitaminWorld,
					RobotBodyTransforms.worldFromRoot(base).times(base.getVitamins().get(0).getLocation()));
			assertEquals(1, base.getVitamins().size());
		}
	}

	@Test
	void definitionRebaseIsIdentityDeduplicatedAndDoesNotTouchUnresolvedOrOtherFrames() throws Exception {
		Fixture f = new Fixture();
		TransformNR old = f.base.getRobotToFiducialTransform().copy();
		TransformNR local = pose(8, 4, -2, 45), next = pose(19, -3, 7, 80);
		AddRobotLimb add = new AddRobotLimb().setLocation(pose(100, 20, 5, 11)).setAsAddedBase(local.copy());
		add.setBuilderName(f.make.getName());
		field(add, "localLocation", local.copy());
		f.add(add);
		f.file.getOperations().add(add);
		AddRobotLimb unresolved = new AddRobotLimb().setLocation(local);
		unresolved.setBuilderName(f.make.getName());
		f.add(unresolved);
		AddRobotLimb other = new AddRobotLimb();
		other.setBuilderName("other");
		field(other, "localLocation", local.copy());
		f.add(other);
		ModifyLimb modify = new ModifyLimb().setBase(local.copy()).setElbow(local.copy());
		modify.setBuilderName(f.make.getName());
		field(modify, "basePrevious", local.copy());
		field(modify, "tip", local.copy());
		double[] joints = new double[]{1, 2, 3};
		field(modify, "jointHomeValues", joints);
		f.add(modify);
		f.file.getOperations().add(modify);
		ControllerOption option = controller();
		AddRobotController controller = new AddRobotController().setController(option).setLocation(local.copy());
		field(controller, "builderName", f.make.getName());
		field(controller, "localLocation", local.copy());
		f.add(controller);
		f.file.getOperations().add(controller);
		TransformNR beforeVitamin = controller.getVitamins("board").get(0).getLocation().copy();
		f.make.setFiducialLocation(next);
		TransformNR delta = next.inverse().times(old);
		assertPose(delta.times(local), add.getLocation());
		assertPose(delta.times(local), add.getAsAddedBase());
		assertPose(local, unresolved.getLocation());
		assertNull(field(unresolved, "localLocation"));
		assertPose(local, other.getLocation());
		assertPose(delta.times(local), modify.getBase());
		modify.setUndo(true);
		assertPose(delta.times(local), modify.getBase());
		assertPose(local, (TransformNR) field(modify, "tip"));
		assertPose(local, (TransformNR) field(modify, "elbow"));
		assertSame(joints, field(modify, "jointHomeValues"));
		assertPose(delta.times(beforeVitamin), controller.getVitamins("board").get(0).getLocation());
		assertPose(beforeVitamin, option.getVitamins(local, "fresh").get(0).getLocation());
		assertEquals("fresh_0", option.getVitamins(local, "fresh").get(0).getName());
	}

	@Test
	void legacyMigrationUsesEachDefinitionsHistoricalRootThenIgnoresLegacyReplay() throws Exception {
		Fixture f = new Fixture();
		TransformNR initial = f.base.getRobotToFiducialTransform().copy();
		TransformNR local = pose(7, 9, 2, 20);
		AddRobotLimb before = new AddRobotLimb();
		before.setBuilderName(f.make.getName());
		field(before, "localLocation", local.copy());
		f.add(before);
		SetRobotFiducial legacy = new SetRobotFiducial().setRobotName(f.make.getName()).setLocation(pose(35, 9, 2, 80));
		f.add(legacy);
		legacy.process(Collections.emptyList());
		TransformNR legacyRoot = legacy.getLocation();
		AddRobotLimb after = new AddRobotLimb();
		after.setBuilderName(f.make.getName());
		field(after, "localLocation", local.copy());
		f.add(after);
		TransformNR next = pose(-20, 3, 8, -65);
		f.make.setFiducialLocation(next);
		assertPose(next.inverse().times(initial).times(local), before.getLocation());
		assertPose(next.inverse().times(legacyRoot).times(local), after.getLocation());
		CSG body = new Cube(30).toCSG().setName("body");
		List<CSG> result = f.make.process(Collections.singletonList(body));
		assertSame(result, legacy.process(result));
		legacy.undo();
		legacy.redo();
		RobotKinematicsReplay.replay(f.base, f.file.getOperations());
		assertPose(next, f.base.getRobotToFiducialTransform());
		assertFalse(RobotKinematicsReplay.hasRootRedefinition(f.file.getOperations()));
		TransformNR again = pose(6, 8, 2, 31);
		f.make.setFiducialLocation(again);
		assertPose(again.inverse().times(initial).times(local), before.getLocation());
		assertPose(again.inverse().times(legacyRoot).times(local), after.getLocation());
	}

	@Test
	void attachedInputUsesItsWorldFrameBeforeRootMutationAndKeepsOrder() throws Exception {
		Fixture f = new Fixture();
		CSG body = new Cube(8).toCSG().setName("body").setManipulator(RobotBodyTransforms.root(f.base));
		CSG original = world(body, f.base);
		CSG first = new Cube(2).toCSG().setName("first"), last = new Cube(2).toCSG().setName("last");
		f.make.setFiducialLocation(pose(40, 20, 10, 75));
		List<CSG> output = f.make.process(Arrays.asList(first, body, last));
		assertSame(first, output.get(0));
		assertSame(last, output.get(2));
		assertBounds(original, world(output.get(1), f.base));
	}

	@Test
	void freshJsonAndXmlLoadDoesNotAccumulateCompensationAndInitialSetterIsSafe() throws Exception {
		Fixture f = new Fixture();
		f.arm();
		CSG input = new Cube(30).toCSG().setName("body");
		f.make.setFiducialLocation(pose(5, 12, -8, 63));
		f.make.process(Collections.singletonList(input));
		TransformNR limbWorld = f.base.getAllDHChains().get(0).forwardOffset(new TransformNR());
		MobileBase loadedBase = new MobileBase(
				new ByteArrayInputStream(f.base.getXml().getBytes(StandardCharsets.UTF_8)));
		OfflineMake loaded = JSON.fromJson(JSON.toJson(f.make), OfflineMake.class);
		Fixture fresh = new Fixture(loadedBase, loaded);
		for (int i = 0; i < 3; i++) {
			List<CSG> result = fresh.make.process(Collections.singletonList(input));
			assertBounds(input, world(result.get(0), loadedBase));
			assertPose(limbWorld, loadedBase.getAllDHChains().get(0).forwardOffset(new TransformNR()));
			assertPose(f.make.getFiducialLocation(), loadedBase.getRobotToFiducialTransform());
		}
		OfflineMake unbound = new OfflineMake();
		assertFalse(unbound.hasFiducialLocation());
		TransformNR next = pose(3, 8, 2, 55);
		unbound.setFiducialLocation(next);
		Fixture direct = new Fixture(new MobileBase(), unbound);
		assertBounds(input, world(direct.make.process(Collections.singletonList(input)).get(0), direct.base));
		assertPose(next, direct.base.getRobotToFiducialTransform());
	}

	@Test
	void upstreamRegenerationRelocatesGroupedCutoutAndBodyMoveReplaysIndependently() throws Exception {
		Fixture f = new Fixture(new MobileBase(), new OfflineMake());
		CSG input = new Cube(30).toCSG().setName("body");
		List<CSG> initial = f.make.process(Collections.singletonList(input));
		f.cache(f.make, initial);
		MoveCenter move = new MoveCenter().setNames(Collections.singletonList("body"), f.file)
				.setLocation(new TransformNR(17, 0, 0));
		move.setCaDoodleFile(f.file);
		List<CSG> moved = move.process(initial);
		f.add(move);
		CSG expected = world(CaDoodleFile.getByName(moved, "body"), f.base);
		CSG previousHole = null;
		for (int i = 0; i < 3; i++) {
			f.make.setFiducialLocation(new TransformNR(i + 2, 0, 0));
			List<CSG> replay = f.make.process(Collections.singletonList(input));
			replay = move.process(replay);
			assertBounds(expected, world(CaDoodleFile.getByName(replay, "body"), f.base));
			assertPose(new TransformNR(i + 2, 0, 0), f.base.getRobotToFiducialTransform());
			Group group = new Group().setNames(Arrays.asList("body", f.make.getName()));
			group.setCaDoodleFile(f.file);
			CSG cut = CaDoodleFile.getByName(group.process(replay), group.getGroupID());
			assertEquals(volume(input) - 24, volume(cut), EPS);
			CSG worldCut = world(cut, f.base);
			if (previousHole != null)
				assertTrue(volume(worldCut.intersect(previousHole)) > EPS);
			previousHole = world(CaDoodleFile.getByName(replay, f.make.getName()), f.base);
			assertEquals(17 + i + 2, RobotBodyTransforms.worldFromRoot(f.base).getX(), EPS);
		}
	}

	private static ControllerOption controller() {
		ControllerOption option = new ControllerOption();
		option.vitaminType = Collections.singletonList("offline");
		option.vitaminSize = Collections.singletonList("test");
		option.vitaminPose = Collections.singletonList(pose(2, 3, 4, 10));
		return option;
	}

	private static TransformNR pose(double x, double y, double z, double angle) {
		return new TransformNR(x, y, z, new RotationNR(12, -17, angle));
	}

	private static Object field(Object object, String name) throws Exception {
		Field field = object.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.get(object);
	}

	private static void field(Object object, String name, Object value) throws Exception {
		Field field = object.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(object, value);
	}

	private static CSG world(CSG csg, MobileBase base) {
		return csg.transformed(TransformFactory.nrToCSG(RobotBodyTransforms.worldFromRoot(base)));
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), EPS);
	}

	private static void assertBounds(CSG expected, CSG actual) {
		assertEquals(expected.getMinX(), actual.getMinX(), EPS);
		assertEquals(expected.getMaxX(), actual.getMaxX(), EPS);
		assertEquals(expected.getMinY(), actual.getMinY(), EPS);
		assertEquals(expected.getMaxY(), actual.getMaxY(), EPS);
		assertEquals(expected.getMinZ(), actual.getMinZ(), EPS);
		assertEquals(expected.getMaxZ(), actual.getMaxZ(), EPS);
	}

	private static class OfflineMake extends MakeRobot {
		MobileBaseBuilder testBuilder;

		@Override
		public MobileBaseBuilder getBuilder() {
			return testBuilder;
		}

		@Override
		protected CSG createFiducial(String name, MobileBase base) {
			return RobotFiducialGeometry.capture(RobotFiducialVisualizer.arrange(new Cube(2).toCSG()))
					.createHole(name, getName()).setManipulator(RobotBodyTransforms.root(base));
		}
	}

	private static class Fixture {
		final CaDoodleFile file = new CaDoodleFile();
		final MobileBase base;
		final OfflineMake make;
		final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);

		Fixture() throws Exception {
			this(new MobileBase(), new OfflineMake());
			RobotBodyTransforms.setRootFrame(base, pose(3, -5, 7, -29));
			RobotBodyTransforms.setPose(base, pose(14, 8, -6, 48));
		}

		Fixture(MobileBase base, OfflineMake make) throws Exception {
			this.base = base;
			this.make = make;
			base.setGitSelfSource(new String[]{"offline", "robot.xml"});
			make.testBuilder = builder;
			make.setNames(Collections.singletonList("body"));
			make.setCaDoodleFile(file);
			file.getRobots().put(make.getName(), builder);
			when(builder.getMobileBase()).thenReturn(base);
			when(builder.build(file.getCsgDBinstance())).thenAnswer(invocation -> {
				RobotKinematicsReplay.replay(base, file.getOperations());
				return base;
			});
			add(make);
		}

		void add(CaDoodleOperation operation) {
			operation.setCaDoodleFile(file);
			file.getOperations().add(operation);
			file.setCurrentIndex(file.getOperations().size());
		}

		void cache(CaDoodleOperation operation, List<CSG> state) throws Exception {
			Method store = CaDoodleFile.class.getDeclaredMethod("storeResultInCache", CaDoodleOperation.class,
					List.class);
			store.setAccessible(true);
			store.invoke(file, operation, new ArrayList<>(state));
		}

		DHParameterKinematics arm() throws Exception {
			Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
					.parse(new File("src/test/resources/robot-options/defaultarm.xml"));
			for (String tag : new String[]{"cadEngine", "kinematics"}) {
				NodeList nodes = document.getElementsByTagName(tag);
				while (nodes.getLength() > 0)
					nodes.item(0).getParentNode().removeChild(nodes.item(0));
			}
			DHParameterKinematics limb = new DHParameterKinematics(null,
					(org.w3c.dom.Element) document.getElementsByTagName("appendage").item(0));
			limb.setScriptingName("arm");
			limb.setRobotToFiducialTransform(pose(9, -12, 4, 32));
			limb.setGlobalToFiducialTransform(RobotBodyTransforms.worldFromRoot(base));
			base.getAppendages().add(limb);
			return limb;
		}
	}
}
