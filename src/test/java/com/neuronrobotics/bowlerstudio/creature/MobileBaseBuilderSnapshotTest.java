package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

class MobileBaseBuilderSnapshotTest {
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@TempDir
	Path directory;

	private CaDoodleFile project(String name) {
		return new CaDoodleFile().setSelf(directory.resolve(name).resolve("project.doodle").toFile());
	}

	private MobileBaseBuilder builder(CaDoodleFile file, String source) {
		MobileBase base = new MobileBase();
		base.setScriptingName("robot");
		return MobileBaseBuilder.restoreSnapshot(file, base, "robot", source, "robot.xml", new LinkedHashMap<>(),
				new ArrayList<CaDoodleOperation>());
	}

	private AddRobotController controller(int channels) {
		ControllerOption option = new ControllerOption();
		option.provides = new ControllerFeatures();
		option.provides.servoChannels = channels;
		option.consumes = new ControllerFeatures();
		return new AddRobotController().setController(option);
	}

	private MobileBaseBuilderSnapshot roundTrip(MobileBaseBuilderSnapshot snapshot) {
		return JSON.fromJson(JSON.toJson(snapshot), MobileBaseBuilderSnapshot.class);
	}

	@Test
	void stagesDeepControllerStateAndRelocatesLocalSourcesWithoutPublishing() {
		CaDoodleFile file = project("temp/frozen-builder-old");
		MobileBaseBuilder builder = builder(file, file.getSelf().getParent());
		AddRobotController controller = controller(8);
		controller.getUnallocatedProvides().servoChannels = 3;
		builder.addController(controller);
		builder.reserveDeviceChannel("controller", 2);
		file.getOperations().add(controller);
		MobileBaseBuilderSnapshot snapshot = roundTrip(MobileBaseBuilderSnapshot.capture(builder, file, 1));
		String frozen = JSON.toJson(snapshot);
		controller.getController().provides.servoChannels = 99;
		controller.getUnallocatedProvides().servoChannels = 7;
		builder.reserveDeviceChannel("controller", 7);
		file.setSelf(directory.resolve("relocated/project.doodle").toFile());
		MobileBase parsed = new MobileBase();
		MobileBaseBuilderSnapshot.Restored restored = snapshot.restore(file, parsed);
		AddRobotController copy = restored.getBuilder().getControllers().get(0);
		assertNotSame(controller, copy);
		assertSame(copy, restored.getTimelineOperations().get(0));
		assertSame(file, copy.getCaDoodleFile());
		assertSame(controller, file.getOperations().get(0));
		assertTrue(file.getRobots().isEmpty());
		assertEquals(8, restored.getBuilder().getCapibilities().getServoChannels());
		assertEquals(3, copy.getUnallocatedProvides().getServoChannels());
		assertEquals(file.getSelf().getParent(), parsed.getGitSelfSource()[0]);
		assertEquals("robot.xml", parsed.getGitSelfSource()[1]);
		assertEquals("robot", restored.getBuilder().snapshotName());
		assertFalse(restored.getBuilder().snapshotChannels().get("controller").containsKey(7));
		copy.getController().provides.servoChannels = 1;
		assertEquals(frozen, JSON.toJson(snapshot));
		assertEquals(8, snapshot.restore(file, new MobileBase()).getBuilder().getCapibilities().getServoChannels());
		assertThrows(UnsupportedOperationException.class, () -> restored.getTimelineOperations().clear());
	}

	@Test
	void preservesDetachedOrderRepeatedTimelineIdentityAndBoundary() {
		CaDoodleFile file = project("temp/frozen-builder");
		MobileBaseBuilder builder = builder(file, "https://example.com/robot.git");
		AddRobotController detached = controller(2);
		AddRobotController prefix = controller(3);
		AddRobotController suffix = controller(4);
		builder.addController(detached);
		builder.addController(suffix);
		builder.addController(prefix);
		file.getOperations().addAll(Arrays.asList(prefix, prefix, suffix));
		MobileBaseBuilderSnapshot snapshot = roundTrip(MobileBaseBuilderSnapshot.capture(builder, file, 2));
		assertTrue(JSON.toJson(snapshot).contains("DETACHED"));
		MobileBase parsed = new MobileBase();
		MobileBaseBuilderSnapshot.Restored restored = snapshot.restore(file, parsed);
		assertEquals(2, restored.getBuilder().getControllers().size());
		assertEquals(detached.getName(), restored.getBuilder().getControllers().get(0).getName());
		assertEquals(prefix.getName(), restored.getBuilder().getControllers().get(1).getName());
		assertSame(restored.getTimelineOperations().get(0), restored.getTimelineOperations().get(1));
		assertEquals(5, restored.getBuilder().getCapibilities().getServoChannels());
		assertEquals("https://example.com/robot.git", parsed.getGitSelfSource()[0]);
	}

