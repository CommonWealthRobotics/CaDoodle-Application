package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.DhLinkType;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;

class ModifyLimbDhSnapshotTest {
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private static final double EPSILON = 1e-8;

	@Test
	void commitPreservesRealForwardKinematicsAndAddsRadiansToNonzeroTheta() throws Exception {
		try (Fixture f = new Fixture()) {
			double[][] before = f.parameters();
			ModifyLimb operation = f.begin();
			double[] targets = {25, -17, 31};
			f.limb.setDesiredJointSpaceVector(targets, 0);
			TransformNR pose = f.pose();
			operation.commitCurrentPose();
			assertParameters(baked(before, targets, -1), f.parameters());
			f.assertZeroTargets();
			assertPose(pose, f.pose());
		}
	}

	@Test
	void prismaticCommitChangesOnlyDAndPreservesPose() throws Exception {
		try (Fixture f = new Fixture()) {
			f.limb.getLinkConfiguration(1).setTypeString("virtual-prismatic");
			f.limb.getDhLink(1).setLinkType(DhLinkType.PRISMATIC);
			double[][] before = f.parameters();
			ModifyLimb operation = f.begin();
			double[] targets = {-14, 12.5, 7};
			f.limb.setDesiredJointSpaceVector(targets, 0);
			TransformNR pose = f.pose();
			operation.commitCurrentPose();
			assertParameters(baked(before, targets, 1), f.parameters());
			f.assertZeroTargets();
			assertPose(pose, f.pose());
		}
	}

	@Test
	void repeatedCommitAndReplayDoNotAccumulateOffsets() throws Exception {
		try (Fixture f = new Fixture()) {
			ModifyLimb operation = f.begin();
			f.limb.setDesiredJointSpaceVector(new double[]{32, -21, 9}, 0);
			TransformNR pose = f.pose();
			operation.commitCurrentPose();
			double[][] committed = f.parameters();
			f.add(operation);
			for (int i = 0; i < 5; i++) {
				operation.commitCurrentPose();
				f.replay();
				assertParameters(committed, f.parameters());
				f.assertZeroTargets();
				assertPose(pose, f.pose());
			}
		}
	}

	@Test
	void jsonRoundTripReplaysAbsoluteSnapshotsWithoutLegacyJointArrays() throws Exception {
		try (Fixture source = new Fixture(); Fixture loaded = new Fixture()) {
			double[][] before = source.parameters();
			TransformNR beforePose = source.pose();
			ModifyLimb operation = source.begin();
			source.limb.setDesiredJointSpaceVector(new double[]{18, -29, 11}, 0);
			TransformNR afterPose = source.pose();
			operation.commitCurrentPose();
			double[][] after = source.parameters();
			JsonObject data = JSON.toJsonTree(operation).getAsJsonObject();
			assertFalse(data.has("jointHomeValues"));
			assertFalse(data.has("jointHomeValuesPrevious"));
			ModifyLimb restored = JSON.fromJson(data, ModifyLimb.class);
			loaded.add(restored);
			for (int i = 0; i < 3; i++) {
				restored.setUndo(false);
				loaded.file.setCurrentIndex(loaded.file.getOperations().size());
				loaded.replay();
				assertParameters(after, loaded.parameters());
				assertPose(afterPose, loaded.pose());
				loaded.assertZeroTargets();
				restored.setUndo(true);
				loaded.file.setCurrentIndex(1);
				loaded.replay();
				assertParameters(before, loaded.parameters());
				assertPose(beforePose, loaded.pose());
				loaded.assertZeroTargets();
			}
		}
	}

