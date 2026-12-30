package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleJsonOperationAdapterFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Group;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.scene.transform.Affine;
import javafx.scene.paint.Color;

class SetRobotFiducialTest {
	private static final double EPS = 0.00001;
	private static final Gson FIELDS = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private static final Gson GSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation()
			.registerTypeAdapterFactory(new CaDoodleJsonOperationAdapterFactory()).create();

	@Test
	void rotatedRootRelocationPreservesFAllGeometryAndMultipleLimbWorldBases() throws Exception {
		Fixture f = new Fixture();
		DHParameterKinematics left = f.limb("left", pose(7, 11, -4, 27));
		DHParameterKinematics right = f.limb("right", pose(-8, 2, 9, -56));
		TransformNR leftWorld = f.limbWorld(left), rightWorld = f.limbWorld(right);
		CSG body = f.body("body", 12), controller = f.body("controller", -9);
		body.setColor(Color.RED);
		CSG unrelated = new Cube(3).toCSG().setName("unrelated");
		CSG limbCad = new Cube(2).toCSG().setName("limb");
		Affine limbFrame = new Affine();
		TransformFactory.nrToAffine(leftWorld, limbFrame);
		limbCad.setManipulator(limbFrame);
		limbCad.setLimbName("left");
		limbCad.setMobileBaseName("robot");
		MobileBase other = new MobileBase();
		CSG otherBody = new Cube(2).toCSG().setName("other").setManipulator(RobotBodyTransforms.root(other));
		List<CSG> input = Arrays.asList(body, controller, limbCad, unrelated, otherBody);
		CSG bodyWorld = f.world(body), controllerWorld = f.world(controller);
		TransformNR fixedF = f.base.getFiducialToGlobalTransform();
		Object root = f.base.getRootListener();
		TransformNR picked = pose(40, -20, 8, 71);
		SetRobotFiducial operation = f.operation(picked);
		for (int i = 0; i < 3; i++) {
			List<CSG> result = operation.process(input);
			assertEquals(input.size(), result.size());
			assertTrue(operation.getNamesAddedInThisOperation().isEmpty());
			assertPose(picked, RobotBodyTransforms.worldFromRoot(f.base));
			assertSame(fixedF, f.base.getFiducialToGlobalTransform());
			assertPose(leftWorld, f.limbWorld(left));
			assertPose(rightWorld, f.limbWorld(right));
			assertBounds(bodyWorld, f.world(result.get(0)));
			assertBounds(controllerWorld, f.world(result.get(1)));
			assertSame(root, result.get(0).getManipulator());
			assertEquals("body", result.get(0).getName());
			assertEquals(Color.RED, result.get(0).getColor());
			assertEquals(body.getMobileBaseName(), result.get(0).getMobileBaseName());
			assertSame(limbCad, result.get(2));
			assertSame(limbFrame, result.get(2).getManipulator());
			assertSame(unrelated, result.get(3));
			assertSame(otherBody, result.get(4));
		}
	}

	@Test
	void repeatedRelocationsUndoRedoAndJsonKeepCachedGeometryStable() throws Exception {
		Fixture f = new Fixture();
		DHParameterKinematics limb = f.limb("leg", pose(8, -2, 0, 13));
		TransformNR limbWorld = f.limbWorld(limb), initialRoot = RobotBodyTransforms.worldFromRoot(f.base);
		List<CSG> initial = Collections.singletonList(f.body("body", 5));
		CSG world = f.world(initial.get(0));
		f.cache(new Group(), initial);
		SetRobotFiducial first = f.operation(pose(90, 8, 3, 45));
		List<CSG> firstResult = first.process(initial);
		f.cache(first, firstResult);
		SetRobotFiducial second = f.operation(pose(-18, 35, 12, -75));
		List<CSG> secondResult = second.process(firstResult);
		assertEquals(1, firstResult.size());
		assertEquals(1, secondResult.size());
		f.cache(second, secondResult);
		for (int i = 0; i < 3; i++) {
			assertBounds(world, f.world(secondResult.get(0)));
			f.file.back();
			assertEquals(1, f.file.getCurrentState().size());
			assertBounds(world, f.world(firstResult.get(0)));
			f.file.back();
			assertEquals(1, f.file.getCurrentState().size());
			assertPose(initialRoot, RobotBodyTransforms.worldFromRoot(f.base));
			assertBounds(world, f.world(initial.get(0)));
			f.file.forward();
			assertBounds(world, f.world(f.file.getCurrentState().get(0)));
			f.file.forward();
			assertBounds(world, f.world(f.file.getCurrentState().get(0)));
			assertPose(limbWorld, f.limbWorld(limb));
		}
		String json = GSON.toJson(second, CaDoodleOperation.class);
		SetRobotFiducial loaded = (SetRobotFiducial) GSON.fromJson(json, CaDoodleOperation.class);
		assertEquals("robot", loaded.getRobotName());
		assertPose(second.getLocation(), loaded.getLocation());
		loaded.setCaDoodleFile(f.file);
		loaded.undo();
		assertBounds(world, f.world(firstResult.get(0)));
		assertBounds(world, f.world(loaded.process(firstResult).get(0)));
		assertPose(limbWorld, f.limbWorld(limb));
		assertEquals(second.getNamesAddedInThisOperation(), loaded.getNamesAddedInThisOperation());
		List<CSG> replay = loaded.process(firstResult);
		assertEquals(1, replay.size());
		assertTrue(loaded.getNamesAddedInThisOperation().isEmpty());
		assertArrayEquals(secondResult.get(0).getVertices(), replay.get(0).getVertices(), 0);
		assertArrayEquals(secondResult.get(0).getTriangles(), replay.get(0).getTriangles());
	}

