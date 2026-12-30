package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

class ControllerRestorationParkingTest {
	@Test
	void parkedPoseMappingCannotOverwriteBuilderButNewMeaningfulInputResumesIt() {
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		List<Runnable> ticks = new ArrayList<>();
		doAnswer(call -> {
			ticks.add((Runnable) call.getArguments()[0]);
			return mock(ScheduledFuture.class);
		}).when(executor).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any(TimeUnit.class));
		MobileBase base = mock(MobileBase.class);
		when(base.isAvailable()).thenReturn(true);
		ControllerMapping mapping = mock(ControllerMapping.class);
		when(mapping.getModeStatus()).thenReturn(ControllerMapping.ModeStatus.UNAVAILABLE);
		MobileBaseJogController controller = new MobileBaseJogController(executor);
		try {
			controller.bind(base, mapping);
			ticks.get(0).run();
			verify(mapping).run();
			assertTrue(controller.beginRestoration(true));
			verify(mapping).reset();
			controller.onEvent("axis", 1);
			verify(mapping, never()).onEvent("axis", 1);
			ticks.get(0).run();
			controller.endRestoration();
			ticks.get(0).run();
			controller.onEvent("axis", 0);
			ticks.get(0).run();
			verify(mapping, times(1)).run();
			assertSame(base, controller.getMobileBase().get());
			verify(mapping, never()).close();
			controller.onEvent("y-mode", 1);
			ticks.get(0).run();
			verify(mapping, times(2)).run();
			when(mapping.isMoving()).thenReturn(true);
			controller.onEvent("axis", 1);
			ticks.get(0).run();
			verify(mapping, times(3)).run();
			assertFalse(controller.beginRestoration(true));
			assertTrue(controller.beginRestoration(false));
		} finally {
			controller.close();
		}
	}

	@Test
	void motionEndingWhileParkedStillPublishesTheStopTransition() {
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		List<Runnable> ticks = new ArrayList<>();
		doAnswer(call -> {
			ticks.add((Runnable) call.getArguments()[0]);
			return mock(ScheduledFuture.class);
		}).when(executor).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any(TimeUnit.class));
		MobileBase base = mock(MobileBase.class);
		when(base.isAvailable()).thenReturn(true);
		ControllerMapping mapping = mock(ControllerMapping.class);
		when(mapping.getModeStatus()).thenReturn(ControllerMapping.ModeStatus.UNAVAILABLE);
		when(mapping.isMoving()).thenReturn(true);
		MobileBaseJogController controller = new MobileBaseJogController(executor);
		List<Boolean> transitions = new ArrayList<>();
		controller.setMotionListener(() -> transitions.add(controller.isMoving()));
		try {
			controller.bind(base, mapping);
			assertTrue(controller.isMoving());
			// Restoration that begins during motion parks the controller without stopping it first
			assertTrue(controller.beginRestoration(false));
			when(mapping.isMoving()).thenReturn(false);
			controller.endRestoration();
			ticks.get(0).run();
			assertFalse(controller.isMoving(), "a parked controller must still observe motion ending");
			assertEquals(Arrays.asList(true, false), transitions);
		} finally {
			controller.close();
		}
	}
}
