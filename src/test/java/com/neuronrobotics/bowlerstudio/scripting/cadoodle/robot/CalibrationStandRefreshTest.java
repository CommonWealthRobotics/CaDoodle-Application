package com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleJsonOperationAdapterFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICadoodleSaveStatusUpdate;
import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.scene.paint.Color;
import javafx.scene.transform.Affine;

class CalibrationStandRefreshTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void toolkit() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void appendUndoRedoAndJumpsRefreshOnlyTheCurrentSnapshot() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		TinyStand stand = new TinyStand(robot);
		f.append(stand);
		List<CSG> original = f.file.getCurrentState();
		CSG originalSupport = named(original, stand.getName());
		ModifyLimb first = f.modify(robot, new TransformNR(40, 0, 80));
		List<CSG> firstCache = f.file.getCurrentState();
		assertPose(firstCache, stand, 40);
		assertEquals(40, f.file.getBounds(Collections.singletonList(named(firstCache, stand.getName()))).getCenter().x,
				1e-8);
		ModifyLimb second = f.modify(robot, new TransformNR(70, 0, 90));
		List<CSG> secondCache = f.file.getCurrentState();
		assertPose(secondCache, stand, 70);
		assertEquals(70, f.file.getBounds(Collections.singletonList(named(secondCache, stand.getName()))).getCenter().x,
				1e-8);
		assertSame(original, f.file.getStateAtOperation(stand));
		assertSame(originalSupport, named(original, stand.getName()));
		assertPose(original, stand, 20);
		assertPose(firstCache, stand, 40);
		assertEquals(4, f.file.getOperations().size());

		int calls = stand.calls;
		f.file.back();
		assertFalse(first.isUndo());
		assertTrue(second.isUndo());
		assertEquals(calls, stand.calls);
		assertPose(f.file.getCurrentState(), stand, 40);
		assertSame(secondCache, f.file.getStateAtOperation(second));
		f.file.forward();
		assertPose(f.file.getCurrentState(), stand, 70);
		f.file.moveToOpIndex(1);
		assertPose(f.file.getCurrentState(), stand, 20);
		f.file.moveToOpIndex(3);
		assertPose(f.file.getCurrentState(), stand, 70);
		assertPose(firstCache, stand, 40);
		assertPose(original, stand, 20);
		assertEquals(calls, stand.calls);
		assertEquals(4, f.file.getOperations().size());
		f.assertHealthy();
	}

	@Test
	void repeatedModificationInstanceUsesItsExecutionPositionInsteadOfFirstOccurrence() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		List<Integer> positions = new ArrayList<>();
		ModifyLimb repeated = new ModifyLimb() {
			@Override
			public List<CSG> process(List<CSG> incoming) {
				positions.add(f.file.getExecutingOperationIndex(this).orElse(-1));
				return super.process(incoming);
			}
		};
		repeated.setBuilderName(robot.name);
		repeated.setLimb(robot.limb);
		repeated.setBase(new TransformNR(40, 0, 80));
		f.append(repeated);
		TinyStand stand = new TinyStand(robot);
		f.append(stand);
		f.append(repeated);
		assertEquals(Arrays.asList(1, 3), positions);
		assertEquals(2, stand.calls);
		assertPose(f.file.getCurrentState(), stand, 40);
		f.assertHealthy();
	}

	@Test
	void fullPartialReplayAndInitializationRestoreTheSavedMiddleCursor() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		TinyStand stand = new TinyStand(robot);
		f.append(stand);
		ModifyLimb first = f.modify(robot, new TransformNR(40, 0, 80));
		f.modify(robot, new TransformNR(70, 0, 90));
		f.file.back();
		f.file.regenerateAll().join();
		assertEquals(3, f.file.getCurrentIndex());
		assertEquals(40, robot.pose.getX(), 1e-8);
		assertPose(f.file.getCurrentState(), stand, 40);
		f.file.regenerateFrom(first).join();
		assertEquals(3, f.file.getCurrentIndex());
		assertPose(f.file.getCurrentState(), stand, 40);
		f.file.initialize();
		assertEquals(3, f.file.getCurrentIndex());
		assertEquals(40, robot.pose.getX(), 1e-8);
		assertPose(f.file.getCurrentState(), stand, 40);
		f.file.forward();
		assertPose(f.file.getCurrentState(), stand, 70);
		f.assertHealthy();
	}

	@Test
	void futureStandIsNotReprocessedAndOtherRobotsAreNotRefreshed() throws Exception {
		Fixture f = new Fixture(directory);
		Robot first = f.robot("first");
		Robot second = f.robot("second");
		TinyStand active = new TinyStand(first);
		TinyStand unrelated = new TinyStand(second);
		f.append(active);
		f.append(unrelated);
		f.modify(first, new TransformNR(40, 0, 80));
		assertEquals(2, active.calls);
		assertEquals(1, unrelated.calls);
		CSG otherOutput = named(f.file.getCurrentState(), unrelated.getName());
		f.file.back();
		assertEquals(1, unrelated.calls);
		assertEquals(centerX(otherOutput), centerX(named(f.file.getCurrentState(), unrelated.getName())), 1e-8);
		f.file.forward();
		TinyStand future = new TinyStand(first);
		f.append(future);
		int calls = future.calls;
		f.file.regenerateAll().join();
		assertEquals(calls + 1, future.calls);
		assertUnique(f.file.getCurrentState());
		f.assertHealthy();
	}

	@Test
	void refreshPreservesOutputPresentationWithoutMutatingEarlierObjects() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		TinyStand stand = new TinyStand(robot);
		f.append(stand);
		CSG old = named(f.file.getCurrentState(), stand.getName());
		old.setIsHide(true).setIsHole(true).setColor(Color.CORNFLOWERBLUE).setUserDefinedName("Edited support");
		f.modify(robot, new TransformNR(55, 0, 80));
		CSG refreshed = named(f.file.getCurrentState(), stand.getName());
		assertNotSame(old, refreshed);
		assertTrue(refreshed.isHide());
		assertTrue(refreshed.isHole());
		assertEquals(old.getColor(), refreshed.getColor());
		assertTrue(refreshed.isUserDefinedName());
		assertEquals(old.getUserDefinedName(), refreshed.getUserDefinedName());
		assertEquals(20, centerX(old), 1e-8);
		assertEquals(55, centerX(refreshed), 1e-8);
		assertUnique(f.file.getCurrentState());
		f.assertHealthy();
	}

	@Test
	void entirelyAndPartlyDeletedJigsAreNotResurrected() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		TinyStand stand = new TinyStand(robot);
		f.append(stand);
		String deleted = stand.getName() + "_1";
		f.append(new RemoveOutputs(Collections.singleton(deleted)));
		f.modify(robot, new TransformNR(40, 0, 80));
		assertFalse(names(f.file.getCurrentState()).contains(deleted));
		assertPose(f.file.getCurrentState(), stand, 40);
		f.file.back();
		assertFalse(names(f.file.getCurrentState()).contains(deleted));
		f.file.forward();
		f.append(new RemoveOutputs(new HashSet<>(stand.getNamesAddedInThisOperation())));
		int calls = stand.calls;
		f.modify(robot, new TransformNR(70, 0, 90));
		assertEquals(calls, stand.calls);
		assertTrue(Collections.disjoint(names(f.file.getCurrentState()), stand.getNamesAddedInThisOperation()));
		f.file.back();
		f.file.forward();
		assertEquals(calls, stand.calls);
		assertTrue(Collections.disjoint(names(f.file.getCurrentState()), stand.getNamesAddedInThisOperation()));
		f.assertHealthy();
	}

	@Test
	void realStandTransportsAsymmetricLocalControlsAndReloadedOwnership() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		CalibrationStand stand = new CalibrationStand().setRobotName(robot.name);
		stand.capturePin(robot.pin);
		f.append(stand);
		assertTrue(stand.getConnectionFailures().isEmpty(), stand.getConnectionFailures().toString());
		BezierLoftOperation loft = stand.getLofts().get(1);
		BezierEditor editor = loft.getEditor().get();
		Vector3d local = new Vector3d(3, 7, 11);
		loft.commitControlPoints(editor.getControlOne(), point(loft.getContact2(), local));
		List<CSG> before = f.file.getCurrentState();
		CSG oldCone = named(before, stand.getName() + "_3");
		TransformNR rotated = TransformFactory.csgToNR(new Transform().translate(40, 10, 85).rotY(35).rotZ(60));
		ModifyLimb modification = f.modify(robot, rotated);
		assertTrue(stand.getConnectionFailures().isEmpty(), stand.getConnectionFailures().toString());
		assertVector(point(loft.getContact2(), local), editor.getControlTwo());
		assertVector(point(CalibrationStandGeometry.coneBack(rotated), new Vector3d(0, 0, 0)), editor.getEndPoint());
		CSG newCone = named(f.file.getCurrentState(), stand.getName() + "_3");
		assertNotSame(oldCone, newCone);
		assertTrue(Math.abs(centerX(oldCone) - centerX(newCone)) > 1);
		assertSame(oldCone, named(before, stand.getName() + "_3"));
		byte[] savedControls = Files.readAllBytes(loft.getFile().toPath());
		f.file.back();
		assertVector(point(loft.getContact2(), local), editor.getControlTwo());
		assertArrayEquals(savedControls, Files.readAllBytes(loft.getFile().toPath()));
		f.file.forward();
		assertVector(point(loft.getContact2(), local), editor.getControlTwo());
		f.file.moveToOpIndex(0);
		f.file.forward();
		assertVector(point(CalibrationStandGeometry.coneBack(robot.initial), new Vector3d(0, 0, 0)),
				editor.getEndPoint());
		assertVector(point(loft.getContact2(), local), editor.getControlTwo());
		f.file.forward();
		assertVector(point(CalibrationStandGeometry.coneBack(rotated), new Vector3d(0, 0, 0)), editor.getEndPoint());
		assertArrayEquals(savedControls, Files.readAllBytes(loft.getFile().toPath()));

		Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation()
				.registerTypeAdapterFactory(new CaDoodleJsonOperationAdapterFactory()).create();
		JsonObject json = gson.toJsonTree(stand, CaDoodleOperation.class).getAsJsonObject();
		assertFalse(json.getAsJsonObject("data").has("na"));
		CalibrationStand loaded = (CalibrationStand) gson.fromJson(json, CaDoodleOperation.class);
		assertTrue(loaded.getNamesAddedInThisOperation().isEmpty());
		assertTrue(loaded.getOwnedOutputNames().containsAll(stand.getNamesAddedInThisOperation()));
		loaded.setCaDoodleFile(f.file);
		f.file.getOperations().set(1, loaded);
		List<CSG> frozen = f.file.getCurrentState();
		List<CSG> refreshed = CalibrationStandRefresh.afterModification(f.file, modification, frozen);
		assertEquals(names(frozen), names(refreshed));
		assertUnique(refreshed);
		assertNotSame(named(frozen, stand.getName()), named(refreshed, stand.getName()));
		BezierLoftOperation restoredLoft = loaded.getLofts().get(1);
		assertVector(point(restoredLoft.getContact2(), local), restoredLoft.getEditor().get().getControlTwo());
		assertTrue(loaded.getConnectionFailures().isEmpty(), loaded.getConnectionFailures().toString());
		f.assertHealthy();
	}

	@Test
	void aConnectionRecoversAfterAFailedRegenerationRatherThanBeingTreatedAsDeleted() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		CalibrationStand stand = new CalibrationStand().setRobotName(robot.name);
		stand.capturePin(robot.pin);
		f.append(stand);
		BezierLoftOperation loft = spy(stand.getLofts().get(1));
		AtomicBoolean fail = new AtomicBoolean(true);
		doAnswer(invocation -> {
			if (fail.get())
				throw new IllegalArgumentException("Injected connection failure");
			return invocation.callRealMethod();
		}).when(loft).process(anyList());
		java.lang.reflect.Field connections = CalibrationStand.class.getDeclaredField("connections");
		connections.setAccessible(true);
		@SuppressWarnings("unchecked")
		Map<String, BezierLoftOperation> curves = (Map<String, BezierLoftOperation>) connections.get(stand);
		curves.put("limb:leg", loft);
		f.modify(robot, new TransformNR(40, 0, 80));
		assertFalse(names(f.file.getCurrentState()).contains(loft.getName()));
		assertTrue(stand.getConnectionFailures().containsKey("limb:leg"));
		fail.set(false);
		f.modify(robot, new TransformNR(60, 0, 85));
		assertTrue(stand.getConnectionFailures().isEmpty());
		assertTrue(names(f.file.getCurrentState()).contains(loft.getName()));
		f.append(new RemoveOutputs(Collections.singleton(loft.getName())));
		fail.set(true);
		f.modify(robot, new TransformNR(50, 0, 80));
		fail.set(false);
		f.modify(robot, new TransformNR(60, 0, 85));
		assertTrue(stand.getConnectionFailures().isEmpty());
		assertFalse(names(f.file.getCurrentState()).contains(loft.getName()));
		f.assertHealthy();
	}

	@Test
	void cachedJigsWaitForTheirLiveRobotBeforeRefreshing() throws Exception {
		Fixture f = new Fixture(directory);
		Robot robot = f.robot("robot");
		TinyStand stand = new TinyStand(robot);
		f.append(stand);
		List<CSG> snapshot = f.file.getCurrentState();
		int calls = stand.calls;
		f.file.getRobots().remove(robot.name);
		assertSame(snapshot, CalibrationStandRefresh.atCurrentPose(f.file, snapshot));
		assertEquals(calls, stand.calls);
	}

	private static Vector3d point(TransformNR frame, Vector3d local) {
		return local.transformed(TransformFactory.nrToCSG(frame));
	}

	private static void assertVector(Vector3d expected, Vector3d actual) {
		assertEquals(0, expected.minus(actual).magnitude(), 1e-5);
	}

	private static CSG named(List<CSG> state, String name) {
		return state.stream().filter(shape -> name.equals(shape.getName())).findFirst()
				.orElseThrow(() -> new AssertionError("Missing output " + name));
	}

	private static double centerX(CSG shape) {
		return (shape.getMinX() + shape.getMaxX()) / 2;
	}

	private static Set<String> names(List<CSG> state) {
		Set<String> names = new HashSet<>();
		for (CSG shape : state)
			names.add(shape.getName());
		return names;
	}

	private static void assertUnique(List<CSG> state) {
		assertEquals(state.size(), names(state).size());
	}

	private static void assertPose(List<CSG> state, CalibrationStand stand, double x) {
		assertEquals(x, centerX(named(state, stand.getName())), 1e-8);
		assertUnique(state);
	}

	private static final class Fixture {
		final CaDoodleFile file;
		final ICadoodleSaveStatusUpdate status = mock(ICadoodleSaveStatusUpdate.class);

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
			file.setSelf(directory.resolve("project.doodle").toFile());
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
			assertHealthy();
		}

		ModifyLimb modify(Robot robot, TransformNR pose) throws Exception {
			ModifyLimb modification = new ModifyLimb();
			modification.setBuilderName(robot.name);
			modification.setLimb(robot.limb);
			modification.setBase(pose);
			append(modification);
			return modification;
		}

		void assertHealthy() {
			verify(status, never()).onFailure(any(Throwable.class));
		}
	}

	private static final class Robot extends CaDoodleOperation {
		final String name;
		final DHParameterKinematics limb = mock(DHParameterKinematics.class);
		final List<ModifyLimb> modifications = new ArrayList<>();
		final TransformNR initial = new TransformNR(20, 0, 65);
		final CSG pin = new Cylinder(3.2, 3.2, 15.2, 24).toCSG().movez(-7.6);
		final List<CSG> parts;
		TransformNR pose = initial.copy();

		Robot(CaDoodleFile file, String name) throws Exception {
			this.name = name;
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			MobileBase base = mock(MobileBase.class);
			MobileBaseCadManager manager = mock(MobileBaseCadManager.class);
			when(builder.getMobileBase()).thenReturn(base);
			when(builder.getCadManager()).thenReturn(manager);
			when(base.getLimbByName("leg")).thenReturn(limb);
			when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
			when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
			TransformNR root = TransformFactory.csgToNR(new Transform().translate(-20, 0, 65).rotX(180));
			when(base.getRobotToFiducialTransform()).thenReturn(root);
			when(limb.getScriptingName()).thenReturn("leg");
			when(limb.getCurrentTaskSpaceTransform()).thenAnswer(invocation -> pose.copy());
			when(limb.getRobotToFiducialTransform()).thenAnswer(invocation -> pose.copy());
			when(limb.getCurrentJointSpaceTarget()).thenReturn(new double[0]);
			when(limb.getDhChain()).thenReturn(new DHChain(limb));
			doAnswer(invocation -> {
				ModifyLimb modification = (ModifyLimb) invocation.getArguments()[0];
				if (!modifications.contains(modification))
					modifications.add(modification);
				return null;
			}).when(builder).addModification(any(ModifyLimb.class));
			doAnswer(invocation -> {
				pose = initial.copy();
				for (ModifyLimb modification : modifications)
					if (!modification.isUndo()) {
						modification.applyKinematics(false, new double[0]);
						pose = modification.getBaseForReplay(false).copy();
					}
				return null;
			}).when(builder).build(any());
			file.getRobots().put(name, builder);
			CSG body = new Cube(80, 60, 10).toCSG().setName(name + "-body").setMobileBaseName(name);
			CSG marker = RobotFiducialGeometry.capture(Arrays.asList(pin, pin.movex(8), pin.movey(8)))
					.createHole(name + "-marker", name);
			Affine affine = new Affine();
			TransformFactory.nrToAffine(root, affine);
			marker.setManipulator(affine);
			parts = Arrays.asList(body, marker);
		}

		@Override
		public String getType() {
			return "test robot";
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			modifications.clear();
			pose = initial.copy();
			List<CSG> result = new ArrayList<>(incoming);
			result.addAll(parts);
			return result;
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return new ArrayList<>(names(parts));
		}
	}

	private static final class TinyStand extends CalibrationStand {
		final Robot robot;
		int calls;

		TinyStand(Robot robot) {
			this.robot = robot;
			setRobotName(robot.name);
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			calls++;
			na.clear();
			List<CSG> result = new ArrayList<>(incoming);
			for (String output : Arrays.asList(getName(), getName() + "_1")) {
				addNameInThisOperation(output);
				result.add(new Cube(1).toCSG().movex(robot.pose.getX()).setName(output));
			}
			recordGeneratedOutputs(result);
			return result;
		}
	}

	private static final class RemoveOutputs extends CaDoodleOperation {
		final Set<String> removed;

		RemoveOutputs(Set<String> removed) {
			this.removed = removed;
		}

		@Override
		public String getType() {
			return "test remove outputs";
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			List<CSG> result = new ArrayList<>();
			for (CSG shape : incoming)
				if (!removed.contains(shape.getName()))
					result.add(shape);
			return result;
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Collections.emptyList();
		}
	}
}
