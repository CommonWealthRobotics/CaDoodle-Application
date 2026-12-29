package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.neuronrobotics.bowlerstudio.creature.RobotMeshVolume.volume;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleJsonOperationAdapterFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Group;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Resize;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;

class RobotDocumentFiducialTest {
	private static final Gson FIELDS = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private static final Gson OPERATIONS = new GsonBuilder().excludeFieldsWithoutExposeAnnotation()
			.registerTypeAdapterFactory(new CaDoodleJsonOperationAdapterFactory()).create();

	@Test
	void makeEmitsOneOrderedNamedHoleAndReplaysSerializedDataWithoutNameDrift() throws Exception {
		Fixture f = new Fixture();
		OfflineMake make = f.make();
		List<CSG> input = Collections.singletonList(new Cube(30).toCSG().setName("body"));
		List<CSG> first = make.process(input);
		CSG marker = first.get(1);
		assertEquals(2, first.size());
		assertEquals(make.getName(), marker.getName());
		assertEquals(Collections.singletonList(marker.getName()), make.getNamesAddedInThisOperation());
		assertTrue(marker.isHole());
		assertTrue(marker.isNoScale());
		assertTrue(marker.isMotionLock());
		assertFalse(marker.isLock());
		assertFalse(marker.isAlwaysShow());
		assertNotNull(marker.prepForManufacturing());
		assertFalse(marker.getStorage().getValue("no-physics").isPresent());
		assertTrue(RobotFiducialGeometry.belongsTo(marker, make.getName()));
		assertSame(RobotBodyTransforms.root(f.base), marker.getManipulator());
		MakeRobot persisted = FIELDS.fromJson(FIELDS.toJson(make), MakeRobot.class);
		String json = OPERATIONS.toJson(persisted, CaDoodleOperation.class);
		MakeRobot loaded = (MakeRobot) OPERATIONS.fromJson(json, CaDoodleOperation.class);
		OfflineMake replay = FIELDS.fromJson(FIELDS.toJson(loaded), OfflineMake.class);
		f.bind(replay);
		for (int i = 0; i < 3; i++) {
			List<CSG> output = replay.process(input);
			assertEquals(2, output.size());
			assertEquals(marker.getName(), output.get(1).getName());
			assertEquals(make.getNamesAddedInThisOperation(), replay.getNamesAddedInThisOperation());
			assertArrayEquals(marker.getVertices(), output.get(1).getVertices(), 0);
			assertArrayEquals(marker.getTriangles(), output.get(1).getTriangles());
		}
		replay.fail = true;
		assertThrows(IllegalStateException.class, () -> replay.process(input));
		assertTrue(replay.getNamesAddedInThisOperation().isEmpty());
		replay.fail = false;
		assertEquals(marker.getName(), replay.process(input).get(1).getName());
	}

	@Test
	void markerOnlyMoveAndResizeAreRefusedButBodyAndMarkerMoveTogether() throws Exception {
		Fixture f = new Fixture();
		OfflineMake make = f.make();
		List<CSG> state = make.process(Collections.singletonList(new Cube(30).toCSG().setName("body")));
		CSG marker = state.get(1);
		f.cache(make, state);
		MoveCenter move = new MoveCenter().setNames(Collections.singletonList(marker.getName()), f.file)
				.setLocation(new TransformNR(20, 0, 0));
		move.setCaDoodleFile(f.file);
		List<CSG> unchanged = move.process(state);
		assertEquals(0, f.base.getFiducialToGlobalTransform().getX(), 0);
		assertArrayEquals(marker.getVertices(), unchanged.get(1).getVertices(), 0);
		Resize resize = new Resize().setNames(Collections.singletonList(marker.getName()))
				.setResize(new TransformNR(0, 0, 100), new TransformNR(-100, -100, 0), new TransformNR(100, 100, 0));
		resize.setCaDoodleFile(f.file);
		assertSame(marker, resize.process(state).get(1));
		resize.setNames(Arrays.asList("body", marker.getName()));
		assertSame(marker, CaDoodleFile.getByName(resize.process(state), marker.getName()));
		MoveCenter bodyMove = new MoveCenter().setNames(Arrays.asList("body", marker.getName()), f.file)
				.setLocation(new TransformNR(20, 0, 0));
		bodyMove.setCaDoodleFile(f.file);
		bodyMove.process(state);
		assertEquals(20, f.base.getFiducialToGlobalTransform().getX(), 0);
		bodyMove.undo();
		assertEquals(0, f.base.getFiducialToGlobalTransform().getX(), 0);
		bodyMove.redo();
		assertEquals(20, f.base.getFiducialToGlobalTransform().getX(), 0);
	}

