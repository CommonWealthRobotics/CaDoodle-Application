package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftTransform;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Resize;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

class BezierLoftTransformTest {
	private static final double EPSILON = 1e-8;

	@Test
	void sequentialMoveResizeAndReplayMatchGeometry() throws Exception {
		CSG original = cube("loft");
		BezierLoftTransform.initialize(original);
		List<CSG> initial = Collections.singletonList(original);
		MoveCenter move = move(initial, original.getName());
		CSG moved = move.process(initial).get(0);
		assertMapping(original, moved);
		assertIdentity(BezierLoftTransform.get(original));
		Transform beforeResize = BezierLoftTransform.get(moved);
		Resize resize = resize(Collections.singletonList(moved), moved.getName());
		CSG resized = resize.process(Collections.singletonList(moved)).get(0);
		assertMapping(original, resized);
		assertTransform(beforeResize, BezierLoftTransform.get(moved));
		assertIdentity(BezierLoftTransform.get(original));
		CSG replayed = resize.process(move.process(initial)).get(0);
		assertTransform(BezierLoftTransform.get(resized), BezierLoftTransform.get(replayed));
		assertMapping(original, replayed);
		BezierLoftTransform.get(resized).translate(100, 200, 300);
		assertMapping(original, resized);
		BezierLoftTransform.initialize(resized);
		assertIdentity(BezierLoftTransform.get(resized));
	}

	@Test
	void motionLockAccumulatesOnlyIdentity() throws Exception {
		CSG original = cube("locked");
		BezierLoftTransform.initialize(original);
		CSG moved = move(Collections.singletonList(original), original.getName())
				.process(Collections.singletonList(original)).get(0);
		moved.setIsMotionLock(true);
		List<CSG> input = Collections.singletonList(moved);
		CSG locked = move(input, moved.getName()).process(input).get(0);
		assertTransform(BezierLoftTransform.get(moved), BezierLoftTransform.get(locked));
		assertMapping(original, locked);
	}

	@Test
	void untrackedObjectsStayUntracked() throws Exception {
		CSG original = cube("ordinary");
		assertIdentity(BezierLoftTransform.get(original));
		BezierLoftTransform.get(original).translateX(99);
		List<CSG> input = Collections.singletonList(original);
		CSG moved = move(input, original.getName()).process(input).get(0);
		CSG resized = resize(Collections.singletonList(moved), moved.getName())
				.process(Collections.singletonList(moved)).get(0);
		assertIdentity(BezierLoftTransform.get(resized));
		CSG result = cube("result");
		BezierLoftTransform.accumulate(resized, result, new Transform().translateX(20));
		assertEquals(cube("comparison").getStorage().getKeys(), result.getStorage().getKeys());
	}

	@Test
	void groupedMembersReceiveTheSameAffine() throws Exception {
		CSG group = cube("group").addIsGroupResult("group");
		CSG member = cube("member").movex(0.4).addGroupMembership("group");
		BezierLoftTransform.initialize(group);
		BezierLoftTransform.initialize(member);
		List<CSG> input = Arrays.asList(group, member);
		List<CSG> moved = move(input, group.getName()).process(input);
		List<CSG> resized = resize(moved, group.getName()).process(moved);
		assertMapping(group, resized.get(0));
		assertMapping(member, resized.get(1));
		assertTransform(BezierLoftTransform.get(resized.get(0)), BezierLoftTransform.get(resized.get(1)));
		assertIdentity(BezierLoftTransform.get(member));
	}

	private static CSG cube(String name) {
		return new Cube(2, 3, 4).toCSG().setName(name);
	}

	private static CaDoodleFile document(List<CSG> state) {
		return new CaDoodleFile() {
			@Override
			public List<CSG> getCurrentState() {
				return state;
			}
		};
	}

	private static MoveCenter move(List<CSG> input, String name) throws Exception {
		CaDoodleFile file = document(input);
		MoveCenter move = new MoveCenter().setNames(Collections.singletonList(name), file)
				.setLocation(new TransformNR(7, -4, 9, new RotationNR(23, 31, -17)));
		move.setCaDoodleFile(file);
		return move;
	}

	private static Resize resize(List<CSG> input, String name) {
		Resize resize = new Resize().setNames(Collections.singletonList(name))
				.setWorkplane(new TransformNR(-3, 5, 2, new RotationNR(-19, 37, 11)));
		Bounds bounds = resize.getSellectedBounds(Collections.singletonList(input.get(0)));
		Vector3d min = bounds.getMin(), max = bounds.getMax();
		double x = min.x + 2.3, y = min.y - 1.7;
		resize.setResize(new TransformNR(0, 0, min.z + (max.z - min.z) * 1.6),
				new TransformNR(x + (max.x - min.x) * 0.7, y + (max.y - min.y) * 1.3, 0), new TransformNR(x, y, 0));
		resize.setCaDoodleFile(document(input));
		return resize;
	}

	private static void assertMapping(CSG original, CSG result) {
		Transform mapping = BezierLoftTransform.get(result);
		assertArrayEquals(original.transformed(mapping).getVertices(), result.getVertices(), EPSILON);
		assertArrayEquals(original.getVertices(), result.transformed(mapping.inverse()).getVertices(), EPSILON);
	}

	private static void assertIdentity(Transform actual) {
		assertTransform(new Transform(), actual);
	}

	private static void assertTransform(Transform expected, Transform actual) {
		for (Vector3d point : Arrays.asList(new Vector3d(0, 0, 0), new Vector3d(1, 0, 0), new Vector3d(0, 1, 0),
				new Vector3d(0, 0, 1))) {
			Vector3d a = point.transformed(expected), b = point.transformed(actual);
			assertEquals(a.x, b.x, EPSILON);
			assertEquals(a.y, b.y, EPSILON);
			assertEquals(a.z, b.z, EPSILON);
		}
	}
}