	@Test
	void sequentialEditsSurviveActualFileBackAndForwardThroughBuilder() throws Exception {
		try (Fixture f = new Fixture()) {
			double[][] original = f.parameters();
			TransformNR originalPose = f.pose();
			ModifyLimb first = f.begin();
			f.limb.setDesiredJointSpaceVector(new double[]{20, -12, 14}, 0);
			TransformNR firstPose = f.pose();
			first.commitCurrentPose();
			f.process(first);
			double[][] firstParameters = f.parameters();
			assertPose(firstPose, f.pose());
			String firstSnapshot = JSON.toJson(first);
			ModifyLimb second = f.begin();
			f.limb.setDesiredJointSpaceVector(new double[]{-8, 24, -19}, 0);
			TransformNR secondPose = f.pose();
			second.commitCurrentPose();
			f.process(second);
			double[][] secondParameters = f.parameters();
			assertPose(secondPose, f.pose());
			assertEquals(firstSnapshot, JSON.toJson(first));
			for (int i = 0; i < 3; i++) {
				f.file.back();
				f.assertState(firstParameters, firstPose);
				f.file.back();
				f.assertState(original, originalPose);
				f.file.forward();
				f.assertState(firstParameters, firstPose);
				f.file.forward();
				f.assertState(secondParameters, secondPose);
			}
		}
	}

	@Test
	void legacyJointArraysStillReplayAndUndoWithoutChangingDh() throws Exception {
		try (Fixture f = new Fixture()) {
			double[][] original = f.parameters();
			ModifyLimb legacy = JSON.fromJson(
					"{limbName:'leg',jointHomeValues:[24,-15,8]," + "jointHomeValuesPrevious:[0,0,0]}",
					ModifyLimb.class);
			f.process(legacy);
			assertArrayEquals(new double[]{24, -15, 8}, f.limb.getCurrentJointSpaceTarget(), EPSILON);
			assertParameters(original, f.parameters());
			f.file.back();
			f.assertZeroTargets();
			assertParameters(original, f.parameters());
			f.file.forward();
			assertArrayEquals(new double[]{24, -15, 8}, f.limb.getCurrentJointSpaceTarget(), EPSILON);
			f.replay();
			assertArrayEquals(new double[]{24, -15, 8}, f.limb.getCurrentJointSpaceTarget(), EPSILON);
			assertParameters(original, f.parameters());
		}
	}

	@Test
	void legacyThenDhEditCanNavigateBackPastBothOperationsWithoutOffsetDrift() throws Exception {
		try (Fixture f = new Fixture()) {
			double[][] original = f.parameters();
			TransformNR originalPose = f.pose();
			ModifyLimb legacy = JSON.fromJson(
					"{limbName:'leg',jointHomeValues:[24,-15,8],jointHomeValuesPrevious:[0,0,0]}", ModifyLimb.class);
			f.process(legacy);
			TransformNR legacyPose = f.pose();
			ModifyLimb edit = f.begin();
			f.limb.setDesiredJointSpaceVector(new double[]{-12, 18, 6}, 0);
			TransformNR editedPose = f.pose();
			edit.commitCurrentPose();
			f.process(edit);
			double[][] edited = f.parameters();
			for (int i = 0; i < 3; i++) {
				f.file.back();
				assertPose(legacyPose, f.pose());
				f.replay();
				assertPose(legacyPose, f.pose());
				f.file.back();
				f.assertState(original, originalPose);
				f.replay();
				f.assertState(original, originalPose);
				f.file.forward();
				assertPose(legacyPose, f.pose());
				f.file.forward();
				f.assertState(edited, editedPose);
				f.replay();
				f.assertState(edited, editedPose);
			}
		}
	}

	private static double[][] baked(double[][] before, double[] targets, int prismatic) {
		double[][] after = new double[before.length][];
		for (int i = 0; i < before.length; i++) {
			after[i] = before[i].clone();
			if (i == prismatic)
				after[i][0] += targets[i];
			else
				after[i][1] += Math.toRadians(targets[i]);
		}
		return after;
	}

