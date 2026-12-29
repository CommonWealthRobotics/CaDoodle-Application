package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICadoodleSaveStatusUpdate;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class RobotFiducialMultiControllerReplayTest {
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private static final double EPS = 1e-6;

	@Test
	void fullyAllocatedRobotKeepsBothLimbsAndControllersAcrossFiducialReplay() throws Exception {
		verifyReplay(3);
	}

	@Test
	void spareCapacityDoesNotAccumulateLimbRegistrationsOrControllerVitamins() throws Exception {
		verifyReplay(12);
	}

	@Test
	void limbEditsAndAdditionsNavigateBackwardAndForwardAfterFiducialReplay() throws Exception {
		Fixture f = new Fixture();
		f.controller("body", pose(8, 4, 2, 18), 3);
		AddRobotLimb first = f.limb("body", pose(16, -8, 5, 31));
		f.controller(first.getName(), pose(-12, 9, 6, -42), 3);
		AddRobotLimb second = f.limb("body", pose(-21, 12, 3, -24));
		List<CSG> state = f.replay();
		Map<String, TransformNR> initial = f.limbPoses();
		double[] initialJoints = first.getKinematics().getCurrentJointSpaceTarget().clone();
		ModifyLimb edit = JSON.fromJson("{jointHomeValues:[5,-7,12]}", ModifyLimb.class).setLimb(first.getKinematics())
				.setBase(pose(23, -14, 8, 46));
		edit.setBuilderName(f.make.getName());
		f.add(edit);
		f.file.setCurrentIndex(f.file.getOperations().size());
		f.cache(edit, edit.process(state));
		Map<String, TransformNR> edited = f.limbPoses();
		Map<String, TransformNR> vitamins = f.vitaminPoses();
		ModifyLimb laterEdit = JSON.fromJson("{jointHomeValues:[9,-3,18]}", ModifyLimb.class)
				.setLimb(first.getKinematics()).setBase(pose(-7, 19, 11, -23));
		laterEdit.setBuilderName(f.make.getName());
		f.add(laterEdit);
		f.file.setCurrentIndex(f.file.getOperations().size());
		f.cache(laterEdit, laterEdit.process(state));
		Map<String, TransformNR> later = f.limbPoses();
		f.make.setFiducialLocation(pose(-18, 36, 4, -62));
		f.replay();
		for (int cycle = 0; cycle < 3; cycle++) {
			assertPoses(later, f.limbPoses());
			assertArrayEquals(new double[]{9, -3, 18}, first.getKinematics().getCurrentJointSpaceTarget(), EPS);
			f.file.back();
			assertPoses(edited, f.limbPoses());
			assertArrayEquals(new double[]{5, -7, 12}, first.getKinematics().getCurrentJointSpaceTarget(), EPS);
			f.file.back();
			assertPoses(initial, f.limbPoses());
			assertArrayEquals(initialJoints, first.getKinematics().getCurrentJointSpaceTarget(), EPS);
			f.file.back();
			assertNull(f.base.getLimbByName(second.getName()));
			f.file.back();
			f.file.back();
			assertTrue(f.base.getAllDHChains().isEmpty());
			assertTrue(f.builder.getLimbs().isEmpty());
			for (int step = 0; step < 5; step++)
				f.file.forward();
			assertEquals(2, f.builder.getLimbs().size());
			assertPoses(later, f.limbPoses());
			assertPoses(vitamins, f.vitaminPoses());
		}
	}

	@Test
	void changingFiducialInPastRestoresLiveLimbsAndActionsToThatTimelinePosition() throws Exception {
		Fixture f = new Fixture();
		f.controller("body", pose(8, 4, 2, 18), 3);
		AddRobotLimb first = f.limb("body", pose(16, -8, 5, 31));
		f.controller(first.getName(), pose(-12, 9, 6, -42), 3);
		AddRobotLimb second = f.limb("body", pose(-21, 12, 3, -24));
		f.replay();
		f.edit(first, pose(23, -14, 8, 46), new double[]{5, -7, 12});
		f.edit(first, pose(-7, 19, 11, -23), new double[]{9, -3, 18});
		Map<String, TransformNR> finalPoses = f.limbPoses();
		for (int cursor : new int[]{f.file.getOperations().size() - 1, f.file.opToIndex(second)}) {
			while (f.file.getCurrentIndex() > cursor)
				f.file.back();
			Map<String, TransformNR> expected = f.limbPoses();
			double[] joints = first.getKinematics().getCurrentJointSpaceTarget().clone();
			f.make.setFiducialLocation(pose(cursor * 7, 36, 4, -62));
			Thread regeneration = f.file.regenerateFrom(f.make);
			regeneration.join(10000);
			assertFalse(regeneration.isAlive());
			assertTrue(f.failures.isEmpty(), f.failures.toString());
			assertEquals(cursor, f.file.getCurrentIndex());
			assertPoses(expected, f.limbPoses());
			assertArrayEquals(joints, first.getKinematics().getCurrentJointSpaceTarget(), EPS);
			while (f.file.isForwardAvailable())
				f.file.forward();
			assertPoses(finalPoses, f.limbPoses());
			assertArrayEquals(new double[]{9, -3, 18}, first.getKinematics().getCurrentJointSpaceTarget(), EPS);
		}
	}

	private static void verifyReplay(int channelsPerController) throws Exception {
		Fixture f = new Fixture();
		AddRobotController first = f.controller("body", pose(8, 4, 2, 18), channelsPerController);
		AddRobotLimb firstLimb = f.limb("body", pose(16, -8, 5, 31));
		AddRobotController second = f.controller(firstLimb.getName(), pose(-12, 9, 6, -42), channelsPerController);
		AddRobotLimb secondLimb = f.limb("body", pose(-21, 12, 3, -24));
		List<CSG> initial = f.replay();
		Map<String, TransformNR> vitaminPoses = f.vitaminPoses();
		Map<String, TransformNR> limbPoses = f.limbPoses();
		Map<String, CSG> controllers = new LinkedHashMap<>();
		for (AddRobotController controller : Arrays.asList(first, second))
			controllers.put(controller.getName(), world(f, CaDoodleFile.getByName(initial, controller.getName())));
		List<Integer> firstIndices = new ArrayList<>(firstLimb.getActuatorIndexOrder());
		List<Integer> secondIndices = new ArrayList<>(secondLimb.getActuatorIndexOrder());
		String firstAssignments = JSON.toJson(firstLimb.getActuatorAssignments());
		String secondAssignments = JSON.toJson(secondLimb.getActuatorAssignments());
		for (TransformNR next : Arrays.asList(pose(35, -18, 9, 67), pose(-19, 28, 4, -51), new TransformNR())) {
			f.make.setFiducialLocation(next);
			for (int repeat = 0; repeat < 2; repeat++) {
				List<CSG> result = f.replay();
				assertEquals(2, f.builder.getLimbs().size());
				assertEquals(2, f.base.getAllDHChains().size());
				assertEquals(2, f.base.getVitamins().size());
				assertPoses(vitaminPoses, f.vitaminPoses());
				assertPoses(limbPoses, f.limbPoses());
				for (AddRobotController controller : Arrays.asList(first, second)) {
					assertEquals(f.make.getName(), controller.getBuilderName());
					assertArrayEquals(controllers.get(controller.getName()).getVertices(),
							world(f, CaDoodleFile.getByName(result, controller.getName())).getVertices(), EPS);
				}
				assertNotNull(CaDoodleFile.getByName(result, firstLimb.getName()));
				assertNotNull(CaDoodleFile.getByName(result, secondLimb.getName()));
				assertEquals(firstIndices, firstLimb.getActuatorIndexOrder());
				assertEquals(secondIndices, secondLimb.getActuatorIndexOrder());
				assertEquals(firstAssignments, JSON.toJson(firstLimb.getActuatorAssignments()));
				assertEquals(secondAssignments, JSON.toJson(secondLimb.getActuatorAssignments()));
			}
		}
	}

	private static CSG world(Fixture fixture, CSG part) {
		return part.transformed(TransformFactory.nrToCSG(RobotBodyTransforms.worldFromLocal(fixture.file, part)));
	}

	private static TransformNR pose(double x, double y, double z, double angle) {
		return new TransformNR(x, y, z, new RotationNR(12, -17, angle));
	}

	private static void assertPoses(Map<String, TransformNR> expected, Map<String, TransformNR> actual) {
		assertEquals(expected.keySet(), actual.keySet());
		for (String name : expected.keySet())
			assertEquals(0,
					expected.get(name).getMatrixTransform().minus(actual.get(name).getMatrixTransform()).normF(), EPS,
					name);
	}

	private static class Fixture {
		final CaDoodleFile file = new CaDoodleFile() {
			@Override
			public File getSelf() {
				return null;
			}

			@Override
			public File getTimelineImageFile(CaDoodleOperation operation) {
				return new File("build/test-output/robot-fiducial-replay/" + opToIndex(operation) + ".png");
			}
		};
		final List<Throwable> failures = Collections.synchronizedList(new ArrayList<Throwable>());
		final MobileBase base = new MobileBase() {
			@Override
			public boolean isAvailable() {
				return true;
			}
		};
		final MobileBaseCadManager renderer = mock(MobileBaseCadManager.class);
		final RuntimeException boundary = new RuntimeException("Offline XML persistence boundary");
		boolean building;
		final MobileBaseBuilder builder;
		final MakeRobot make;

		Fixture() {
			file.setSaveUpdate(new ICadoodleSaveStatusUpdate() {
				@Override
				public void renderSplashFrame(int percent, String message) {
				}

				@Override
				public void onFailure(Throwable failure) {
					failures.add(failure);
				}
			});
			base.setGitSelfSource(new String[]{"offline", "robot.xml"});
			builder = new MobileBaseBuilder(file.getCsgDBinstance(), base) {
				@Override
				public MobileBaseCadManager getCadManager() {
					return renderer;
				}

				@Override
				public MobileBase build(CSGDatabaseInstance db) throws Exception {
					building = true;
					try {
						return super.build(db);
					} catch (RuntimeException failure) {
						if (failure != boundary)
							throw failure;
						return base;
					} finally {
						building = false;
					}
				}
			};
			doAnswer(call -> {
				if (building)
					throw boundary;
				return null;
			}).when(renderer).render();
			when(renderer.generateCad(eq(file.getCsgDBinstance()), any(DHParameterKinematics.class)))
					.thenAnswer(call -> new ArrayList<>(Collections.singletonList(new Cube(2).toCSG())));
			make = new MakeRobot() {
				@Override
				public MobileBaseBuilder getBuilder() {
					return builder;
				}

				@Override
				protected CSG createFiducial(String name, MobileBase model) {
					return RobotFiducialGeometry.capture(Collections.singletonList(new Cube(2).toCSG()))
							.createHole(name, getName()).setManipulator(RobotBodyTransforms.root(model));
				}
			};
			make.setNames(Collections.singletonList("body"));
			add(new CaDoodleOperation() {
				@Override
				public String getType() {
					return "OfflineBody";
				}

				@Override
				public List<CSG> process(List<CSG> incoming) {
					return Collections.singletonList(new Cube(50).toCSG().setName("body"));
				}

				@Override
				public List<String> getNamesAddedInThisOperation() {
					return Collections.singletonList("body");
				}
			});
			add(make);
			file.getRobots().put(make.getName(), builder);
		}

		void add(CaDoodleOperation operation) {
			operation.setCaDoodleFile(file);
			file.getOperations().add(operation);
		}

		AddRobotController controller(String selected, TransformNR location, int channels) {
			ControllerOption option = new ControllerOption() {
				@Override
				public CSG getVitaminCSG(CSGDatabaseInstance db, int index) {
					return new Cube(2, 4, 6).toCSG();
				}
			};
			option.vitaminType = Collections.singletonList("offline");
			option.vitaminSize = Collections.singletonList("board");
			option.vitaminPose = Collections.singletonList(pose(1, 2, 3, 11));
			option.provides = JSON.fromJson("{servoChannels:" + channels + "}", ControllerFeatures.class);
			option.consumes = new ControllerFeatures();
			AddRobotController controller = new AddRobotController().setController(option).setLocation(location)
					.setNames(Collections.singletonList(selected));
			add(controller);
			return controller;
		}

		AddRobotLimb limb(String selected, TransformNR location) {
			LimbOption option = new LimbOption() {
				@Override
				public DHParameterKinematics getDefaultDHPKinematics(CSGDatabaseInstance db, String name)
						throws Exception {
					Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
							.parse(new File("src/test/resources/robot-options/defaultarm.xml"));
					for (String tag : new String[]{"cadEngine", "kinematics"}) {
						NodeList nodes = document.getElementsByTagName(tag);
						while (nodes.getLength() > 0)
							nodes.item(0).getParentNode().removeChild(nodes.item(0));
					}
					DHParameterKinematics kin = new DHParameterKinematics(null,
							(org.w3c.dom.Element) document.getElementsByTagName("appendage").item(0));
					kin.setScriptingName(name);
					return kin;
				}
			};
			option.type = LimbType.arm;
			option.consumes = JSON.fromJson("{servoChannels:3}", ControllerFeatures.class);
			option.provides = new ControllerFeatures();
			AddRobotLimb limb = new AddRobotLimb().setLimb(option).setLocation(location)
					.setNames(Collections.singletonList(selected));
			add(limb);
			return limb;
		}

		List<CSG> replay() throws Exception {
			List<CSG> state = Collections.emptyList();
			for (int i = 0; i < file.getOperations().size(); i++) {
				file.setCurrentIndex(i + 1);
				state = file.getOperations().get(i).process(state);
				cache(file.getOperations().get(i), state);
			}
			return state;
		}

		void cache(CaDoodleOperation operation, List<CSG> state) throws Exception {
			Method store = CaDoodleFile.class.getDeclaredMethod("storeResultInCache", CaDoodleOperation.class,
					List.class);
			store.setAccessible(true);
			store.invoke(file, operation, state);
		}

		void edit(AddRobotLimb limb, TransformNR location, double[] joints) throws Exception {
			List<CSG> state = file.getCurrentState();
			ModifyLimb edit = JSON.fromJson("{jointHomeValues:" + JSON.toJson(joints) + "}", ModifyLimb.class)
					.setLimb(limb.getKinematics()).setBase(location);
			edit.setBuilderName(make.getName());
			add(edit);
			file.setCurrentIndex(file.getOperations().size());
			cache(edit, edit.process(state));
		}

		Map<String, TransformNR> vitaminPoses() {
			Map<String, TransformNR> result = new LinkedHashMap<>();
			for (VitaminLocation vitamin : base.getVitamins())
				result.put(vitamin.getName(), RobotBodyTransforms.worldFromRoot(base).times(vitamin.getLocation()));
			return result;
		}

		Map<String, TransformNR> limbPoses() {
			Map<String, TransformNR> result = new LinkedHashMap<>();
			for (DHParameterKinematics limb : base.getAllDHChains())
				result.put(limb.getScriptingName(), limb.forwardOffset(new TransformNR()));
			return result;
		}
	}
}
