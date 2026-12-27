package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.robot.gamecontroller.HardwareControllerSession.Device;
import com.commonwealthrobotics.robot.gamecontroller.HardwareControllerSession.InputRouter;
import com.commonwealthrobotics.robot.gamecontroller.ProjectControllerSettings.Selection;

import net.java.games.input.Controller;

class HardwareControllerSessionTest {
	private final List<Map.Entry<String, Float>> events = new ArrayList<>();
	private final InputRouter router = new InputRouter((name, value) -> events.add(event(name, value)));

	@Test
	void routesOnlyMappedChangesAndCopiesMapping() {
		Map<String, String> mapping = new LinkedHashMap<>();
		mapping.put("l-joy-up-down", "axis-y");
		router.activate(mapping);
		mapping.put("l-joy-up-down", "different");
		router.accept("axis-y", 0, true);
		router.accept("unmapped", 1, true);
		router.accept("axis-y", .5f, true);
		router.accept("axis-y", .5f, true);
		router.accept("axis-y", -.5f, true);
		router.accept("axis-y", 0, true);
		assertEquals(
				Arrays.asList(event("l-joy-up-down", .5f), event("l-joy-up-down", -.5f), event("l-joy-up-down", 0)),
				events);
	}

	@Test
	void trainingAndUnfocusedInputsRequireNeutralBeforeRearming() {
		router.accept("axis-y", 1, false);
		router.activate(Collections.singletonMap("l-joy-up-down", "axis-y"));
		router.accept("axis-y", .5f, true);
		assertTrue(events.isEmpty());
		router.accept("axis-y", 0, true);
		router.accept("axis-y", .5f, true);
		router.release();
		router.accept("axis-y", .25f, false);
		router.accept("axis-y", .25f, true);
		assertEquals(Arrays.asList(event("l-joy-up-down", .5f), event("l-joy-up-down", 0)), events);
		router.accept("axis-y", 0, false);
		router.accept("axis-y", -.5f, true);
		assertEquals(event("l-joy-up-down", -.5f), events.get(2));
	}

	@Test
	void releaseIsIdempotentAndRemappingReleasesOldControls() {
		router.activate(Collections.singletonMap("l-joy-up-down", "axis-y"));
		router.accept("axis-y", 1, true);
		router.activate(Collections.singletonMap("r-joy-up-down", "axis-y"));
		router.accept("axis-y", 1, true);
		router.release();
		router.release();
		assertEquals(Arrays.asList(event("l-joy-up-down", 1), event("l-joy-up-down", 0)), events);
		router.accept("axis-y", 0, true);
		router.accept("axis-y", 1, true);
		assertEquals(event("r-joy-up-down", 1), events.get(2));
	}

	@Test
	void clearReleasesAndDiscardsMappingAndHeldState() {
		router.activate(Collections.singletonMap("l-joy-up-down", "axis-y"));
		router.accept("axis-y", 1, true);
		router.clear();
		router.accept("axis-y", .5f, true);
		assertEquals(Arrays.asList(event("l-joy-up-down", 1), event("l-joy-up-down", 0)), events);
		router.clear();
		router.activate(Collections.singletonMap("r-joy-up-down", "axis-y"));
		router.accept("axis-y", 1, true);
		assertEquals(event("r-joy-up-down", 1), events.get(2));
	}

	@Test
	void endpointBaselineIsSilentAndNormalizesTriggerTravel() {
		router.seedBaseline("trigger", -1);
		router.activate(Collections.singletonMap("analog-trig", "trigger"));
		router.accept("trigger", -1, true);
		assertTrue(events.isEmpty());
		router.accept("trigger", 0, true);
		router.accept("trigger", 1, true);
		router.accept("trigger", -1, true);
		assertEquals(Arrays.asList(event("analog-trig", .5f), event("analog-trig", 1), event("analog-trig", 0)),
				events);
	}

	@Test
	void heldTriggerRearmsNearItsSeededBaselineRatherThanAtRawZero() {
		router.seedBaseline("trigger", -1);
		router.accept("trigger", 1, false);
		router.activate(Collections.singletonMap("analog-trig", "trigger"));
		router.accept("trigger", 0, true);
		assertTrue(events.isEmpty());
		router.accept("trigger", -.95f, true);
		router.accept("trigger", 1, true);
		router.release();
		router.accept("trigger", 1, true);
		assertEquals(Arrays.asList(event("analog-trig", 1), event("analog-trig", 0)), events);
		router.accept("trigger", -1, false);
		router.accept("trigger", 0, true);
		assertEquals(event("analog-trig", .5f), events.get(2));
	}

