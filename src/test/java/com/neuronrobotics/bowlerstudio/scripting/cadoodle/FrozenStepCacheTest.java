package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.ImagePorviderInterface;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.RobotKinematicFrames;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.scene.image.WritableImage;
import javafx.scene.transform.Affine;

class FrozenStepCacheTest extends JavaFxTest {
	private static final Gson FIELDS = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation()
			.registerTypeAdapterFactory(new CaDoodleJsonOperationAdapterFactory()).create();
	@TempDir
	Path directory;

	@Test
	void frozenBoundaryRestoresItsOwnRobotXmlBuilderStateAndObjectFramesAfterRelocation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(directory.resolve("original"));
			f.remember(1, Collections.singletonList(f.body));
			f.builder.addController(f.controller);
			f.controller.addNameInThisOperation("controller-part");
			// Deliberately stale render position; XML defines the frame.
			f.root.setTx(-999);
			f.remember(2, Arrays.asList(f.body, f.controllerPart));
			f.controller.setController(option(99));
			f.base.setGlobalToFiducialTransform(new TransformNR(400, 500, 600), false);
			f.root.setTx(999);
			f.remember(3, Arrays.asList(f.body, f.controllerPart));
			f.file.setFrozenIndex(2);
			Path folder = generation(f.file.getSelf().toPath().getParent());
			assertTrue(Files.isRegularFile(folder.resolve("robot-0.xml")));
			JsonObject mapping = new JsonParser().parse(read(folder.resolve("robot-frames.json"))).getAsJsonObject();
			JsonObject frameMapping = mapping.getAsJsonObject("objectFrames");
			assertEquals(2, frameMapping.getAsJsonObject("bindings").entrySet().size());
			assertEquals("BASE",
					frameMapping.getAsJsonObject("bindings").getAsJsonObject("body").get("kind").getAsString());
			assertFalse(frameMapping.has("frames"));
			assertFalse(frameMapping.has("poses"));
			assertEquals(1, mapping.getAsJsonArray("robots").size());
			assertTrue(mapping.getAsJsonArray("robots").get(0).getAsJsonObject().getAsJsonObject("builder")
					.getAsJsonArray("operations").size() > 0);
			Path relocated = directory.resolve("relocated");
			copyTree(f.file.getSelf().toPath().getParent(), relocated);
			OfflineFile loaded = reload(f.file, relocated.resolve("project.doodle"));
			List<CSG> restored = loaded.getFrozenCache().get();
			MobileBaseBuilder builder = loaded.getRobots().get("robot");
			assertNotSame(f.base, builder.getMobileBase());
			assertSame(builder, ((MakeRobot) loaded.getOperations().get(0)).getBuilder());
			assertSame(builder.getControllers().get(0), loaded.getOperations().get(1));
			assertEquals(8, builder.getCapibilities().getServoChannels());
			assertEquals(Collections.singletonList("controller-part"),
					builder.getControllers().get(0).getNamesAddedInThisOperation());
			assertEquals(relocated.toAbsolutePath().toString(), builder.getMobileBase().getGitSelfSource()[0]);
			assertEquals(12, builder.getMobileBase().getFiducialToGlobalTransform().getX(), 1e-8);
			assertSame(builder.getMobileBase().getRootListener(), restored.get(0).getManipulator());
			assertSame(restored.get(0).getManipulator(), restored.get(1).getManipulator());
			assertEquals(f.frozenRoot.getTx(), restored.get(0).getManipulator().getTx(), 1e-8);
			((Affine) builder.getMobileBase().getRootListener()).setTx(42);
			assertEquals(42, restored.get(0).getManipulator().getTx(), 0);
			assertEquals(42, restored.get(1).getManipulator().getTx(), 0);
			assertEquals(1, loaded.runtimeInitializations);
		});
	}

	@Test
	void frozenLimbRegistrationAndItsPartsReconnectToTheXmlDefinedLink() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(directory.resolve("limb"));
			String bus = "frozen-cache-bus-" + java.util.UUID.randomUUID();
			try {
				org.w3c.dom.Document document = javax.xml.parsers.DocumentBuilderFactory.newInstance()
						.newDocumentBuilder()
						.parse(new java.io.File("src/test/resources/robot-options/defaultarm.xml"));
				for (String tag : new String[]{"cadEngine", "kinematics"}) {
					org.w3c.dom.NodeList nodes = document.getElementsByTagName(tag);
					while (nodes.getLength() > 0)
						nodes.item(0).getParentNode().removeChild(nodes.item(0));
				}
				org.w3c.dom.NodeList links = document.getElementsByTagName("link");
				while (links.getLength() > 1)
					links.item(1).getParentNode().removeChild(links.item(1));
				document.getElementsByTagName("deviceName").item(0).setTextContent(bus);
				DHParameterKinematics limb = new DHParameterKinematics(null,
						(org.w3c.dom.Element) document.getElementsByTagName("appendage").item(0));
				limb.setScriptingName("left-arm");
				f.base.getAppendages().add(limb);
				AddRobotLimb added = FIELDS.fromJson("{name:'left-arm',builderName:'robot',"
						+ "limb:{type:'arm',provides:{},consumes:{servoChannels:1}}}", AddRobotLimb.class);
				added.setKinematics(limb);
				added.setCaDoodleFile(f.file);
				added.getActuatorIndexOrder().add(11);
				added.addNameInThisOperation("arm-part");
				f.file.getOperations().add(2, added);
				f.controller.setController(option(16));
				f.builder.addController(f.controller);
				f.builder.addLimb(added, true);
				f.builder.reserveDeviceChannel(bus, 11);
				RobotKinematicFrames.initialize(f.base);
				CSG part = new Cube(1).toCSG().setName("arm-part").setMobileBaseName("robot").setLimbName("left-arm")
						.setManipulator((Affine) limb.getAbstractLink(0).getGlobalPositionListener());
				f.remember(3, Arrays.asList(f.body, f.controllerPart, part));
				limb.getDhLink(0).setRadius(500);
				f.file.setFrozenIndex(3);
				OfflineFile loaded = reload(f.file, f.file.getSelf().toPath());
				List<CSG> objects = loaded.getFrozenCache().get();
				MobileBaseBuilder builder = loaded.getRobots().get("robot");
				DHParameterKinematics restored = builder.getMobileBase().getLimbByName("left-arm");
				assertEquals(60, restored.getDhLink(0).getRadius(), 0);
				assertSame(restored, builder.getLimbs().get(0).getKinematics());
				assertSame(builder.getLimbs().get(0), loaded.getOperations().get(2));
				assertEquals(Arrays.asList(11), builder.getLimbs().get(0).getActuatorIndexOrder());
				assertEquals(15, builder.getCapibilities().getServoChannels());
				assertSame(restored.getAbstractLink(0).getGlobalPositionListener(), objects.get(2).getManipulator());
				assertSame(restored.getDhLink(0).getListener(), objects.get(2).getManipulator());
			} finally {
				Object device = com.neuronrobotics.sdk.common.DeviceManager.getSpecificDevice(bus);
				if (device instanceof com.neuronrobotics.sdk.common.BowlerAbstractDevice) {
					com.neuronrobotics.sdk.common.BowlerAbstractDevice owned = (com.neuronrobotics.sdk.common.BowlerAbstractDevice) device;
					owned.disconnect();
					com.neuronrobotics.sdk.common.DeviceManager.remove(owned);
				}
			}
		});
	}

	@Test
	void initializeUsesFrozenRobotsBeforeProcessingTheSuffix() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(directory.resolve("initialize"));
			f.builder.addController(f.controller);
			f.remember(2, Arrays.asList(f.body, f.controllerPart));
			f.file.setCurrentIndex(3);
			f.file.setFrozenIndex(2);
			OfflineFile loaded = reload(f.file, f.file.getSelf().toPath());
			Field engine = CaDoodleFile.class.getDeclaredField("imageEngine");
			engine.setAccessible(true);
			Object previous = engine.get(null);
			ImagePorviderInterface images = mock(ImagePorviderInterface.class);
			when(images.get(any(), any(), any())).thenReturn(new WritableImage(1, 1));
			try {
				CaDoodleFile.setImageEngine(images);
				ICadoodleSaveStatusUpdate status = mock(ICadoodleSaveStatusUpdate.class);
				loaded.setSaveUpdate(status);
				loaded.initialize();
				verify(status, never()).onFailure(any(Throwable.class));
				assertEquals(3, loaded.getCurrentIndex());
				assertEquals(2, loaded.getCurrentState().size());
				assertEquals(8, loaded.getRobots().get("robot").getCapibilities().getServoChannels());
				assertSame(loaded.getRobots().get("robot").getMobileBase().getRootListener(),
						loaded.getCurrentState().get(0).getManipulator());
			} finally {
				engine.set(null, previous);
			}
		});
	}

	@Test
	void refreezingAndUnfreezingOwnOnlyTheirCheckpointFiles() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(directory.resolve("ownership"));
			List<CSG> objects = Collections.singletonList(f.body);
			FrozenRobotSnapshot snapshot = FrozenRobotSnapshot.capture(f.file, objects, 1);
			Path first = directory.resolve("first.csglist"), second = directory.resolve("second.csglist");
			FrozenStepCache.write(first.toFile(), 1, objects, snapshot);
			FrozenStepCache.write(second.toFile(), 1, objects, snapshot);
			FrozenStepCache.write(first.toFile(), 1, objects, snapshot);
			assertEquals(1, FrozenStepCache.read(first.toFile(), 1).objects.size());
			assertEquals(1, FrozenStepCache.read(second.toFile(), 1).objects.size());
			FrozenStepCache.delete(first.toFile(), 1);
			assertFalse(Files.exists(first));
			assertEquals(1, FrozenStepCache.read(second.toFile(), 1).objects.size());
			f.remember(1, objects);
			f.file.setFrozenIndex(1);
			Path bundle = generation(f.file.getSelf().toPath().getParent());
			f.file.clearFrozenIndex(1);
			assertEquals(-1, f.file.getFrozenIndex());
			assertFalse(Files.exists(bundle));
			assertFalse(f.file.getFrozenCache().isPresent());
		});
	}

	@Test
	void failedSerializationPreservesThePreviousCompleteSnapshot() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(directory.resolve("atomic"));
			List<CSG> objects = Collections.singletonList(f.body);
			FrozenRobotSnapshot snapshot = FrozenRobotSnapshot.capture(f.file, objects, 1);
			Path cache = directory.resolve("atomic.csglist");
			FrozenStepCache.write(cache.toFile(), 1, objects, snapshot);
			byte[] previous = Files.readAllBytes(cache);
			CSG invalid = new Cube(1).toCSG();
			invalid.getStorage().set("nonserializable", new Object());
			assertThrows(java.io.NotSerializableException.class,
					() -> FrozenStepCache.write(cache.toFile(), 1, Collections.singletonList(invalid), snapshot));
			assertArrayEquals(previous, Files.readAllBytes(cache));
			assertEquals("body", FrozenStepCache.read(cache.toFile(), 1).objects.get(0).getName());
		});
	}

	@Test
	void missingXmlOrInvalidMappingCannotPublishPartialRobotState() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(directory.resolve("invalid"));
			f.remember(1, Collections.singletonList(f.body));
			f.file.setFrozenIndex(1);
			Path folder = generation(f.file.getSelf().toPath().getParent());
			OfflineFile loaded = reload(f.file, f.file.getSelf().toPath());
			Path mappingFile = folder.resolve("robot-frames.json");
			String good = read(mappingFile);
			JsonObject bad = new JsonParser().parse(good).getAsJsonObject();
			bad.getAsJsonObject("objectFrames").getAsJsonObject("bindings").getAsJsonObject("body").addProperty("robot",
					"missing-robot");
			Files.write(mappingFile, bad.toString().getBytes(StandardCharsets.UTF_8));
			assertFalse(loaded.getFrozenCache().isPresent());
			assertTrue(loaded.getRobots().isEmpty());
			assertEquals(0, loaded.runtimeInitializations);
			Files.write(mappingFile, good.getBytes(StandardCharsets.UTF_8));
			Files.delete(folder.resolve("robot-0.xml"));
			assertFalse(loaded.getFrozenCache().isPresent());
			assertTrue(loaded.getRobots().isEmpty());
		});
	}

	@Test
	void legacyGeometryLoadsButLegacyRobotCachesRequireReplay() throws Exception {
		onFx(() -> {
			OfflineFile plain = new OfflineFile();
			plain.setSelf(directory.resolve("plain.doodle").toFile());
			plain.getOperations().addAll(Arrays.asList(new ModelNotes(), new ModelNotes()));
			plain.setCurrentIndex(1);
			remember(plain, 1, Collections.singletonList(new Cube(1).toCSG().setName("plain")));
			plain.setFrozenIndex(1);
			Path cache = cacheFile(plain, 1);
			try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(cache))) {
				out.writeObject(new ArrayList<>(Collections.singletonList(new Cube(1).toCSG().setName("legacy"))));
			}
			assertEquals("legacy", reload(plain, plain.getSelf().toPath()).getFrozenCache().get().get(0).getName());
			Fixture robot = new Fixture(directory.resolve("legacy-robot"));
			robot.remember(1, Collections.singletonList(robot.body));
			robot.file.setFrozenIndex(1);
			try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(cacheFile(robot.file, 1)))) {
				out.writeObject(new ArrayList<>(Collections.singletonList(robot.body)));
			}
			OfflineFile loaded = reload(robot.file, robot.file.getSelf().toPath());
			assertFalse(loaded.getFrozenCache().isPresent());
			assertTrue(loaded.getRobots().isEmpty());
		});
	}

	private static final class OfflineFile extends CaDoodleFile {
		int runtimeInitializations;
		@Override
		protected void initializeFrozenRobotRuntimes() {
			runtimeInitializations++;
		}
	}

	private static final class Fixture {
		final OfflineFile file = new OfflineFile();
		final MakeRobot make = FIELDS.fromJson("{name:'robot'}", MakeRobot.class);
		final AddRobotController controller = FIELDS.fromJson("{name:'controller',builderName:'robot'}",
				AddRobotController.class);
		final MobileBaseBuilder builder;
		final MobileBase base;
		final Affine root;
		final Affine frozenRoot;
		final CSG body;
		final CSG controllerPart;

		Fixture(Path directory) throws Exception {
			Files.createDirectories(directory);
			file.setSelf(directory.resolve("project.doodle").toFile());
			builder = new MobileBaseBuilder(file.getCsgDBinstance(), directory.toAbsolutePath().toString(),
					"robot.xml");
			base = builder.getMobileBase();
			base.setGlobalToFiducialTransform(new TransformNR(12, -4, 6), false);
			base.setRobotToFiducialTransform(new TransformNR(3, 5, 7, RotationNR.getRotationZ(20)));
			root = TransformFactory
					.nrToAffine(base.getFiducialToGlobalTransform().times(base.getRobotToFiducialTransform()));
			frozenRoot = new Affine(root);
			base.setRootListener(root);
			body = new Cube(2).toCSG().setName("body").setMobileBaseName("robot").setManipulator(root);
			controllerPart = new Cube(1).toCSG().setName("controller-part").setMobileBaseName("robot")
					.setManipulator(root);
			make.restoreBuilder(builder);
			controller.setController(option(8));
			file.getRobots().put("robot", builder);
			file.getOperations().addAll(Arrays.asList(make, controller, new ModelNotes()));
			for (CaDoodleOperation operation : file.getOperations())
				operation.setCaDoodleFile(file);
		}

		void remember(int boundary, List<CSG> objects) throws Exception {
			FrozenStepCacheTest.remember(file, boundary, objects);
		}
	}

	private static ControllerOption option(int channels) {
		return FIELDS.fromJson(
				"{provides:{servoChannels:" + channels + "},consumes:{},vitaminType:[],vitaminSize:[],vitaminPose:[]}",
				ControllerOption.class);
	}

	private static void remember(CaDoodleFile file, int boundary, List<CSG> objects) throws Exception {
		file.setCurrentIndex(boundary);
		Method store = CaDoodleFile.class.getDeclaredMethod("storeResultInCache", CaDoodleOperation.class, List.class,
				int.class);
		store.setAccessible(true);
		store.invoke(file, file.getOperations().get(boundary - 1), objects, boundary);
	}

	private static OfflineFile reload(CaDoodleFile file, Path location) {
		OfflineFile loaded = JSON.fromJson(file.toJson(), OfflineFile.class);
		loaded.setSelf(location.toFile());
		return loaded;
	}

	private static Path cacheFile(CaDoodleFile file, int boundary) throws Exception {
		Method method = CaDoodleFile.class.getDeclaredMethod("toOperationCacheFile", CaDoodleOperation.class);
		method.setAccessible(true);
		return ((java.io.File) method.invoke(file, file.getOperations().get(boundary))).toPath();
	}

	private static Path generation(Path parent) throws Exception {
		try (Stream<Path> files = Files.list(parent)) {
			List<Path> directories = files.filter(Files::isDirectory)
					.filter(path -> path.getFileName().toString().startsWith("frozen-")).collect(Collectors.toList());
			assertEquals(1, directories.size());
			return directories.get(0);
		}
	}

	private static String read(Path path) throws Exception {
		return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
	}

	private static void copyTree(Path source, Path target) throws Exception {
		try (Stream<Path> files = Files.walk(source)) {
			for (Path path : files.collect(Collectors.toList())) {
				Path destination = target.resolve(source.relativize(path));
				if (Files.isDirectory(path))
					Files.createDirectories(destination);
				else
					Files.copy(path, destination);
			}
		}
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