	private static void assertParameters(double[][] expected, double[][] actual) {
		assertEquals(expected.length, actual.length);
		for (int i = 0; i < expected.length; i++)
			assertArrayEquals(expected[i], actual[i], EPSILON, "DH link " + i + " [D, theta, radius, alpha]");
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), EPSILON);
	}

	private static class Fixture implements AutoCloseable {
		final CaDoodleFile file = new CaDoodleFile();
		final MobileBase base = new MobileBase();
		final DHParameterKinematics limb;
		final Path output;
		final CSG part = new Cube(1).toCSG().setName("tip-part");

		Fixture() throws Exception {
			Files.createDirectories(new File("build").toPath());
			output = Files.createTempDirectory(new File("build").toPath(), "dh-snapshot-");
			file.setSelf(output.resolve("history.doodle").toFile());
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
			for (int i = 0; i < limb.getNumberOfLinks(); i++) {
				limb.getDhLink(i).setTheta(Math.toRadians(new double[]{13, -47, 28}[i]));
				limb.getDhLink(i).setDelta(4 + 3 * i);
			}
			limb.setRobotToFiducialTransform(new TransformNR(12, -9, 7, new RotationNR(14, -19, 33)));
			limb.connect();
			limb.setDesiredJointSpaceVector(new double[]{0, 0, 0}, 0);
			base.setGitSelfSource(new String[]{output.toAbsolutePath().toString(), "robot.xml"});
			base.getAppendages().add(limb);
			MobileBaseCadManager renderer = mock(MobileBaseCadManager.class);
			MobileBaseBuilder builder = new MobileBaseBuilder(file.getCsgDBinstance(), base) {
				@Override
				public MobileBaseCadManager getCadManager() {
					return renderer;
				}
			};
			builder.setXmlName("robot.xml");
			file.getRobots().put("robot", builder);
			part.setLimbName("leg");
			part.setMobileBaseName("robot");
			CaDoodleOperation creation = new CaDoodleOperation() {
				@Override
				public String getType() {
					return "local test limb";
				}

				@Override
				public List<CSG> process(List<CSG> incoming) {
					return Collections.singletonList(part);
				}

				@Override
				public List<String> getNamesAddedInThisOperation() {
					return Collections.singletonList(part.getName());
				}
			};
			creation.setCaDoodleFile(file);
			file.getOperations().add(creation);
			file.setCurrentIndex(1);
		}

		ModifyLimb begin() {
			return new ModifyLimb().setLimb(limb).setNames(Collections.singletonList(part.getName()));
		}

		void add(ModifyLimb operation) {
			operation.setCaDoodleFile(file);
			file.getOperations().add(operation);
			file.setCurrentIndex(file.getOperations().size());
		}

		void process(ModifyLimb operation) {
			operation.setCaDoodleFile(file);
			operation.setBuilderName("robot");
			file.getOperations().add(operation);
			operation.setUndo(false);
			operation.process(Collections.singletonList(part));
			file.setCurrentIndex(file.getCurrentIndex() + 1);
		}

		void replay() {
			RobotKinematicsReplay.replay(base, file.getOperations());
		}

		double[][] parameters() {
			double[][] values = new double[limb.getNumberOfLinks()][];
			for (int i = 0; i < values.length; i++) {
				DHLink link = limb.getDhLink(i);
				values[i] = new double[]{link.getDelta(), link.getTheta(), link.getRadius(), link.getAlpha()};
			}
			return values;
		}

		TransformNR pose() {
			return limb.forwardOffset(limb.forwardKinematics(limb.getCurrentJointSpaceTarget()));
		}

		void assertZeroTargets() {
			assertArrayEquals(new double[]{0, 0, 0}, limb.getCurrentJointSpaceTarget(), EPSILON);
		}

		void assertState(double[][] expected, TransformNR pose) {
			assertParameters(expected, parameters());
			assertPose(pose, pose());
			assertZeroTargets();
		}

		@Override
		public void close() throws Exception {
			limb.disconnect();
			base.disconnect();
			try (Stream<Path> paths = Files.walk(output)) {
				for (Path path : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList()))
					Files.deleteIfExists(path);
			}
		}
	}
}