	@Test
	void firstPlacementWithoutLimbsThenAddedLimbAndLaterModificationSurviveBuilderReplay() throws Exception {
		Fixture f = new Fixture();
		SetRobotFiducial first = f.operation(pose(20, -40, 10, 36));
		List<CSG> initial = Collections.singletonList(f.body("body", 3));
		List<CSG> placed = first.process(initial);
		f.cache(first, placed);
		DHParameterKinematics limb = f.limb("leg", pose(9, -4, 1, 18));
		TransformNR beforeRelocation = f.limbWorld(limb);
		SetRobotFiducial second = f.operation(pose(-30, 21, 6, -63));
		List<CSG> relocated = second.process(placed);
		f.cache(second, relocated);
		TransformNR compensated = limb.getRobotToFiducialTransform().copy();
		ModifyLimb modification = new ModifyLimb().setLimb(limb).setBase(pose(2, 3, 4, 22));
		modification.setBuilderName("robot");
		f.cache(modification, relocated);
		f.builder.addModification(modification);
		for (int i = 0; i < 3; i++) {
			f.build();
			assertPose(modification.getBase(), limb.getRobotToFiducialTransform());
		}
		f.file.setCurrentIndex(2);
		modification.setUndo(true);
		f.build();
		assertPose(compensated, limb.getRobotToFiducialTransform());
		assertPose(beforeRelocation, f.limbWorld(limb));

		// Recreate an added limb; snapshots must bind to its name, not the destroyed instance.
		f.base.getAppendages().clear();
		DHParameterKinematics replacement = mutableLimb("leg", new TransformNR());
		com.google.gson.Gson fields = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
		AddRobotLimb add = fields.fromJson("{name:'leg'}", AddRobotLimb.class);
		LimbOption option = mock(LimbOption.class);
		when(option.getConsumes()).thenReturn(new ControllerFeatures());
		when(option.getProvides()).thenReturn(new ControllerFeatures());
		when(option.getType()).thenReturn(LimbType.arm);
		when(option.getDefaultDHPKinematics(f.file.getCsgDBinstance(), "leg")).thenReturn(replacement);
		add.setLimb(option);
		add.setCaDoodleFile(f.file);
		f.file.getOperations().add(1, add);
		f.file.setCurrentIndex(3);
		f.builder.addLimb(add, true);
		f.build();
		assertSame(replacement, f.base.getLimbByName("leg"));
		assertPose(compensated, replacement.getRobotToFiducialTransform());
		assertPose(beforeRelocation, f.limbWorld(replacement));
	}

