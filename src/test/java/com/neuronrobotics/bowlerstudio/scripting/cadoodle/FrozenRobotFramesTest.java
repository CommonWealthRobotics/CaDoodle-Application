package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.creature.RobotKinematicFrames;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.sdk.addons.kinematics.AbstractKinematicsNR;
import com.neuronrobotics.sdk.addons.kinematics.AbstractLink;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vertex;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.transform.Affine;
import javafx.scene.transform.MatrixType;

class FrozenRobotFramesTest extends JavaFxTest {
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@Test
	void logicalLocationsRoundTripByNameAndAttachCurrentLiveFrames() throws Exception {
		Fixture source = new Fixture();
		onFX(() -> RobotKinematicFrames.initialize(source.base));
		onFX(() -> RobotKinematicFrames.initialize(source.other));
		CSG world = object("world"), body = attached("body", source.base.getRootListener());
		CSG root = attached("root", source.limb.getRootListener());
		CSG link = attached("link", source.link.getGlobalPositionListener());
		CSG alias = attached("alias", source.dh.getListener());
		CSG follower = attached("follower", source.follower.getRootListener());
		CSG other = attached("other", source.other.getRootListener());
		List<CSG> objects = Arrays.asList(world, body, root, link, alias, follower, other);
		JsonObject json = JSON.toJsonTree(FrozenRobotFrames.capture(source.robots, objects)).getAsJsonObject();
		assertEquals(new HashSet<>(Arrays.asList("version", "bindings")), json.keySet());
		assertEquals(1, json.get("version").getAsInt());
		assertEquals(objects.size(), json.getAsJsonObject("bindings").size());
		assertEquals("WORLD", binding(json, "world").get("kind").getAsString());
		assertEquals(Collections.singleton("kind"), binding(json, "world").keySet());
		assertEquals(new HashSet<>(Arrays.asList("kind", "robot", "followers")), binding(json, "body").keySet());
		assertEquals("BASE", binding(json, "body").get("kind").getAsString());
		assertEquals("LIMB_ROOT", binding(json, "root").get("kind").getAsString());
		assertEquals(new HashSet<>(Arrays.asList("kind", "robot", "followers", "limb")),
				binding(json, "root").keySet());
		assertEquals("LINK", binding(json, "link").get("kind").getAsString());
		assertEquals(new HashSet<>(Arrays.asList("kind", "robot", "followers", "limb", "link")),
				binding(json, "link").keySet());
		assertEquals(0, binding(json, "link").get("link").getAsInt());
		assertEquals(Fixture.LIMB, binding(json, "link").get("limb").getAsString());
		assertEquals(binding(json, "link"), binding(json, "alias"));
		JsonObject step = binding(json, "follower").getAsJsonArray("followers").get(0).getAsJsonObject();
		assertEquals(new HashSet<>(Arrays.asList("limb", "link")), step.keySet());
		assertEquals(Fixture.LIMB, step.get("limb").getAsString());
		assertEquals(0, step.get("link").getAsInt());
		assertEquals("second", binding(json, "other").get("robot").getAsString());
		FrozenRobotFrames restored = JSON.fromJson(json, FrozenRobotFrames.class);
		assertEquals(json, JSON.toJsonTree(restored));

		Fixture target = new Fixture();
		target.base.setGlobalToFiducialTransform(new TransformNR(100, 20, 30), false);
		target.radius = 45;
		Affine stale = frame(-100);
		world.setManipulator(stale);
		List<CSG> reordered = new ArrayList<>(objects);
		Collections.reverse(reordered);
		onFX(() -> restored.restore(target.robots, reordered));
		assertFalse(world.hasManipulator());
		assertSame(target.base.getRootListener(), body.getManipulator());
		assertSame(target.limb.getRootListener(), root.getManipulator());
		assertSame(target.link.getGlobalPositionListener(), link.getManipulator());
		assertSame(target.dh.getListener(), alias.getManipulator());
		assertSame(link.getManipulator(), alias.getManipulator());
		assertSame(target.follower.getRootListener(), follower.getManipulator());
		assertSame(target.other.getRootListener(), other.getManipulator());
		assertNotSame(source.base.getRootListener(), body.getManipulator());
		assertEquals(100, body.getManipulator().getTx(), 1e-8);
		assertEquals(145, link.getManipulator().getTx(), 1e-8);
		assertEquals(145, follower.getManipulator().getTx(), 1e-8);
		assertNotSame(body.getManipulator(), root.getManipulator(), "equal poses are distinct logical frames");
		assertArrayEquals(body.getManipulator().toArray(MatrixType.MT_3D_3x4),
				root.getManipulator().toArray(MatrixType.MT_3D_3x4), 0);
		onFX(() -> {
			target.radius = 70;
			RobotKinematicFrames.initialize(target.base);
		});
		assertEquals(170, link.getManipulator().getTx(), 1e-8);
		assertEquals(170, alias.getManipulator().getTx(), 1e-8);
		verify(target.link, never()).setTargetEngineeringUnits(anyDouble());
		verify(target.link, never()).flush(anyDouble());
	}

