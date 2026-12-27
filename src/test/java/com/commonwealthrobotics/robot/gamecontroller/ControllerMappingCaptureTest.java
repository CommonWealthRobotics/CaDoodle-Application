package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class ControllerMappingCaptureTest {
	private final AtomicLong clock = new AtomicLong();
	private final ControllerMappingCapture capture = new ControllerMappingCapture(Arrays.asList("first", "second"),
			clock::get);

	private void next() {
		assertTrue(capture.accept("button", 1));
		assertTrue(capture.accept("button", 0));
		clock.addAndGet(100);
	}

	@Test
	void capturesSequentiallyAndCompletesOnlyAfterFinalRelease() {
		Map<String, String> emptySnapshot = capture.mappings();
		assertEquals("first", capture.currentControl().get());
		assertTrue(capture.accept("button", 1));
		assertEquals("first", capture.currentControl().get());
		assertFalse(capture.accept("button", 1));
		assertTrue(capture.accept("button", 0));
		assertEquals("second", capture.currentControl().get());
		clock.set(100);
		assertTrue(capture.accept("axis", -1));
		assertFalse(capture.isComplete());
		assertTrue(capture.accept("axis", 0));
		assertTrue(capture.isComplete());
		assertFalse(capture.currentControl().isPresent());
		assertFalse(capture.accept("extra", 1));
		assertEquals("button", capture.mappings().get("first"));
		assertEquals("axis", capture.mappings().get("second"));
		assertTrue(emptySnapshot.isEmpty());
		assertThrows(UnsupportedOperationException.class, () -> capture.mappings().clear());
	}

	@Test
	void jitterDoesNotAccumulateAndActivationBoundaryIsInclusive() {
		for (int i = 0; i < 100; i++) {
			assertFalse(capture.accept("axis", 0.49f));
			assertFalse(capture.accept("axis", -0.49f));
		}
		assertTrue(capture.accept("axis", -0.5f));
		assertFalse(capture.accept("axis", 0.1f));
		assertTrue(capture.accept("axis", 0.099f));
	}

	@Test
	void mappedRawNameCannotBeReused() {
		next();
		assertFalse(capture.accept("button", -1));
		assertEquals(1, capture.mappings().size());
		assertTrue(capture.accept("other", 1));
	}

	@Test
	void releaseOfOtherControlCannotAdvanceAndHeldAxesMustReturnToNeutral() {
		assertFalse(capture.accept("heldBefore", 0.2f));
		assertTrue(capture.accept("button", 1));
		assertFalse(capture.accept("heldDuring", -1));
		assertFalse(capture.accept("unrelated", 0));
		assertEquals("first", capture.currentControl().get());
		assertTrue(capture.accept("button", 0));
		clock.set(100);
		assertFalse(capture.accept("heldBefore", 1));
		assertFalse(capture.accept("heldDuring", -1));
		assertFalse(capture.accept("heldDuring", 0));
		assertTrue(capture.accept("heldDuring", -1));
	}

	@Test
	void settleBlocksNewlyHeldControlsUntilTheyAreReleased() {
		assertTrue(capture.accept("button", 1));
		assertTrue(capture.accept("button", 0));
		clock.set(99);
		assertFalse(capture.accept("tooSoon", 1));
		clock.set(100);
		assertFalse(capture.accept("tooSoon", 1));
		assertFalse(capture.accept("tooSoon", 0));
		assertTrue(capture.accept("tooSoon", 1));
	}

	@Test
	void resetClearsProgressButRequiresHeldControlsToRelease() {
		assertTrue(capture.accept("button", 1));
		capture.reset();
		assertTrue(capture.mappings().isEmpty());
		assertEquals("first", capture.currentControl().get());
		assertFalse(capture.accept("button", 1));
		assertFalse(capture.accept("button", 0));
		assertTrue(capture.accept("button", 1));
		assertTrue(capture.accept("button", 0));
		capture.reset();
		assertTrue(capture.accept("button", 1));
	}

	@Test
	void invalidEventsAndBaselinesCannotChangeCapture() {
		String[] invalidNames = {null, "", " \t"};
		for (String raw : invalidNames) {
			capture.seedBaseline(raw, 1);
			assertFalse(capture.accept(raw, 1));
		}
		float[] invalidValues = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1.01f, -1.01f};
		for (float value : invalidValues) {
			capture.seedBaseline("button", value);
			assertFalse(capture.accept("button", value));
		}
		assertTrue(capture.mappings().isEmpty());
		assertTrue(capture.accept("button", 1));
	}

	@Test
	void rawNamesMayMatchCanonicalNames() {
		ControllerMappingCapture buttons = new ControllerMappingCapture(Arrays.asList("start", "select"), clock::get);
		buttons.seedBaseline("start", 0);
		assertTrue(buttons.accept("start", 1));
		assertTrue(buttons.accept("start", 0));
		clock.set(100);
		assertTrue(buttons.accept("select", 1));
		assertTrue(buttons.accept("select", 0));
		assertTrue(buttons.isComplete());
		assertEquals("start", buttons.mappings().get("start"));
		assertEquals("select", buttons.mappings().get("select"));
	}

	@Test
	void bothEndpointRestingAxesActivateAndReleaseRelativeToSeededNeutral() {
		for (float neutral : new float[]{-1, 1}) {
			ControllerMappingCapture axis = new ControllerMappingCapture(Collections.singletonList("trigger"),
					clock::get);
			axis.seedBaseline("raw", neutral);
			axis.seedBaseline("raw", 0);
			assertFalse(axis.accept("raw", neutral));
			assertFalse(axis.accept("raw", neutral * 0.95f));
			assertTrue(axis.accept("raw", -neutral));
			assertFalse(axis.accept("raw", 0));
			assertFalse(axis.isComplete());
			assertTrue(axis.accept("raw", neutral * 0.95f));
			assertTrue(axis.isComplete());
			axis.reset();
			assertFalse(axis.accept("raw", neutral));
			assertTrue(axis.accept("raw", 0));
		}
	}

	@Test
	void rejectsInvalidControlListsAndCopiesInput() {
		assertThrows(IllegalArgumentException.class, () -> new ControllerMappingCapture(Collections.emptyList()));
		assertThrows(IllegalArgumentException.class, () -> new ControllerMappingCapture(Arrays.asList("a", "a")));
		assertThrows(IllegalArgumentException.class, () -> new ControllerMappingCapture(Arrays.asList("a", null)));
		assertThrows(IllegalArgumentException.class,
				() -> new ControllerMappingCapture(Collections.singletonList(" ")));
		String[] controls = {"a"};
		ControllerMappingCapture copy = new ControllerMappingCapture(Arrays.asList(controls));
		controls[0] = "b";
		assertEquals("a", copy.currentControl().get());
	}
}
