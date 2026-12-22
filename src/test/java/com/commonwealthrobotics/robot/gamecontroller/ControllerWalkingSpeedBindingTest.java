package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

class ControllerWalkingSpeedBindingTest {
	@Test
	void appliesLatestValueBeforeSchedulingAndRetainsItAcrossReplacementAndReset() {
		ScheduledExecutorService executor = executor();
		MobileBase base = mock(MobileBase.class);
		ControllerMapping first = profile(true);
		ControllerMapping second = profile(true);
		try (MobileBaseJogController controller = new MobileBaseJogController(executor)) {
			controller.setWalkingSpeedMetersPerSecond(.15);
			controller.bind(base, first);
			InOrder order = inOrder(first, executor);
			order.verify(first).setWalkingSpeedMetersPerSecond(.15);
			order.verify(executor).scheduleWithFixedDelay(any(Runnable.class), eq(30L), eq(30L),
					eq(TimeUnit.MILLISECONDS));
			assertTrue(controller.supportsWalkingSpeedOverride());
			controller.setWalkingSpeedMetersPerSecond(.25);
			verify(first).setWalkingSpeedMetersPerSecond(.25);
			controller.reset();
			verify(first).reset();
			assertEquals(.25, controller.getWalkingSpeedMetersPerSecond());
			controller.bind(base, second);
			verify(first).close();
			verify(second).setWalkingSpeedMetersPerSecond(.25);
		}
		verify(second).close();
	}

	@Test
	void legacyProfilesRetainTheirOwnPolicyAndSupportChangesAreReported() {
		AtomicInteger changes = new AtomicInteger();
		ControllerMapping legacy = profile(false);
		ControllerMapping supported = profile(true);
		try (MobileBaseJogController controller = new MobileBaseJogController(executor())) {
			controller.setWalkingSpeedSupportListener(changes::incrementAndGet);
			controller.bind(mock(MobileBase.class), legacy);
			controller.setWalkingSpeedMetersPerSecond(.3);
			assertFalse(controller.supportsWalkingSpeedOverride());
			verify(legacy, never()).setWalkingSpeedMetersPerSecond(anyDouble());
			controller.bind(mock(MobileBase.class), supported);
			verify(supported).setWalkingSpeedMetersPerSecond(.3);
			assertEquals(1, changes.get());
			controller.unbind();
			assertFalse(controller.supportsWalkingSpeedOverride());
			assertEquals(2, changes.get());
		}
	}

	@Test
	void invalidValuesDoNotChangeTheBoundProfileOrLastValue() {
		ControllerMapping mapping = profile(true);
		try (MobileBaseJogController controller = new MobileBaseJogController(executor())) {
			controller.setWalkingSpeedMetersPerSecond(.1);
			controller.bind(mock(MobileBase.class), mapping);
			for (double value : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
				assertThrows(IllegalArgumentException.class, () -> controller.setWalkingSpeedMetersPerSecond(value));
			assertEquals(.1, controller.getWalkingSpeedMetersPerSecond());
			verify(mapping, times(1)).setWalkingSpeedMetersPerSecond(anyDouble());
		}
	}

	@Test
	void rejectingSpeedConfigurationClosesMappingBeforeAnyTickCanRun() {
		ScheduledExecutorService executor = executor();
		ControllerMapping mapping = profile(true);
		doThrow(new IllegalStateException("Profile rejected speed")).when(mapping)
				.setWalkingSpeedMetersPerSecond(anyDouble());
		try (MobileBaseJogController controller = new MobileBaseJogController(executor)) {
			controller.bind(mock(MobileBase.class), mapping);
			assertFalse(controller.getMobileBase().isPresent());
			assertFalse(controller.supportsWalkingSpeedOverride());
			verify(mapping).close();
			verify(executor, never()).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(),
					any(TimeUnit.class));
		}
	}

	@Test
	void reentrantSupportCallbackCanUnbindWithoutSchedulingAStaleMapping() {
		ScheduledExecutorService executor = executor();
		ControllerMapping mapping = profile(true);
		try (MobileBaseJogController controller = new MobileBaseJogController(executor)) {
			controller.setWalkingSpeedSupportListener(() -> {
				if (controller.supportsWalkingSpeedOverride())
					controller.unbind();
			});
			controller.bind(mock(MobileBase.class), mapping);
			assertFalse(controller.getMobileBase().isPresent());
			verify(mapping).close();
			verify(executor, never()).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(),
					any(TimeUnit.class));
		}
	}

	private static ControllerMapping profile(boolean supported) {
		ControllerMapping profile = mock(ControllerMapping.class);
		when(profile.getModeStatus()).thenReturn(ControllerMapping.ModeStatus.UNAVAILABLE);
		when(profile.supportsWalkingSpeedOverride()).thenReturn(supported);
		return profile;
	}

	private static ScheduledExecutorService executor() {
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		ScheduledFuture<?> future = mock(ScheduledFuture.class);
		doReturn(future).when(executor).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(),
				any(TimeUnit.class));
		return executor;
	}
}