	@Test
	void invalidLogicalReferencesAreRejectedBeforeObjectsOrModelsChange() throws Exception {
		List<Consumer<JsonObject>> corruptions = Arrays.asList(json -> json.addProperty("version", 2),
				json -> json.remove("bindings"), json -> json.getAsJsonObject("bindings").remove("link"),
				json -> binding(json, "link").remove("kind"),
				json -> binding(json, "link").addProperty("kind", "STATIC"),
				json -> binding(json, "link").addProperty("robot", "missing"),
				json -> binding(json, "link").remove("followers"),
				json -> binding(json, "link").addProperty("limb", "missing"),
				json -> binding(json, "link").addProperty("link", -1),
				json -> binding(json, "link").addProperty("link", 1), json -> binding(json, "link").remove("link"),
				json -> binding(json, "body").addProperty("limb", Fixture.LIMB),
				json -> binding(json, "root").addProperty("link", 0),
				json -> binding(json, "world").addProperty("robot", "first"),
				json -> binding(json, "follower").getAsJsonArray("followers").get(0).getAsJsonObject()
						.addProperty("limb", "missing"),
				json -> binding(json, "follower").getAsJsonArray("followers").get(0).getAsJsonObject()
						.addProperty("link", 1));
		Fixture source = new Fixture();
		onFX(() -> RobotKinematicFrames.initialize(source.base));
		List<CSG> objects = Arrays.asList(object("world"), attached("body", source.base.getRootListener()),
				attached("root", source.limb.getRootListener()), attached("link", source.dh.getListener()),
				attached("follower", source.follower.getRootListener()));
		String valid = JSON.toJson(FrozenRobotFrames.capture(source.robots, objects));
		for (Consumer<JsonObject> corruption : corruptions) {
			JsonObject json = JSON.fromJson(valid, JsonObject.class);
			corruption.accept(json);
			Fixture target = new Fixture();
			Affine sentinel = frame(999);
			for (CSG object : objects)
				object.setManipulator(sentinel);
			FrozenRobotFrames invalid = JSON.fromJson(json, FrozenRobotFrames.class);
			assertThrows(IllegalArgumentException.class, () -> invalid.prepare(target.robots, objects));
			onFX(() -> assertThrows(IllegalArgumentException.class, () -> invalid.restore(target.robots, objects)));
			for (CSG object : objects)
				assertSame(sentinel, object.getManipulator());
			assertNull(target.base.getRootListener());
			verify(target.dh, never()).setListener(any());
		}
		Fixture missingFollower = new Fixture();
		when(missingFollower.limb.getSlaveMobileBase(0)).thenReturn(null);
		assertThrows(IllegalArgumentException.class,
				() -> JSON.fromJson(valid, FrozenRobotFrames.class).prepare(missingFollower.robots, objects));
	}

