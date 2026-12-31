package com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;

class CalibrationStandSnapshotTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void toolkit() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void frozenSnapshotsRestoreLatestLocalControlsAndPreviewWithoutRebuildingOrWriting() throws Exception {
		CaDoodleFile file = file();
		CountingStand stand = stand(file, "robot");
		BezierLoftOperation loft = new BezierLoftOperation("cached-curve")
				.setControlFrameMode(BezierLoftOperation.ControlFrameMode.CONTACT_LOCAL).setPreserveControlOffsets(true)
				.setSectionCount(5);
		loft.setCaDoodleFile(file);
		connection(stand, loft);
		Transform initial = new Transform();
		generate(loft, initial);
		List<CSG> earlier = frozen(stand.process(Collections.emptyList()));
		Transform moved = new Transform().translate(60, -20, 10).rotY(35).rotZ(40);
		generate(loft, moved);
		List<CSG> later = frozen(stand.process(Collections.emptyList()));
		BezierEditor editor = loft.getEditor().get();
		Vector3d local1 = new Vector3d(2, -3, 12), local2 = new Vector3d(-4, 5, -13);
		editor.commitControlPoints(editor.getStartPoint().plus(rotation(local1, moved)),
				editor.getEndPoint().plus(rotation(local2, moved)));
		editor.awaitSaves();
		byte[] source = Files.readAllBytes(loft.getFile().toPath());
		int calls = stand.calls;
		for (int jump = 0; jump < 6; jump++) {
			assertSame(earlier, restore(file, stand, earlier));
			assertPoseAndPreview(loft, initial, local1, local2);
			assertSame(later, restore(file, stand, later));
			assertPoseAndPreview(loft, moved, local1, local2);
		}
		assertEquals(calls, stand.calls);
		assertArrayEquals(source, Files.readAllBytes(loft.getFile().toPath()));

		// A newly loaded editor must read the latest source, not controls embedded in old geometry;
		loft.reloadSource();
		assertSame(earlier, CalibrationStandRefresh.atCurrentPose(file, earlier));
		assertPoseAndPreview(loft, initial, local1, local2);
		assertEquals(calls, stand.calls);
		assertArrayEquals(source, Files.readAllBytes(loft.getFile().toPath()));