	@Test
	void undoOfModificationBeforeRelocationIsNotOverwrittenByLaterSnapshot() throws Exception {
		Fixture f = new Fixture();
		DHParameterKinematics limb = f.limb("leg", pose(4, 9, 2, 31));
		TransformNR original = limb.getRobotToFiducialTransform().copy();
		TransformNR root = RobotBodyTransforms.worldFromRoot(f.base);
		List<CSG> initial = Collections.singletonList(f.body("body", 2));
		ModifyLimb modification = new ModifyLimb().setLimb(limb).setBase(pose(10, -2, 6, -38));
		modification.setBuilderName("robot");
		f.cache(modification, initial);
		f.builder.addModification(modification);
		limb.setRobotToFiducialTransform(modification.getBase());
		SetRobotFiducial relocation = f.operation(pose(44, 13, 8, 59));
		f.cache(relocation, relocation.process(initial));
		f.file.setCurrentIndex(0);
		relocation.undo();
		modification.setUndo(true);
		f.build();
		assertPose(original, limb.getRobotToFiducialTransform());
		assertPose(root, RobotBodyTransforms.worldFromRoot(f.base));
		f.file.setCurrentIndex(2);
		modification.setUndo(false);
		relocation.redo();
		TransformNR relocated = limb.getRobotToFiducialTransform().copy();
		f.build();
		assertPose(relocated, limb.getRobotToFiducialTransform());
	}


	@Test
	void freshBuilderXmlAndSerializedOperationsPreserveWorldGeometry() throws Exception {
		assertFreshBuilderReplay(false);
	}

	@Test
	void legacyMakeRobotRecoversInitialRootFromFirstSerializedRelocation() throws Exception {
		assertFreshBuilderReplay(true);
	}

	private void assertFreshBuilderReplay(boolean legacy) throws Exception {
		Fixture original = new Fixture();
		MakeRobot make = FIELDS.fromJson("{name:'robot',assignedAsBase:['body']}", OfflineMakeRobot.class);
		bindMakeRobot(make, original.file, original.base);
		original.file.getOperations().add(make);
		TransformNR initialRoot = original.base.getRobotToFiducialTransform().copy();
		TransformNR initialPose = original.base.getFiducialToGlobalTransform().copy();
		CSG world = new Cube(2, 4, 6).toCSG().movex(15).movey(-8).setName("body");
		List<CSG> attached = make.process(Collections.singletonList(world));
		SetRobotFiducial first = original.operation(pose(50, -15, 8, 74));
		original.file.getOperations().add(first);
		List<CSG> relocated = first.process(attached);
		SetRobotFiducial second = original.operation(pose(-24, 36, 19, -61));
		original.file.getOperations().add(second);
		assertBounds(world, original.world(second.process(relocated).get(0)));
		JsonObject makeJson = GSON
				.toJsonTree(FIELDS.fromJson(FIELDS.toJson(make), MakeRobot.class), CaDoodleOperation.class)
				.getAsJsonObject();
		if (legacy)
			makeJson.getAsJsonObject("data").remove("initialRootFrame");
		String firstJson = GSON.toJson(first, CaDoodleOperation.class);
		String secondJson = GSON.toJson(second, CaDoodleOperation.class);
		// XML is deliberately saved after both relocations, not at MakeRobot's frame;
		MobileBase loadedBase = new MobileBase(
				new ByteArrayInputStream(original.base.getXml().getBytes(StandardCharsets.UTF_8)));
		assertNotSame(original.base, loadedBase);
		assertPose(original.base.getRobotToFiducialTransform(), loadedBase.getRobotToFiducialTransform());
		CaDoodleFile loadedFile = new CaDoodleFile();
		MakeRobot loadedMake = FIELDS.fromJson(makeJson.getAsJsonObject("data"), OfflineMakeRobot.class);
		SetRobotFiducial loadedFirst = (SetRobotFiducial) GSON.fromJson(firstJson, CaDoodleOperation.class);
		SetRobotFiducial loadedSecond = (SetRobotFiducial) GSON.fromJson(secondJson, CaDoodleOperation.class);
		bindMakeRobot(loadedMake, loadedFile, loadedBase);
		loadedFirst.setCaDoodleFile(loadedFile);
		loadedSecond.setCaDoodleFile(loadedFile);
		loadedFile.getOperations().addAll(Arrays.asList(loadedMake, loadedFirst, loadedSecond));
		for (int i = 0; i < 3; i++) {
			List<CSG> replay = loadedMake.process(Collections.singletonList(world));
			assertPose(initialRoot, loadedBase.getRobotToFiducialTransform());
			assertPose(initialPose, loadedBase.getFiducialToGlobalTransform());
			replay = loadedFirst.process(replay);
			replay = loadedSecond.process(replay);
			assertBounds(world,
					replay.get(0).transformed(TransformFactory.nrToCSG(RobotBodyTransforms.worldFromRoot(loadedBase))));
		}
		assertTrue(GSON.toJsonTree(FIELDS.fromJson(FIELDS.toJson(loadedMake), MakeRobot.class), CaDoodleOperation.class)
				.getAsJsonObject().getAsJsonObject("data").has("initialRootFrame"));
	}