	@Test
	void namesAreUniqueAndRefreshedGeometryRetainsLogicalBindings() throws Exception {
		Map<String, MobileBase> noRobots = Collections.emptyMap();
		assertThrows(IllegalArgumentException.class,
				() -> FrozenRobotFrames.capture(noRobots, Arrays.asList(object("same"), object("same"))));
		Fixture source = new Fixture();
		onFX(() -> RobotKinematicFrames.initialize(source.base));
		CSG original = attached("body", source.base.getRootListener());
		FrozenRobotFrames frames = FrozenRobotFrames.capture(source.robots, Arrays.asList(original, object("removed")));
		CSG refreshed = object("body");
		assertNotEquals(original.getUniqueId(), refreshed.getUniqueId());
		assertThrows(IllegalArgumentException.class,
				() -> frames.retainObjects(Collections.singletonList(object("unknown"))));
		assertThrows(IllegalArgumentException.class, () -> frames.retainObjects(Arrays.asList(original, refreshed)));
		frames.retainObjects(Collections.singletonList(refreshed));
		assertThrows(IllegalArgumentException.class,
				() -> frames.prepare(source.robots, Arrays.asList(original, refreshed)));
		assertThrows(IllegalArgumentException.class,
				() -> frames.prepare(source.robots, Collections.singletonList(object("unknown"))));
		assertThrows(IllegalArgumentException.class, () -> frames.prepare(source.robots, Collections.emptyList()));
		Fixture target = new Fixture();
		onFX(() -> frames.restore(target.robots, Collections.singletonList(refreshed)));
		assertSame(target.base.getRootListener(), refreshed.getManipulator());
		assertSame(source.base.getRootListener(), original.getManipulator());
	}

	@Test
	void unmanagedAffineIsBakedIntoWorldGeometryWithoutChangingOriginal(@TempDir Path directory) throws Exception {
		CSG original = object("static");
		Affine affine = frame(17);
		original.setManipulator(affine);
		List<Point3D> expected = vertices(original, affine);
		Map<String, MobileBase> robots = Collections.emptyMap();
		FrozenRobotFrames frames = FrozenRobotFrames.capture(robots, Collections.singletonList(original));
		List<CSG> geometry = frames.frozenGeometry(Collections.singletonList(original),
				new CSGDatabaseInstance(directory.resolve("parameters.json").toFile()));
		CSG baked = geometry.get(0);
		assertNotSame(original, baked);
		assertEquals(original.getName(), baked.getName());
		assertSame(affine, original.getManipulator());
		assertEquals(17, affine.getTx(), 0);
		assertFalse(baked.hasManipulator());
		assertPoints(expected, vertices(baked, new Affine()));
		assertPoints(expected, vertices(original, affine));
		JsonObject json = JSON.toJsonTree(frames).getAsJsonObject();
		assertEquals(Collections.singleton("kind"), binding(json, "static").keySet());
		assertEquals("WORLD", binding(json, "static").get("kind").getAsString());
		baked.setManipulator(frame(-123));
		onFX(() -> JSON.fromJson(json, FrozenRobotFrames.class).restore(robots, geometry));
		assertFalse(baked.hasManipulator());
		assertPoints(expected, vertices(baked, new Affine()));
	}

	private static List<Point3D> vertices(CSG object, Affine affine) {
		List<Point3D> result = new ArrayList<>();
		for (Polygon polygon : object.getPolygons())
			for (Vertex vertex : polygon.getVertices())
				result.add(affine.transform(vertex.pos.x, vertex.pos.y, vertex.pos.z));
		return result;
	}

	private static void assertPoints(List<Point3D> expected, List<Point3D> actual) {
		assertEquals(expected.size(), actual.size());
		for (int i = 0; i < expected.size(); i++)
			assertEquals(0, expected.get(i).distance(actual.get(i)), 1e-8);
	}

