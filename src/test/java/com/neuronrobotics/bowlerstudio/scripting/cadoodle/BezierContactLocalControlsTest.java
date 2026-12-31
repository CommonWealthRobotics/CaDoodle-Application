package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation.ControlFrameMode;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javafx.embed.swing.JFXPanel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BezierContactLocalControlsTest {
	@TempDir
	Path directory;
	private static final Vector3d FIRST = new Vector3d(3, -7, 11);
	private static final Vector3d SECOND = new Vector3d(-5, 13, -17);
	private static final Vector3d START = new Vector3d(4, 9, 0);
	private static final Vector3d END = new Vector3d(-6, 2, 40);

	@BeforeAll
	static void toolkit() {
		new JFXPanel();
	}

	private BezierLoftOperation operation(String name, ControlFrameMode mode) throws Exception {
		BezierLoftOperation op = new BezierLoftOperation(name).setControlFrameMode(mode);
		op.setCaDoodleFile(new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile()));
		return op;
	}

	// Isolate frame transport from mesh validity; intentionally asymmetric handles need not form a valid loft;
	private static void initialize(BezierLoftOperation op, Vector3d start, Vector3d end, Transform first,
			Transform second) throws Exception {
		Method method = BezierLoftOperation.class.getDeclaredMethod("initializeEditor", Vector3d.class, Vector3d.class,
				Transform.class, Transform.class);
		method.setAccessible(true);
		method.invoke(op, start, end, first, second);
	}

	private static void edit(BezierLoftOperation op, Vector3d first, Vector3d second) throws Exception {
		BezierEditor curve = op.getEditor().get();
		curve.commitControlPoints(curve.getStartPoint().plus(first), curve.getEndPoint().plus(second));
		curve.awaitSaves();
	}

	private static Vector3d rotate(Vector3d value, Transform frame) {
		return value.transformed(frame).minus(new Vector3d(0, 0, 0).transformed(frame));
	}

	private static void vector(Vector3d expected, Vector3d actual) {
		assertEquals(expected.x, actual.x, 1e-8);
		assertEquals(expected.y, actual.y, 1e-8);
		assertEquals(expected.z, actual.z, 1e-8);
	}

	private static void offsets(BezierLoftOperation op, Vector3d first, Vector3d second) {
		BezierEditor curve = op.getEditor().get();
		vector(first, curve.getControlOne().minus(curve.getStartPoint()));
		vector(second, curve.getControlTwo().minus(curve.getEndPoint()));
	}

	@Test
	void transportsEditedVectorsWithRotationTranslationAndProfileCenterChanges() throws Exception {
		BezierLoftOperation op = operation("local", ControlFrameMode.CONTACT_LOCAL);
		Transform oldFirst = new Transform().rotX(21).rotZ(-33), oldSecond = new Transform().rotY(47);
		initialize(op, START, END, oldFirst, oldSecond);
		edit(op, rotate(FIRST, oldFirst), rotate(SECOND, oldSecond));
		Transform first = new Transform().translate(80, -31, 7).rotY(63).rotZ(29);
		Transform second = new Transform().translate(-14, 77, -8).rotX(-37).rotZ(81);
		Vector3d start = new Vector3d(18, 4, 2).transformed(first);
		Vector3d end = new Vector3d(-7, 19, 3).transformed(second);
		initialize(op, start, end, first, second);
		offsets(op, rotate(FIRST, first), rotate(SECOND, second));
		for (int i = 0; i < 5; i++)
			initialize(op, start, end, first, second);
		offsets(op, rotate(FIRST, first), rotate(SECOND, second));
		Vector3d edited = new Vector3d(19, -2, 6);
		edit(op, rotate(edited, first), rotate(SECOND, second));
		initialize(op, START, END, oldFirst, oldSecond);
		offsets(op, rotate(edited, oldFirst), rotate(SECOND, oldSecond));
	}

	@Test
	void snapshotsOwnReferenceFramesAcrossSerializationAndHistoryReplay() throws Exception {
		BezierLoftOperation op = operation("history", ControlFrameMode.CONTACT_LOCAL);
		initialize(op, START, END, new Transform(), new Transform());
		edit(op, FIRST, SECOND);
		byte[] earlier = Files.readAllBytes(op.getFile().toPath());
		Transform future = new Transform().translate(100, 20, -30).rotX(53).rotY(-17);
		initialize(op, START.transformed(future), END.transformed(future), future, future);
		Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
		String json = gson.toJson(op);
		BezierLoftOperation restored = gson.fromJson(json, BezierLoftOperation.class);
		restored.setCaDoodleFile(op.getCaDoodleFile());
		assertEquals(ControlFrameMode.CONTACT_LOCAL, restored.getControlFrameMode());
		Transform next = new Transform().rotZ(71).rotY(32);
		initialize(restored, START, END, next, next);
		offsets(restored, rotate(FIRST, next), rotate(SECOND, next));
		// Replay an earlier curve with future operation JSON; the .bez frame must win;
		Files.write(op.getFile().toPath(), earlier);
		restored.reloadSource();
		initialize(restored, START, END, next, next);
		offsets(restored, rotate(FIRST, next), rotate(SECOND, next));
	}

	@Test
	void legacyBootstrapKeepsWorldOffsetsAndDefaultModeNeverRotatesThem() throws Exception {
		BezierLoftOperation op = operation("legacy", ControlFrameMode.WORLD_OFFSET);
		assertEquals(ControlFrameMode.WORLD_OFFSET, new BezierLoftOperation().getControlFrameMode());
		initialize(op, START, END, new Transform(), new Transform());
		edit(op, FIRST, SECOND);
		Transform first = new Transform().rotY(61), second = new Transform().rotX(-39);
		initialize(op, END, START, first, second);
		offsets(op, FIRST, SECOND);
		assertFalse(op.getEditor().get().getContactFrames().isPresent());
		op.setControlFrameMode(ControlFrameMode.CONTACT_LOCAL);
		op.reloadSource();
		initialize(op, START, END, first, second);
		offsets(op, FIRST, SECOND);
		assertTrue(op.getEditor().get().getContactFrames().isPresent());
		initialize(op, START, END, new Transform(), new Transform());
		offsets(op, rotate(FIRST, first.inverse()), rotate(SECOND, second.inverse()));
	}

	@Test
	void holeProfileHullRetryDoesNotResetOrDoubleRotateControls() throws Exception {
		BezierLoftOperation op = operation("failed", ControlFrameMode.CONTACT_LOCAL);
		op.setAssemblyMode(BezierLoftOperation.AssemblyMode.UNION_CONVEX_SECTIONS);
		Vector3d start = new Vector3d(3, 4, 0), end = new Vector3d(-2, 1, 40);
		initialize(op, start, end, new Transform(), new Transform());
		edit(op, FIRST, SECOND);
		Transform first = new Transform().rotZ(37), second = new Transform().translate(0, 0, 40).rotZ(-63);
		op.setFirst("first", TransformFactory.csgToNR(first));
		op.setSecond("second", TransformFactory.csgToNR(second));
		CSG ring = new Cube(8, 6, 4).toCSG().difference(new Cube(2, 2, 8).toCSG());
		CSG a = ring.movex(3).movey(4).transformed(first).setName("first");
		CSG b = ring.movex(-2).movey(1).transformed(second).setName("second");
		for (int i = 0; i < 3; i++) {
			// Solid-section assembly rejects holes; hull fallback removes the inner contact contours;
			op.process(Arrays.asList(a, b));
			assertEquals(1, op.getNamesAddedInThisOperation().size());
			offsets(op, rotate(FIRST, first), rotate(SECOND, second));
		}
	}
}