	private static class OfflineMakeRobot extends MakeRobot {
		@Override
		protected CSG createFiducial(String name, MobileBase base) {
			return RobotFiducialGeometry.capture(RobotFiducialVisualizer.arrange(new Cube(2).toCSG()))
					.createHole(name, getName()).setManipulator(RobotBodyTransforms.root(base)).setIsMotionLock(true)
					.setIsAlwaysShow(false);
		}
	}

	private static void bindMakeRobot(MakeRobot make, CaDoodleFile file, MobileBase base) throws Exception {
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		when(builder.build(file.getCsgDBinstance())).thenReturn(base);
		when(builder.getMobileBase()).thenReturn(base);
		Field field = MakeRobot.class.getDeclaredField("builder");
		field.setAccessible(true);
		field.set(make, builder);
		make.setCaDoodleFile(file);
		file.getRobots().put(make.getName(), builder);
	}

	@Test
	void realDhChainWorldBaseAndTipSurviveRelocationUndoRedoAndBuilderReplay() throws Exception {
		Fixture f = new Fixture();
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new File("src/test/resources/robot-options/defaultarm.xml"));
		// Keep real virtual joints and DH parameters; exclude external script loading;
		for (String tag : new String[]{"cadEngine", "kinematics"}) {
			NodeList nodes = document.getElementsByTagName(tag);
			while (nodes.getLength() > 0)
				nodes.item(0).getParentNode().removeChild(nodes.item(0));
		}
		DHParameterKinematics limb = new DHParameterKinematics(null,
				(org.w3c.dom.Element) document.getElementsByTagName("appendage").item(0));
		limb.setScriptingName("real-arm");
		limb.setRobotToFiducialTransform(pose(9, -12, 4, 32));
		limb.setGlobalToFiducialTransform(RobotBodyTransforms.worldFromRoot(f.base));
		f.base.getAppendages().add(limb);
		assertTrue(limb.getNumberOfLinks() > 0);
		TransformNR worldBase = limb.forwardOffset(new TransformNR());
		TransformNR worldTip = limb.getCurrentTaskSpaceTransform().copy();
		double[] joints = limb.getCurrentJointSpaceVector().clone();
		List<CSG> initial = Collections.singletonList(f.body("body", 3));
		SetRobotFiducial operation = f.operation(pose(-17, 28, 13, -69));
		f.cache(operation, operation.process(initial));
		for (int i = 0; i < 3; i++) {
			f.build();
			assertPose(worldBase, limb.forwardOffset(new TransformNR()));
			assertPose(worldTip, limb.getCurrentTaskSpaceTransform());
			operation.undo();
			assertPose(worldBase, limb.forwardOffset(new TransformNR()));
			assertPose(worldTip, limb.getCurrentTaskSpaceTransform());
			operation.redo();
			assertPose(worldBase, limb.forwardOffset(new TransformNR()));
			assertPose(worldTip, limb.getCurrentTaskSpaceTransform());
			assertArrayEquals(joints, limb.getCurrentJointSpaceVector(), EPS);
		}
	}

	@Test
	void preservesItsCanonicalRootLocalMarkerWhileRebasingBody() throws Exception {
		Fixture f = new Fixture();
		CSG body = f.body("body", 5);
		CSG worldBody = f.world(body);
		RobotFiducialGeometry geometry = RobotFiducialGeometry.capture(Collections.singletonList(new Cube(2).toCSG()));
		CSG legacy = geometry.createHole("old-marker", "robot");
		CSG other = geometry.createHole("other-marker", "other");
		SetRobotFiducial operation = f.operation(pose(6, 7, 8, 54));
		List<CSG> result = operation.process(Arrays.asList(body, legacy, other));
		assertEquals(3, result.size());
		assertBounds(worldBody, f.world(result.get(0)));
		assertSame(legacy, result.get(1));
		assertSame(RobotBodyTransforms.root(f.base), legacy.getManipulator());
		assertSame(other, result.get(2));
		assertTrue(operation.getNamesAddedInThisOperation().isEmpty());
	}

	@Test
	void placementUsesOnlyRobotFrameDataAndIgnoresLegacySerializedMesh() {
		Fixture f = new Fixture();
		TransformNR picked = pose(5, 7, 9, 30);
		SetRobotFiducial operation = f.operation(picked);
		JsonObject saved = GSON.toJsonTree(operation, CaDoodleOperation.class).getAsJsonObject();
		JsonObject data = saved.getAsJsonObject("data");
		assertFalse(data.has("markerGeometry"));
		assertFalse(data.has("markerName"));
		data.addProperty("markerName", "legacy-name");
		data.add("markerGeometry", new com.google.gson.JsonArray());
		SetRobotFiducial loaded = (SetRobotFiducial) GSON.fromJson(saved, CaDoodleOperation.class);
		loaded.setCaDoodleFile(f.file);
		assertTrue(loaded.process(Collections.emptyList()).isEmpty());
		assertPose(picked, RobotBodyTransforms.worldFromRoot(f.base));
		assertTrue(loaded.getNamesAddedInThisOperation().isEmpty());
		JsonObject current = GSON.toJsonTree(loaded, CaDoodleOperation.class).getAsJsonObject().getAsJsonObject("data");
		assertFalse(current.has("markerGeometry"));
		assertFalse(current.has("markerName"));
	}

	private static TransformNR pose(double x, double y, double z, double angle) {
		return new TransformNR(x, y, z, new RotationNR(12, -17, angle));
	}

	private static DHParameterKinematics mutableLimb(String name, TransformNR initial) {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		AtomicReference<TransformNR> local = new AtomicReference<>(initial);
		AtomicReference<TransformNR> parent = new AtomicReference<>(new TransformNR());
		when(limb.getScriptingName()).thenReturn(name);
		when(limb.getRobotToFiducialTransform()).thenAnswer(invocation -> local.get());
		when(limb.getFiducialToGlobalTransform()).thenAnswer(invocation -> parent.get());
		doAnswer(invocation -> {
			local.set((TransformNR) invocation.getArguments()[0]);
			return null;
		}).when(limb).setRobotToFiducialTransform(any(TransformNR.class));
		doAnswer(invocation -> {
			parent.set((TransformNR) invocation.getArguments()[0]);
			return null;
		}).when(limb).setGlobalToFiducialTransform(any(TransformNR.class));
		when(limb.getCurrentTaskSpaceTransform()).thenAnswer(invocation -> parent.get().times(local.get()));
		when(limb.getCurrentJointSpaceTarget()).thenReturn(new double[0]);
		when(limb.getDhChain()).thenReturn(new DHChain(limb));
		return limb;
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

	private static class Fixture {
		final CaDoodleFile file = new CaDoodleFile();
		final MobileBase base = new MobileBase() {
			@Override
			public boolean isAvailable() {
				return true;
			}
		};
		final RuntimeException boundary = new RuntimeException("Offline XML export boundary");
		final MobileBaseBuilder builder;

		Fixture() {
			base.setGitSelfSource(new String[]{"offline", "robot.xml"});
			base.setRobotToFiducialTransform(pose(3, -5, 7, -29));
			RobotBodyTransforms.setPose(base, pose(14, 8, -6, 48));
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

		DHParameterKinematics limb(String name, TransformNR local) {
			DHParameterKinematics limb = mutableLimb(name, local);
			limb.setGlobalToFiducialTransform(RobotBodyTransforms.worldFromRoot(base));
			base.getAppendages().add(limb);
			return limb;
		}

		TransformNR limbWorld(DHParameterKinematics limb) {
			return limb.getFiducialToGlobalTransform().times(limb.getRobotToFiducialTransform());
		}

		CSG body(String name, double x) {
			return RobotBodyTransforms.attach(file, new Cube(2).toCSG().movex(x).setName(name), "robot", base);
		}

		CSG world(CSG body) {
			return body.transformed(TransformFactory.nrToCSG(RobotBodyTransforms.worldFromRoot(base)));
		}

		SetRobotFiducial operation(TransformNR world) {
			SetRobotFiducial operation = new SetRobotFiducial().setRobotName("robot").setLocation(world);
			operation.setCaDoodleFile(file);
			return operation;
		}

		void cache(CaDoodleOperation operation, List<CSG> state) throws Exception {
			operation.setCaDoodleFile(file);
			file.getOperations().add(operation);
			Method store = CaDoodleFile.class.getDeclaredMethod("storeResultInCache", CaDoodleOperation.class,
					List.class);
			store.setAccessible(true);
			store.invoke(file, operation, new ArrayList<>(state));
			file.setCurrentIndex(file.getOperations().size());
		}

		void build() {
			assertSame(boundary, assertThrows(RuntimeException.class, () -> builder.build(file.getCsgDBinstance())));
		}
	}
}