	private static JsonObject binding(JsonObject json, String name) {
		return json.getAsJsonObject("bindings").getAsJsonObject(name);
	}

	private static CSG object(String name) {
		return new Cube(1).toCSG().setName(name);
	}

	private static CSG attached(String name, Object frame) {
		return object(name).setManipulator((Affine) frame);
	}

	private static Affine frame(double x) {
		return new Affine(0, -1, 0, x, 1, 0, 0, 0, 0, 0, 1, 0);
	}

	static void assertPose(TransformNR expected, TransformNR actual) {
		Affine a = new Affine(), b = new Affine();
		TransformFactory.nrToAffine(expected, a);
		TransformFactory.nrToAffine(actual, b);
		assertArrayEquals(a.toArray(MatrixType.MT_3D_3x4), b.toArray(MatrixType.MT_3D_3x4), 1e-8);
	}

	static void onFX(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static <T extends AbstractKinematicsNR> T model(Class<T> type) {
		T model = mock(type);
		AtomicReference<Object> root = new AtomicReference<>();
		AtomicReference<TransformNR> global = new AtomicReference<>(new TransformNR());
		when(model.getRootListener()).thenAnswer(call -> root.get());
		doAnswer(call -> {
			root.set(call.getArguments()[0]);
			return null;
		}).when(model).setRootListener(any());
		when(model.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		when(model.getFiducialToGlobalTransform()).thenAnswer(call -> global.get());
		doAnswer(call -> {
			global.set((TransformNR) call.getArguments()[0]);
			return null;
		}).when(model).setGlobalToFiducialTransform(any(TransformNR.class), anyBoolean());
		return model;
	}

	private static final class Fixture {
		static final String LIMB = "arm/with:separator";
		final MobileBase base = model(MobileBase.class);
		final MobileBase other = model(MobileBase.class);
		final MobileBase follower = model(MobileBase.class);
		final DHParameterKinematics limb = model(DHParameterKinematics.class);
		final AbstractLink link = mock(AbstractLink.class);
		final DHLink dh = mock(DHLink.class);
		final Map<String, MobileBase> robots = new LinkedHashMap<>();
		double radius = 10;

		Fixture() {
			robots.put("first", base);
			robots.put("second", other);
			when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
			when(other.getAllDHChains()).thenReturn(new ArrayList<>());
			when(follower.getAllDHChains()).thenReturn(new ArrayList<>());
			when(limb.getScriptingName()).thenReturn(LIMB);
			when(limb.getNumberOfLinks()).thenReturn(1);
			DHChain chain = mock(DHChain.class);
			when(chain.getLinks()).thenReturn(new ArrayList<>(Collections.singletonList(dh)));
			when(chain.getChainInFrame(any(double[].class), any(TransformNR.class)))
					.thenAnswer(call -> new ArrayList<>(Collections.singletonList(
							((TransformNR) call.getArguments()[1]).times(new TransformNR(radius, 0, 0)))));
			when(limb.getChain()).thenReturn(chain);
			when(limb.getAbstractLink(0)).thenReturn(link);
			when(limb.getDhLink(0)).thenReturn(dh);
			when(limb.getSlaveMobileBase(0)).thenReturn(follower);
			when(limb.getCurrentJointSpaceVector()).thenReturn(new double[]{0});
			AtomicReference<Object> global = new AtomicReference<>(), listener = new AtomicReference<>();
			when(link.getGlobalPositionListener()).thenAnswer(call -> global.get());
			doAnswer(call -> {
				global.set(call.getArguments()[0]);
				return null;
			}).when(link).setGlobalPositionListener(any());
			when(dh.getListener()).thenAnswer(call -> listener.get());
			doAnswer(call -> {
				listener.set(call.getArguments()[0]);
				return null;
			}).when(dh).setListener(any());
		}
	}
}
