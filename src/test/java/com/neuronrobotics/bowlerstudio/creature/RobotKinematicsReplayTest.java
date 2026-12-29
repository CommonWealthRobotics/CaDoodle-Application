package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.util.Arrays;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotKinematicsReplay;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class RobotKinematicsReplayTest {
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private static final double INVALID = -127.39050580613143;

	@Test
	void supersededOutOfRangeHistoryDoesNotPreventCorrectionOrAfterSnapshot() throws Exception {
		Fixture f = new Fixture();
		f.add(f.modification(INVALID, 12), f.modification(25, 24), f.fiducial(50, -26));
		for (int i = 0; i < 3; i++) {
			f.replay();
			assertArrayEquals(new double[]{25, 0, 0}, f.limb.getCurrentJointSpaceTarget(), 1e-8);
			assertEquals(50, f.base.getRobotToFiducialTransform().getX(), 1e-8);
			assertEquals(-26, f.limb.getRobotToFiducialTransform().getX(), 1e-8);
		}
	}

	@Test
	void finalInvalidValueStillFailsWithoutClamping() throws Exception {
		Fixture f = new Fixture();
		f.add(f.modification(25, 12), f.modification(INVALID, 24), f.fiducial(50, -26));
		IllegalStateException failure = assertThrows(IllegalStateException.class, f::replay);
		assertTrue(failure.getMessage().contains("leg"));
		assertNotNull(failure.getCause());
	}

	@Test
	void frameOnlyEditDoesNotErasePendingJointCommand() throws Exception {
		Fixture f = new Fixture();
		ModifyLimb frameOnly = JSON.fromJson("{limbName:'leg'}", ModifyLimb.class).setBase(new TransformNR(33, 0, 0));
		f.add(f.modification(INVALID, 12), f.modification(20, 24), f.fiducial(50, -26), frameOnly);
		f.replay();
		assertEquals(20, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
		assertEquals(33, f.limb.getRobotToFiducialTransform().getX(), 1e-8);
	}

	@Test
	void correctionBeyondFutureFiducialCannotHideInvalidEffectiveValue() throws Exception {
		Fixture f = new Fixture();
		f.add(f.modification(INVALID, 12), f.fiducial(50, -26), f.modification(20, 24));
		f.file.setCurrentIndex(0);
		assertThrows(IllegalStateException.class, f::replay);
	}

	@Test
	void effectiveCommandsAreResolvedIndependentlyForEachLimb() throws Exception {
		Fixture f = new Fixture();
		Fixture other = new Fixture();
		other.limb.setScriptingName("other");
		f.base.getAppendages().add(other.limb);
		ModifyLimb otherEdit = JSON.fromJson("{limbName:'other',jointHomeValues:[-35,0,0]}", ModifyLimb.class);
		f.add(f.modification(INVALID, 12), otherEdit, f.modification(20, 24), f.fiducial(50, -26));
		f.replay();
		assertEquals(20, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
		assertEquals(-35, other.limb.getCurrentJointSpaceTarget()[0], 1e-8);
	}

	@Test
	void firstUndoneModificationRestoresPreviousValuesAndStopsAtFutureFiducial() throws Exception {
		Fixture f = new Fixture();
		ModifyLimb undone = f.modification(30, 30);
		ModifyLimb later = f.modification(INVALID, 40);
		undone.setUndo(true);
		later.setUndo(true);
		f.add(f.modification(INVALID, 12), undone, later, f.fiducial(50, -26), f.modification(60, 60));
		f.file.setCurrentIndex(1);
		f.replay();
		assertEquals(10, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
		assertEquals(8, f.limb.getRobotToFiducialTransform().getX(), 1e-8);
		assertEquals(0, f.base.getRobotToFiducialTransform().getX(), 1e-8);
	}

	@Test
	void missingPreviousArrayCapturesEffectivePriorCommandForUndo() throws Exception {
		Fixture f = new Fixture();
		ModifyLimb first = f.modification(20, 12);
		ModifyLimb second = JSON.fromJson("{limbName:'leg',jointHomeValues:[30,0,0]}", ModifyLimb.class);
		f.add(first, second, f.fiducial(50, -26));
		f.replay();
		assertEquals(30, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
		second.setUndo(true);
		assertArrayEquals(new double[]{20, 0, 0}, second.getTip(), 1e-8);
		first.getTip()[0] = 25;
		assertArrayEquals(new double[]{20, 0, 0}, second.getTip(), 1e-8);
		f.file.setCurrentIndex(1);
		f.replay();
		assertEquals(20, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
	}

	@Test
	void legacyTaskSpaceConversionUsesItsHistoricalFrameBeforeLaterSnapshot() throws Exception {
		Fixture f = new Fixture();
		DHParameterKinematics limb = f.limb;
		TransformNR historicalFrame = new TransformNR(12, -9, 4, new RotationNR(12, -17, 53));
		TransformNR localTip = new TransformNR(5, 3, -2, new RotationNR(2, 5, -11));
		limb.setInverseSolver((target, seed, chain) -> {
			assertPose(historicalFrame, limb.getRobotToFiducialTransform());
			assertPose(localTip, target);
			return new double[]{15, 0, 0};
		});
		JsonObject data = new JsonObject();
		data.addProperty("limbName", "leg");
		data.add("base", JSON.toJsonTree(historicalFrame));
		data.add("tip", JSON.toJsonTree(historicalFrame.times(localTip)));
		ModifyLimb legacy = JSON.fromJson(data, ModifyLimb.class);
		f.add(f.modification(INVALID, 2), legacy, f.fiducial(50, -38));
		f.replay();
		assertEquals(15, limb.getCurrentJointSpaceTarget()[0], 1e-8);
		assertEquals(-38, limb.getRobotToFiducialTransform().getX(), 1e-8);
	}

	@Test
	void legacySolverUsesEffectiveSeedWithoutMutatingHistoryOrUndo() throws Exception {
		Fixture f = new Fixture();
		f.limb.setDesiredJointSpaceVector(new double[]{0, 0, 0}, 0);
		ModifyLimb previous = f.modification(-35, 12);
		JsonObject data = new JsonObject();
		data.addProperty("limbName", "leg");
		data.add("tip", JSON.toJsonTree(new TransformNR(20, 3, 4)));
		ModifyLimb legacy = JSON.fromJson(data, ModifyLimb.class);
		f.limb.setInverseSolver((target, seed, chain) -> {
			assertEquals(-35, seed[0], 1e-8);
			seed[0] = -20;
			return seed;
		});
		f.add(previous, legacy, f.fiducial(50, -38));
		f.replay();
		assertEquals(-20, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
		assertEquals(-35, previous.getTip()[0], 1e-8);
		legacy.setUndo(true);
		assertEquals(-35, legacy.getTip()[0], 1e-8);
	}

	@Test
	void undoneLegacyTipRestoresPreviousJointsWithoutResolvingUnusedTarget() throws Exception {
		Fixture f = new Fixture();
		JsonObject data = new JsonObject();
		data.addProperty("limbName", "leg");
		data.add("tip", JSON.toJsonTree(new TransformNR(20, 3, 4)));
		data.add("jointHomeValuesPrevious", JSON.toJsonTree(new double[]{-10, 0, 0}));
		ModifyLimb legacy = JSON.fromJson(data, ModifyLimb.class);
		legacy.setUndo(true);
		f.limb.setInverseSolver((target, seed, chain) -> {
			throw new AssertionError("An undone task-space target must not be solved");
		});
		f.add(f.modification(20, 12), legacy, f.fiducial(50, -38));
		f.file.setCurrentIndex(1);
		f.replay();
		assertEquals(-10, f.limb.getCurrentJointSpaceTarget()[0], 1e-8);
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 1e-8);
	}

	private static class Fixture {
		final CaDoodleFile file = new CaDoodleFile();
		final MobileBase base = new MobileBase();
		final DHParameterKinematics limb;

		Fixture() throws Exception {
			Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
					.parse(new File("src/test/resources/robot-options/defaultarm.xml"));
			for (String tag : new String[]{"cadEngine", "kinematics"}) {
				NodeList nodes = document.getElementsByTagName(tag);
				while (nodes.getLength() > 0)
					nodes.item(0).getParentNode().removeChild(nodes.item(0));
			}
			for (String tag : new String[]{"scale", "staticOffset", "lowerLimit", "upperLimit"}) {
				String value = tag.equals("scale")
						? "1"
						: tag.equals("staticOffset") ? "0" : tag.equals("lowerLimit") ? "-90" : "90";
				NodeList nodes = document.getElementsByTagName(tag);
				for (int i = 0; i < nodes.getLength(); i++)
					nodes.item(i).setTextContent(value);
			}
			limb = new DHParameterKinematics(null,
					(org.w3c.dom.Element) document.getElementsByTagName("appendage").item(0));
			limb.setScriptingName("leg");
			base.getAppendages().add(limb);
		}

		ModifyLimb modification(double joint, double x) {
			return JSON
					.fromJson("{limbName:'leg',jointHomeValues:[" + joint
							+ ",0,0],jointHomeValuesPrevious:[10,0,0],basePrevious:"
							+ JSON.toJson(new TransformNR(8, 0, 0)) + "}", ModifyLimb.class)
					.setBase(new TransformNR(x, 0, 0));
		}

		SetRobotFiducial fiducial(double root, double local) {
			JsonObject data = new JsonObject();
			data.addProperty("initialized", true);
			data.add("rootBefore", JSON.toJsonTree(new TransformNR()));
			data.add("location", JSON.toJsonTree(new TransformNR(root, 0, 0)));
			JsonObject before = new JsonObject(), after = new JsonObject();
			before.add("leg", JSON.toJsonTree(new TransformNR(24, 0, 0)));
			after.add("leg", JSON.toJsonTree(new TransformNR(local, 0, 0)));
			data.add("limbsBefore", before);
			data.add("limbsAfter", after);
			return JSON.fromJson(data, SetRobotFiducial.class);
		}

		void add(CaDoodleOperation... operations) {
			for (CaDoodleOperation operation : operations)
				operation.setCaDoodleFile(file);
			file.getOperations().addAll(Arrays.asList(operations));
			file.setCurrentIndex(file.getOperations().size());
		}

		void replay() {
			RobotKinematicsReplay.replay(base, file.getOperations());
		}
	}
}