	@Test
	void oppositeEndpointBaselineAndClearDoNotLeakCalibration() {
		router.seedBaseline("trigger", 1);
		router.activate(Collections.singletonMap("analog-trig", "trigger"));
		router.accept("trigger", 1, true);
		router.accept("trigger", 0, true);
		router.accept("trigger", -1, true);
		router.accept("trigger", 1, true);
		assertEquals(Arrays.asList(event("analog-trig", -.5f), event("analog-trig", -1), event("analog-trig", 0)),
				events);
		router.clear();
		router.activate(Collections.singletonMap("analog-trig", "trigger"));
		router.accept("trigger", 0, true);
		assertEquals(3, events.size());
		router.accept("trigger", 1, true);
		assertEquals(event("analog-trig", 1), events.get(3));
	}

	@Test
	void neutralDeadzoneSuppressesJitterAndRearmsHeldAxis() {
		router.accept("axis", 1, false);
		router.activate(Collections.singletonMap("l-joy-up-down", "axis"));
		router.accept("axis", .1f, true);
		assertTrue(events.isEmpty());
		router.accept("axis", .099f, true);
		router.accept("axis", .5f, true);
		router.accept("axis", -.099f, true);
		router.accept("axis", .099f, true);
		assertEquals(Arrays.asList(event("l-joy-up-down", .5f), event("l-joy-up-down", 0)), events);
	}

	@Test
	void deviceFilteringPreservesEnvironmentIndicesAndDistinguishesDuplicateNames() {
		Controller keyboard = controller("keyboard", Controller.Type.KEYBOARD);
		Controller first = controller("same pad", Controller.Type.GAMEPAD);
		Controller mouse = controller("mouse", Controller.Type.MOUSE);
		Controller second = controller("same pad", Controller.Type.STICK);
		List<Device> devices = HardwareControllerSession.devices(new Controller[]{keyboard, first, mouse, second});
		assertEquals(2, devices.size());
		assertSame(first, devices.get(0).controller);
		assertEquals(1, devices.get(0).index);
		assertSame(second, devices.get(1).controller);
		assertEquals(3, devices.get(1).index);
		Selection selection = new Selection("same pad", 3, Collections.emptyMap());
		assertFalse(devices.get(0).matches(selection));
		assertTrue(devices.get(1).matches(selection));
		assertFalse(devices.get(1).matches(new Selection("other pad", 3, Collections.emptyMap())));
		assertTrue(HardwareControllerSession.devices(new Controller[]{keyboard, mouse}).isEmpty());
		assertTrue(HardwareControllerSession.devices(new Controller[0]).isEmpty());
	}

	@Test
	void decodeRejectsInvalidValuesAndCleansTinyValues() {
		for (float value : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1.01f, 1.01f}) {
			HardwareControllerSession.decode("axis", value, (name, decoded) -> events.add(event(name, decoded)));
			HardwareControllerSession.decode("pov", value, (name, decoded) -> events.add(event(name, decoded)));
		}
		assertTrue(events.isEmpty());
		for (float value : new float[]{-1, -.5f, -.00001f, 0, .00001f, .5f, 1})
			HardwareControllerSession.decode("axis", value, (name, decoded) -> events.add(event(name, decoded)));
		assertEquals(Arrays.asList(event("axis", -1), event("axis", -.5f), event("axis", 0), event("axis", 0),
				event("axis", 0), event("axis", .5f), event("axis", 1)), events);
	}

	@Test
	void decodeExpandsEveryPovDirectionAndCenteredState() {
		float diagonal = (float) Math.sqrt(.5);
		float[][] expected = {{0, 0}, {diagonal, diagonal}, {1, 0}, {diagonal, -diagonal}, {0, -1},
				{-diagonal, -diagonal}, {-1, 0}, {-diagonal, diagonal}, {0, 1}};
		for (int direction = 0; direction < expected.length; direction++) {
			Map<String, Float> decoded = new LinkedHashMap<>();
			HardwareControllerSession.decode("pov", direction / 8f, decoded::put);
			assertEquals(2, decoded.size());
			assertEquals(expected[direction][0], decoded.get("pov-up-down"), .00001f);
			assertEquals(expected[direction][1], decoded.get("pov-left-right"), .00001f);
		}
	}

	private static Controller controller(String name, Controller.Type type) {
		Controller controller = mock(Controller.class);
		when(controller.getName()).thenReturn(name);
		when(controller.getType()).thenReturn(type);
		return controller;
	}

	private static Map.Entry<String, Float> event(String name, float value) {
		return new AbstractMap.SimpleImmutableEntry<>(name, value);
	}
}