	@Test
	void bindsExistingLimbAndPreservesFlagsAndAllocationPayload() {
		CaDoodleFile file = project("temp/frozen-builder");
		MobileBaseBuilder builder = builder(file, file.getSelf().getParent());
		LimbOption option = JSON.fromJson("{\"type\":\"arm\",\"consumes\":{\"servoChannels\":1},\"provides\":{}}",
				LimbOption.class);
		AddRobotLimb limb = new AddRobotLimb().setLimb(option);
		limb.forceLoad = true;
		limb.getActuatorIndexOrder().add(6);
		limb.getUnallocatedNeeds().servoChannels = 0;
		builder.operations.add(limb);
		ModifyLimb modification = new ModifyLimb();
		modification.setUndo(true);
		builder.addModification(modification);
		file.getOperations().addAll(Arrays.asList(limb, modification));
		MobileBaseBuilderSnapshot snapshot = roundTrip(MobileBaseBuilderSnapshot.capture(builder, file, 2));
		MobileBase parsed = new MobileBase();
		DHParameterKinematics kin = new DHParameterKinematics();
		kin.setScriptingName(limb.getName());
		parsed.getAppendages().add(kin);
		MobileBaseBuilderSnapshot.Restored restored = snapshot.restore(file, parsed);
		AddRobotLimb copy = restored.getBuilder().getLimbs().get(0);
		assertSame(kin, copy.getKinematics());
		assertEquals(1, parsed.getAppendages().size());
		assertTrue(copy.forceLoad);
		assertEquals(Arrays.asList(6), copy.getActuatorIndexOrder());
		assertEquals(0, copy.getUnallocatedNeeds().getServoChannels());
		assertTrue(((ModifyLimb) restored.getTimelineOperations().get(1)).isUndo());
		assertThrows(IllegalArgumentException.class, () -> snapshot.restore(file, new MobileBase()));
	}

	@Test
	void rejectsInvalidVersionReferencesAndUnsupportedOperationsWithoutPublishing() {
		CaDoodleFile file = project("temp/frozen-builder");
		MobileBaseBuilder builder = builder(file, file.getSelf().getParent());
		AddRobotController controller = controller(1);
		builder.addController(controller);
		file.getOperations().add(controller);
		MobileBaseBuilderSnapshot snapshot = MobileBaseBuilderSnapshot.capture(builder, file, 1);
		JsonObject invalid = JSON.toJsonTree(snapshot).getAsJsonObject();
		invalid.addProperty("version", 99);
		assertThrows(IllegalArgumentException.class,
				() -> JSON.fromJson(invalid, MobileBaseBuilderSnapshot.class).restore(file, new MobileBase()));
		invalid.addProperty("version", 1);
		invalid.getAsJsonArray("operations").get(0).getAsJsonObject().getAsJsonArray("timelineIndices").add(0);
		assertThrows(IllegalArgumentException.class,
				() -> JSON.fromJson(invalid, MobileBaseBuilderSnapshot.class).restore(file, new MobileBase()));
		assertSame(controller, file.getOperations().get(0));
		assertTrue(file.getRobots().isEmpty());
		assertThrows(IllegalArgumentException.class, () -> MobileBaseBuilderSnapshot.capture(builder, file, 2));
		builder.operations.add(new MakeRobot());
		assertThrows(IllegalArgumentException.class, () -> MobileBaseBuilderSnapshot.capture(builder, file, 1));
	}

	@Test
	void preservesSourceFilenameWhenItDiffersFromTheRobotName() {
		CaDoodleFile file = project("temp/frozen-source");
		MobileBase original = new MobileBase();
		original.setScriptingName("model-name");
		original.setGitSelfSource(new String[]{"https://example.com/robots.git", "models/original.xml"});
		MobileBaseBuilder builder = new MobileBaseBuilder(file.getCsgDBinstance(), original);
		MobileBaseBuilderSnapshot snapshot = roundTrip(MobileBaseBuilderSnapshot.capture(builder, file, 0));
		MobileBase parsed = new MobileBase();
		parsed.setScriptingName("model-name");
		snapshot.restore(file, parsed);
		assertArrayEquals(original.getGitSelfSource(), parsed.getGitSelfSource());
	}

	@Test
	void preservesFiducialRegistrationAndUndoStateWithoutReplayingIt() {
		CaDoodleFile file = project("temp/frozen-fiducial");
		MobileBaseBuilder builder = builder(file, file.getSelf().getParent());
		SetRobotFiducial fiducial = new SetRobotFiducial().setRobotName("robot")
				.setLocation(new com.neuronrobotics.sdk.addons.kinematics.math.TransformNR(12, 34, 56));
		fiducial.restoreUndoState(true);
		builder.addFiducial(fiducial);
		file.getOperations().add(fiducial);
		MobileBaseBuilderSnapshot snapshot = roundTrip(MobileBaseBuilderSnapshot.capture(builder, file, 1));
		MobileBase parsed = new MobileBase();
		MobileBaseBuilderSnapshot.Restored restored = snapshot.restore(file, parsed);
		SetRobotFiducial copy = (SetRobotFiducial) restored.getTimelineOperations().get(0);
		assertSame(copy, restored.getBuilder().operations.get(0));
		assertSame(file, copy.getCaDoodleFile());
		assertTrue(copy.isUndo());
		assertEquals("robot", copy.getRobotName());
		assertEquals(12, copy.getLocation().getX(), 0);
		assertEquals(0, parsed.getRobotToFiducialTransform().getX(), 0);
		assertSame(fiducial, file.getOperations().get(0));
	}

	@Test
	void creatorUsesExplicitlyRestoredBuilderWithoutLazyCreation() {
		CaDoodleFile file = project("temp/frozen-builder");
		MobileBaseBuilder builder = builder(file, file.getSelf().getParent());
		MakeRobot creator = new MakeRobot();
		creator.restoreBuilder(builder);
		assertSame(builder, creator.getBuilder());
		assertThrows(NullPointerException.class, () -> creator.restoreBuilder(null));
	}
}