		com.google.gson.Gson json = new com.google.gson.GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
		CalibrationStand reopened = json.fromJson(json.toJson(stand), CalibrationStand.class);
		reopened.setCaDoodleFile(file);
		file.getOperations().set(file.getOperations().indexOf(stand), reopened);
		assertTrue(reopened.getNamesAddedInThisOperation().isEmpty());
		assertSame(earlier, restore(file, reopened, earlier));
		assertEquals(new java.util.HashSet<>(stand.getNamesAddedInThisOperation()),
				new java.util.HashSet<>(reopened.getNamesAddedInThisOperation()));
		BezierLoftOperation reopenedLoft = reopened.getLofts().get(0);
		assertEquals(loft.getNamesAddedInThisOperation(), reopenedLoft.getNamesAddedInThisOperation());
		assertPoseAndPreview(reopenedLoft, initial, local1, local2);
		assertArrayEquals(source, Files.readAllBytes(loft.getFile().toPath()));
	}

	@Test
	void legacySnapshotAcquiresContextOnceAndNeverAddsDeletedOutputs() throws Exception {
		CaDoodleFile file = file();
		CountingStand stand = stand(file, "robot");
		List<CSG> old = stand.process(Collections.emptyList());
		for (CSG output : old)
			output.getStorage().delete(CalibrationStandSnapshot.STORAGE_KEY);
		List<CSG> partial = Collections.singletonList(old.get(0));
		int calls = stand.calls;
		for (int visit = 0; visit < 5; visit++) {
			assertSame(partial, restore(file, stand, partial));
			assertEquals(1, partial.size());
			assertSame(old.get(0), partial.get(0));
		}
		assertEquals(calls + 1, stand.calls);
		assertTrue(partial.get(0).getStorage().getValue(CalibrationStandSnapshot.STORAGE_KEY).isPresent());
		List<CSG> deleted = Collections.emptyList();
		assertSame(deleted, restore(file, stand, deleted));
		assertEquals(calls + 1, stand.calls);
	}

	@Test
	void unrelatedRobotsAndFutureStandsAreNotRebuiltOrRestored() throws Exception {
		CaDoodleFile file = file();
		CountingStand first = stand(file, "first");
		CountingStand second = stand(file, "second");
		List<CSG> state = first.process(Collections.emptyList());
		state = second.process(state);
		for (CSG output : state)
			output.getStorage().delete(CalibrationStandSnapshot.STORAGE_KEY);
		file.setCurrentIndex(1);
		restore(file, second, state);
		assertEquals(1, first.calls);
		assertEquals(1, second.calls);
		restore(file, first, state);
		assertEquals(2, first.calls);
		assertEquals(1, second.calls);
	}

	private CaDoodleFile file() {
		return new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile());
	}

	private static CountingStand stand(CaDoodleFile file, String robot) {
		CountingStand stand = new CountingStand(robot);
		stand.setCaDoodleFile(file);
		file.getRobots().put(robot, mock(MobileBaseBuilder.class));
		file.getOperations().add(stand);
		file.setCurrentIndex(file.getOperations().size());
		return stand;
	}

	private static List<CSG> restore(CaDoodleFile file, CalibrationStand stand, List<CSG> snapshot) {
		return CalibrationStandRefresh.afterHistoryChange(file, Collections.<CaDoodleOperation>singletonList(stand),
				snapshot);
	}

	@SuppressWarnings("unchecked")
	private static void connection(CalibrationStand stand, BezierLoftOperation loft) throws Exception {
		Field connections = CalibrationStand.class.getDeclaredField("connections");
		connections.setAccessible(true);
		((Map<String, BezierLoftOperation>) connections.get(stand)).put("base", loft);
		Field active = CalibrationStand.class.getDeclaredField("activeConnections");
		active.setAccessible(true);
		((List<String>) active.get(stand)).add("base");
	}

	private static void generate(BezierLoftOperation loft, Transform frame) {
		Transform end = frame.copy().translateZ(40);
		Transform second = end.copy().rotX(180);
		loft.setFirst("first", TransformFactory.csgToNR(frame));
		loft.setSecond("second", TransformFactory.csgToNR(second));
		loft.process(Arrays.asList(new Cube(8, 6, 4).toCSG().movez(-2).transformed(frame).setName("first"),
				new Cube(8, 6, 4).toCSG().movez(2).transformed(end).setName("second")));
		assertTrue(loft.capturePose().isPresent());
	}

	private static void assertPoseAndPreview(BezierLoftOperation loft, Transform frame, Vector3d local1,
			Vector3d local2) {
		BezierEditor curve = loft.getEditor().get();
		Vector3d start = new Vector3d(0, 0, 0).transformed(frame);
		Vector3d end = new Vector3d(0, 0, 40).transformed(frame);
		vector(start, curve.getStartPoint());
		vector(end, curve.getEndPoint());
		vector(start.plus(rotation(local1, frame)), curve.getControlOne());
		vector(end.plus(rotation(local2, frame)), curve.getControlTwo());
		List<CSG> preview = loft.previewControlPoints(curve.getControlOne(), curve.getControlTwo());
		assertEquals(5, preview.size());
		vector(start, preview.get(0).getBounds().getCenter());
		vector(end, preview.get(preview.size() - 1).getBounds().getCenter());
		vector(start, new Vector3d(0, 0, 0).transformed(TransformFactory.nrToCSG(loft.getContact1())));
	}

	private static Vector3d rotation(Vector3d vector, Transform frame) {
		return vector.transformed(frame).minus(new Vector3d(0, 0, 0).transformed(frame));
	}

	private static void vector(Vector3d expected, Vector3d actual) {
		assertEquals(0, expected.minus(actual).magnitude(), 1e-6);
	}

	@SuppressWarnings("unchecked")
	private static List<CSG> frozen(List<CSG> shapes) throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
			output.writeObject(shapes);
		}
		try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			return (List<CSG>) input.readObject();
		}
	}

	private static final class CountingStand extends CalibrationStand {
		int calls;

		CountingStand(String robot) {
			setRobotName(robot);
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			calls++;
			List<CSG> result = new ArrayList<>(incoming);
			for (String output : Arrays.asList(getName(), getName() + "_support")) {
				addNameInThisOperation(output);
				result.add(new Cube(2).toCSG().setName(output));
			}
			recordGeneratedOutputs(result);
			return result;
		}
	}
}