	@Test
	void groupedPinsCutBodyWithoutLeakingIdentityOrMotionLockInEitherInputOrder() throws Exception {
		for (boolean reverse : new boolean[]{false, true}) {
			Fixture f = new Fixture();
			OfflineMake make = f.make();
			List<CSG> state = make.process(Collections.singletonList(new Cube(30).toCSG().setName("body")));
			double originalVolume = volume(state.get(0));
			f.cache(make, state);
			if (reverse)
				Collections.reverse(state);
			Group group = new Group().setNames(Arrays.asList("body", make.getName()));
			group.setCaDoodleFile(f.file);
			List<CSG> grouped = group.process(state);
			CSG result = CaDoodleFile.getByName(grouped, group.getGroupID());
			CSG hidden = CaDoodleFile.getByName(grouped, make.getName());
			assertEquals(originalVolume - 24, volume(result), 0.001);
			assertTrue(hidden.isInGroup());
			assertFalse(hidden.isAlwaysShow());
			assertFalse(RobotFiducialGeometry.belongsTo(result, make.getName()));
			assertFalse(result.isHole());
			assertTrue(result.isNoScale());
			assertFalse(result.isMotionLock());
			assertNotNull(result.prepForManufacturing());
			f.cache(group, grouped);
			f.file.back();
			assertFalse(CaDoodleFile.getByName(f.file.getCurrentState(), make.getName()).isInGroup());
			f.file.forward();
			assertTrue(CaDoodleFile.getByName(f.file.getCurrentState(), make.getName()).isInGroup());
			assertEquals(originalVolume - 24,
					volume(CaDoodleFile.getByName(f.file.getCurrentState(), group.getGroupID())), 0.001);
			MoveCenter move = new MoveCenter().setNames(Collections.singletonList(group.getGroupID()), f.file)
					.setLocation(new TransformNR(17, 0, 0));
			move.setCaDoodleFile(f.file);
			move.process(grouped);
			assertEquals(17, f.base.getFiducialToGlobalTransform().getX(), 0);
		}
	}

	@Test
	void holeOnlyFiducialGroupIsStillALockedCutterButNoLongerTheNamedMarker() throws Exception {
		Fixture f = new Fixture();
		OfflineMake make = f.make();
		List<CSG> state = make.process(Collections.singletonList(new Cube(30).toCSG().setName("body")));
		Group group = new Group().setNames(Collections.singletonList(make.getName()));
		group.setCaDoodleFile(f.file);
		CSG result = CaDoodleFile.getByName(group.process(state), group.getGroupID());
		assertTrue(result.isHole());
		assertTrue(result.isNoScale());
		assertTrue(result.isMotionLock());
		assertFalse(RobotFiducialGeometry.belongsTo(result, make.getName()));
		assertNotNull(result.prepForManufacturing());
	}

	@Test
	void genericSolidAndHoleOnlyGroupsKeepTheirOwnLocksAndManufacturing() throws Exception {
		for (boolean holeOnly : new boolean[]{false, true}) {
			CaDoodleFile file = new CaDoodleFile();
			CSG member = new Cube(10).toCSG().setName("member").setIsHole(holeOnly).setNoScale(true)
					.setIsMotionLock(true).setManufacturing(incoming -> null);
			Group group = new Group().setNames(Collections.singletonList("member"));
			group.setCaDoodleFile(file);
			CSG result = CaDoodleFile.getByName(group.process(Collections.singletonList(member)), group.getGroupID());
			assertEquals(holeOnly, result.isHole());
			assertTrue(result.isNoScale());
			assertTrue(result.isMotionLock());
			assertNull(result.prepForManufacturing());
		}
	}

	@Test
	void fixedSizeCutterCannotSuppressSolidManufacturingOrImposeMotionLock() throws Exception {
		CaDoodleFile file = new CaDoodleFile();
		CSG solid = new Cube(10).toCSG().setName("solid");
		CSG cutter = new Cube(2).toCSG().setName("cutter").setIsHole(true).setNoScale(true).setIsMotionLock(true)
				.setManufacturing(incoming -> null);
		cutter.getStorage().set("no-physics", true);
		Group group = new Group().setNames(Arrays.asList("solid", "cutter"));
		group.setCaDoodleFile(file);
		CSG result = CaDoodleFile.getByName(group.process(Arrays.asList(solid, cutter)), group.getGroupID());
		assertEquals(992, volume(result), 0.001);
		assertFalse(result.getStorage().getValue("no-physics").isPresent());
		assertTrue(result.isNoScale());
		assertFalse(result.isMotionLock());
		assertNotNull(result.prepForManufacturing());
	}

	private static class OfflineMake extends MakeRobot {
		MobileBaseBuilder testBuilder;
		boolean fail;

		@Override
		public MobileBaseBuilder getBuilder() {
			return testBuilder;
		}

		@Override
		protected CSG createFiducial(String name, MobileBase base) throws Exception {
			if (fail)
				throw new IllegalStateException("Offline fixture failure");
			return RobotFiducialGeometry.capture(RobotFiducialVisualizer.arrange(new Cube(2).toCSG()))
					.createHole(name, getName()).setManipulator(RobotBodyTransforms.root(base)).setIsMotionLock(true)
					.setIsAlwaysShow(false);
		}
	}

	private static class Fixture {
		final CaDoodleFile file = new CaDoodleFile();
		final MobileBase base = new MobileBase();
		final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);

		Fixture() throws Exception {
			when(builder.build(file.getCsgDBinstance())).thenReturn(base);
			when(builder.getMobileBase()).thenReturn(base);
		}

		OfflineMake make() {
			OfflineMake make = new OfflineMake();
			make.setNames(Collections.singletonList("body"));
			bind(make);
			return make;
		}

		void bind(OfflineMake make) {
			make.testBuilder = builder;
			make.setCaDoodleFile(file);
			file.getRobots().put(make.getName(), builder);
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
	}
}
