package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class WalkingSpeedSettingsTest {
	@Test
	void validStoredNumbersAndStringsAreLoaded() {
		for (Object value : new Object[]{0.25, "0.25", " 0.25 "}) {
			assertEquals(0.25, WalkingSpeedSettings.load(() -> value));
		}
	}

	@Test
	void malformedStoredValuesAlwaysFallBackWithoutWriting() {
		for (Object value : new Object[]{null, "", "invalid", "0,25", true, new Object(), 0, -1, Double.NaN,
				Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, "NaN", "Infinity", "1e999"}) {
			assertEquals(0.1, WalkingSpeedSettings.load(() -> value));
		}
	}

	@Test
	void invalidValuesCannotReachStorageOrFlush() {
		List<Double> writes = new ArrayList<>();
		List<String> flushes = new ArrayList<>();
		for (double value : new double[]{0, -0.0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			assertThrows(IllegalArgumentException.class, () -> WalkingSpeedSettings.validate(value));
			assertThrows(IllegalArgumentException.class,
					() -> WalkingSpeedSettings.save(value, writes::add, () -> flushes.add("flush")));
		}
		assertTrue(writes.isEmpty());
		assertTrue(flushes.isEmpty());
	}

	@Test
	void validSaveWritesBeforeFlushingIncludingFiniteExtremes() {
		List<String> events = new ArrayList<>();
		for (double value : new double[]{Double.MIN_VALUE, 0.1, 0.25, Double.MAX_VALUE}) {
			WalkingSpeedSettings.validate(value);
			WalkingSpeedSettings.save(value, speed -> events.add("write:" + speed), () -> events.add("flush"));
			assertEquals(Arrays.asList("write:" + value, "flush"), events);
			events.clear();
		}
	}
}
