package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class MobileBaseJogControllerTest {
	private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
	private final List<Runnable> ticks = new ArrayList<>();
	private final List<ScheduledFuture<?>> futures = new ArrayList<>();
	private final List<MobileBase> bases = new ArrayList<>();
	private final List<Boolean> activity = new ArrayList<>();
	private MobileBaseJogController controller;

	@BeforeEach
	void createController() {
		doAnswer(invocation -> {
			ticks.add((Runnable) invocation.getArguments()[0]);
			ScheduledFuture<?> future = mock(ScheduledFuture.class);
			futures.add(future);
			return future;
		}).when(executor).scheduleWithFixedDelay(any(Runnable.class), eq(30L), eq(30L), eq(TimeUnit.MILLISECONDS));
		controller = new MobileBaseJogController(executor);
		controller.setMotionListener(() -> activity.add(controller.isMoving()));
	}

	@AfterEach
	void closeController() {
		controller.close();
		for (MobileBase base : bases) {
			verify(base, never()).connect();
		}
	}

	@Test
	void canonicalWalkMappingRepeatsHeldValuesAndNeutralStops() {
		MobileBase base = bind();
		String[] axes = {"r-joy-up-down", "l-joy-left-right", "r-joy-left-right"};
		double[][] expected = {{-.4, 0, 0}, {0, -.2, 0}, {0, 0, -.2}};
		int count = 0;
		for (int i = 0; i < axes.length; i++) {
			for (float sign : new float[]{1, -1}) {
				controller.onEvent(axes[i], sign);
				tick();
				tick();
				List<TransformNR> commands = walks(base, count + 2);
				for (int j = count; j < count + 2; j++) {
					assertTransform(commands.get(j), expected[i][0] * sign, expected[i][1] * sign, 0,
							expected[i][2] * sign, 0);
				}
				count += 2;
				controller.onEvent(axes[i], 0);
				tick();
				walks(base, count);
			}
		}
		verify(base, times(18)).isAvailable();
		verifyNoMoreInteractions(base);
	}

	@Test
	void everyStickParticipatesInMovementThresholdButLeftYDoesNotChangeWalkTransform() {
		MobileBase base = bind();
		String[] axes = {"r-joy-up-down", "l-joy-left-right", "r-joy-left-right", "l-joy-up-down"};
		int count = 0;
		for (String axis : axes) {
			for (float sign : new float[]{1, -1}) {
				controller.onEvent(axis, sign * .0009f);
				tick();
				walks(base, count);
				controller.onEvent(axis, sign * .0011f);
				tick();
				List<TransformNR> commands = walks(base, ++count);
				if (axis.equals("l-joy-up-down")) {
					assertTransform(commands.get(count - 1), 0, 0, 0, 0, 0);
				}
				controller.onEvent(axis, 0);
			}
		}
		controller.onEvent("l-joy-up-down", 1);
		tick();
		assertTransform(walks(base, ++count).get(count - 1), 0, 0, 0, 0, 0);
	}

	@Test
	void positiveYCapturesTipsAndPosesWithPhysicalMappingUntilPositiveXRestoresIdentity() throws Exception {
		MobileBase base = bind();
		HashMap<DHParameterKinematics, TransformNR> tips = new HashMap<>();
		tips.put(mock(DHParameterKinematics.class), new TransformNR());
		TransformNR imu = new TransformNR(2, 3, 4);
		stubCurrentTips(base, tips);
		when(base.getIMUFromCentroid()).thenReturn(imu);
		sticks(.5f, -.75f, .25f, -.5f);
		controller.onEvent("y-mode", 0);
		controller.onEvent("y-mode", -1);
		tick();
		walks(base, 1);
		verify(base, never()).getTipLocations();
		controller.onEvent("y-mode", 1);
		tick();
		controller.onEvent("y-mode", 0);
		controller.onEvent("x-mode", 0);
		controller.onEvent("x-mode", -1);
		tick();
		ArgumentCaptor<TransformNR> poses = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(2)).pose(poses.capture(), same(imu), eq(tips));
		for (TransformNR pose : poses.getAllValues()) {
			assertTransform(pose, 0, 2.5, -5, 7.5, -2.5);
		}
		verify(base).getLegs();
		walks(base, 1);
		controller.onEvent("x-mode", 1);
		tick();
		poses = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(3)).pose(poses.capture(), same(imu), eq(tips));
		assertTransform(poses.getAllValues().get(2), 0, 0, 0, 0, 0);
		assertTransform(walks(base, 2).get(1), -.2, .15, 0, -.05, 0);
		tick();
		walks(base, 3);
		verify(base, times(3)).pose(any(TransformNR.class), same(imu), eq(tips));
	}

	@Test
	void absentTargetAndUnmappedButtonsDoNotCreateMotionOrDiscoverDevices() {
		sticks(1, 1, 1, 1);
		controller.onEvent("y-mode", 1);
		assertFalse(controller.getMobileBase().isPresent());
		verifyZeroInteractions(executor);
		MobileBase base = bind();
		tick();
		String[] ignored = {"a-mode", "b-mode", "l-trig-button", "r-trig-button", "analog-trig", "arrow-up-down",
				"arrow-left-right", "start", "select", "unknown"};
		for (String name : ignored) {
			for (float value : new float[]{1, -1, 0}) {
				controller.onEvent(name, value);
				tick();
			}
		}
		verify(base, times(1 + ignored.length * 3)).isAvailable();
		verifyNoMoreInteractions(base);
	}

	@Test
	void switchingBaseClearsHeldValuesAndPoseAndInvalidatesOldRunnable() throws Exception {
		MobileBase first = bind();
		when(first.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
		when(first.getIMUFromCentroid()).thenReturn(new TransformNR());
		sticks(1, 1, 1, 1);
		controller.onEvent("y-mode", 1);
		tick();
		verify(first).pose(any(TransformNR.class), any(TransformNR.class),
				org.mockito.Matchers.<HashMap<DHParameterKinematics, TransformNR>>any());
		MobileBase second = bind();
		verify(futures.get(0)).cancel(false);
		assertSame(second, controller.getMobileBase().get());
		tick();
		verify(second).isAvailable();
		verifyNoMoreInteractions(second);
		controller.onEvent("r-joy-up-down", 1);
		ticks.get(0).run();
		walks(second, 0);
		verify(first, times(1)).isAvailable();
		tick();
		assertTransform(walks(second, 1).get(0), -.4, 0, 0, 0, 0);
		verify(second, never()).getTipLocations();
	}

	@Test
	void disconnectedBaseDropsBindingAndRebindingRequiresFreshEvents() {
		MobileBase base = bind();
		sticks(1, 1, 1, 1);
		when(base.isAvailable()).thenReturn(false);
		tick();
		assertFalse(controller.getMobileBase().isPresent());
		verify(futures.get(0)).cancel(false);
		walks(base, 0);
		sticks(-1, -1, -1, -1);
		controller.onEvent("y-mode", 1);
		when(base.isAvailable()).thenReturn(true);
		ticks.get(0).run();
		verify(base, times(1)).isAvailable();
		controller.setMobileBase(Optional.of(base));
		tick();
		walks(base, 0);
		verify(base, never()).getTipLocations();
		controller.onEvent("r-joy-up-down", -.5f);
		tick();
		assertTransform(walks(base, 1).get(0), .2, 0, 0, 0, 0);
	}

	@Test
	void closeCancelsTaskDropsBindingAndStopsExecutor() {
		MobileBase base = bind();
		sticks(1, 1, 1, 1);
		controller.close();
		assertFalse(controller.getMobileBase().isPresent());
		verify(futures.get(0)).cancel(false);
		verify(executor).shutdown();
		controller.onEvent("r-joy-up-down", 1);
		ticks.get(0).run();
		verify(base).stopDrive();
		verifyNoMoreInteractions(base);
	}

	@Test
	void cancelledTaskCannotDriveTheSameBaseAfterRebinding() {
		MobileBase base = bind();
		Runnable stale = ticks.get(0);
		controller.setMobileBase(Optional.empty());
		controller.setMobileBase(Optional.of(base));
		controller.onEvent("r-joy-up-down", 1);
		stale.run();
		verify(base, never()).DriveArc(any(TransformNR.class), anyDouble());
		tick();
		walks(base, 1);
	}

	@Test
	void closedControllerCannotBeRebound() {
		MobileBase base = bind();
		controller.close();
		assertThrows(IllegalStateException.class, () -> controller.setMobileBase(Optional.of(base)));
		assertEquals(Optional.empty(), controller.getMobileBase());
	}

	@Test
	void poseModeKeepsTheMovedBodyOriginAndWalkRestoresThatOrigin() throws Exception {
		MobileBase base = bind();
		TransformNR origin = new TransformNR(70, -30, 20,
				new com.neuronrobotics.sdk.addons.kinematics.math.RotationNR(0, 35, 0));
		TransformNR imu = new TransformNR(4, 3, 2);
		when(base.getFiducialToGlobalTransform()).thenReturn(origin);
		when(base.getIMUFromCentroid()).thenReturn(imu);
		HashMap<DHParameterKinematics, TransformNR> tips = new HashMap<>();
		stubCurrentTips(base, tips);
		controller.onEvent("y-mode", 1);
		controller.onEvent("r-joy-up-down", -.5f);
		tick();
		controller.onEvent("r-joy-up-down", 0);
		controller.onEvent("x-mode", 1);
		tick();
		ArgumentCaptor<TransformNR> poses = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(2)).pose(poses.capture(), same(imu), eq(tips));
		TransformNR actual = imu.times(poses.getAllValues().get(0)).times(imu.inverse());
		TransformNR expected = origin.times(imu).times(new TransformNR(0, 0, 5)).times(imu.inverse());
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++) {
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 1e-8);
				TransformNR restored = imu.times(poses.getAllValues().get(1)).times(imu.inverse());
				assertEquals(origin.getMatrixTransform().get(row, column),
						restored.getMatrixTransform().get(row, column), 1e-8);
			}
	}

	@Test
	void enteringNeutralPoseAnchorsCurrentTipsRatherThanHomePositions() throws Exception {
		MobileBase base = bind();
		DHParameterKinematics leg = mock(DHParameterKinematics.class);
		ArrayList<DHParameterKinematics> legs = new ArrayList<>();
		legs.add(leg);
		when(base.getLegs()).thenReturn(legs);
		TransformNR currentTip = new TransformNR(80, -30, 25);
		when(leg.getCurrentTaskSpaceTransform()).thenReturn(currentTip);
		HashMap<DHParameterKinematics, TransformNR> home = new HashMap<>();
		home.put(leg, new TransformNR(10, 20, 0));
		when(base.getTipLocations()).thenReturn(home);
		when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
		controller.onEvent("y-mode", 1);
		tick();
		ArgumentCaptor<HashMap> captured = ArgumentCaptor.forClass(HashMap.class);
		verify(base).pose(any(TransformNR.class), any(TransformNR.class), captured.capture());
		TransformNR anchored = (TransformNR) captured.getValue().get(leg);
		assertEquals(currentTip.getX(), anchored.getX(), 1e-8);
		assertEquals(currentTip.getY(), anchored.getY(), 1e-8);
		assertEquals(currentTip.getZ(), anchored.getZ(), 1e-8);
	}

	@Test
	void activityReportsTransitionsImmediatelyOnInputAndAfterNeutralTick() {
		bind();
		assertFalse(controller.isMoving());
		assertTrue(activity.isEmpty());
		controller.onEvent("r-joy-up-down", 1);
		assertTrue(controller.isMoving());
		assertEquals(java.util.Arrays.asList(true), activity);
		tick();
		tick();
		controller.onEvent("r-joy-up-down", .5f);
		assertEquals(java.util.Arrays.asList(true), activity);
		controller.onEvent("r-joy-up-down", 0);
		assertTrue(controller.isMoving());
		tick();
		assertFalse(controller.isMoving());
		tick();
		assertEquals(java.util.Arrays.asList(true, false), activity);
	}

	@Test
	void allAxesShareDeadbandAndMixedAxesStayActive() {
		bind();
		String[] axes = {"r-joy-up-down", "l-joy-left-right", "r-joy-left-right", "l-joy-up-down"};
		for (String axis : axes) {
			for (float sign : new float[]{1, -1}) {
				activity.clear();
				controller.onEvent(axis, sign * .0009f);
				tick();
				assertFalse(controller.isMoving());
				assertTrue(activity.isEmpty());
				controller.onEvent(axis, sign * .0011f);
				assertTrue(controller.isMoving());
				controller.onEvent(axis, sign * .0009f);
				assertTrue(controller.isMoving());
				tick();
				assertEquals(java.util.Arrays.asList(true, false), activity);
				controller.onEvent(axis, 0);
			}
		}
		activity.clear();
		sticks(1, 1, 1, 1);
		for (int i = 0; i < axes.length; i++) {
			controller.onEvent(axes[i], 0);
			assertTrue(controller.isMoving());
			tick();
			assertEquals(i < axes.length - 1, controller.isMoving());
		}
		assertEquals(java.util.Arrays.asList(true, false), activity);
	}

	@Test
	void neutralPoseNotificationObservesFinalPoseIncludingReturnToWalk() throws Exception {
		MobileBase base = bind();
		when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
		when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
		List<TransformNR> applied = new ArrayList<>();
		doAnswer(invocation -> {
			applied.add((TransformNR) invocation.getArguments()[0]);
			return true;
		}).when(base).pose(any(TransformNR.class), any(TransformNR.class),
				org.mockito.Matchers.<HashMap<DHParameterKinematics, TransformNR>>any());
		List<TransformNR> released = new ArrayList<>();
		controller.setMotionListener(() -> {
			activity.add(controller.isMoving());
			if (!controller.isMoving())
				released.add(applied.get(applied.size() - 1));
		});
		for (boolean returnToWalk : new boolean[]{false, true}) {
			controller.onEvent("y-mode", 1);
			controller.onEvent("r-joy-up-down", 1);
			tick();
			assertEquals(-10, applied.get(applied.size() - 1).getZ(), 1e-6);
			controller.onEvent("r-joy-up-down", 0);
			if (returnToWalk)
				controller.onEvent("x-mode", 1);
			int before = released.size();
			assertTrue(controller.isMoving());
			tick();
			assertEquals(before + 1, released.size());
			assertTransform(released.get(before), 0, 0, 0, 0, 0);
			assertFalse(controller.isMoving());
		}
		assertEquals(java.util.Arrays.asList(true, false, true, false), activity);
	}

	@Test
	void neutralModeButtonsDoNotReportMotion() {
		MobileBase base = bind();
		when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
		when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
		for (String button : new String[]{"y-mode", "x-mode", "unknown"}) {
			controller.onEvent(button, 1);
			assertFalse(controller.isMoving());
			tick();
			assertFalse(controller.isMoving());
		}
		assertTrue(activity.isEmpty());
	}

	@Test
	void resetUnbindReplacementAndCloseReleaseActivityOnce() {
		MobileBase first = bind();
		controller.onEvent("r-joy-up-down", 1);
		controller.reset();
		tick();
		assertFalse(controller.isMoving());
		walks(first, 0);
		controller.onEvent("r-joy-up-down", 1);
		bind();
		assertFalse(controller.isMoving());
		controller.onEvent("r-joy-up-down", 1);
		controller.setMobileBase(Optional.empty());
		controller.onEvent("r-joy-up-down", 1);
		assertFalse(controller.isMoving());
		bind();
		controller.onEvent("r-joy-up-down", 1);
		controller.close();
		controller.close();
		controller.onEvent("r-joy-up-down", 1);
		assertFalse(controller.isMoving());
		assertEquals(java.util.Arrays.asList(true, false, true, false, true, false, true, false), activity);
	}

	@Test
	void disconnectAndDriveOrAvailabilityErrorsReleaseActivity() {
		for (int failure = 0; failure < 3; failure++) {
			MobileBase base = bind();
			controller.onEvent("r-joy-up-down", 1);
			if (failure == 0)
				when(base.isAvailable()).thenReturn(false);
			else if (failure == 1)
				doThrow(new IllegalStateException("drive failed")).when(base).DriveArc(any(TransformNR.class), anyDouble());
			else
				when(base.isAvailable()).thenThrow(new IllegalStateException("availability failed"));
			tick();
			assertFalse(controller.isMoving());
			assertEquals(Optional.empty(), controller.getMobileBase());
			tick();
		}
		assertEquals(java.util.Arrays.asList(true, false, true, false, true, false), activity);
	}

	@Test
	void failingStopStillReleasesActivityDuringResetAndClose() {
		MobileBase base = bind();
		doThrow(new IllegalStateException("stop failed")).when(base).stopDrive();
		controller.onEvent("r-joy-up-down", 1);
		assertThrows(IllegalStateException.class, () -> controller.reset());
		assertFalse(controller.isMoving());
		controller.onEvent("r-joy-up-down", 1);
		assertThrows(IllegalStateException.class, () -> controller.close());
		assertFalse(controller.isMoving());
		assertTrue(controller.isClosed());
		assertEquals(Optional.empty(), controller.getMobileBase());
		verify(executor).shutdown();
		assertEquals(java.util.Arrays.asList(true, false, true, false), activity);
	}

	@Test
	void failedStopDuringReplacementLeavesNoUnscheduledBinding() {
		MobileBase first = bind();
		MobileBase replacement = mock(MobileBase.class);
		controller.onEvent("r-joy-up-down", 1);
		doThrow(new IllegalStateException("stop failed")).when(first).stopDrive();
		assertThrows(IllegalStateException.class, () -> controller.setMobileBase(Optional.of(replacement)));
		assertFalse(controller.isMoving());
		assertEquals(Optional.empty(), controller.getMobileBase());
		controller.setMobileBase(Optional.of(replacement));
		assertEquals(Optional.of(replacement), controller.getMobileBase());
		verify(executor, times(2)).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(),
				any(TimeUnit.class));
	}

	@Test
	void staleTicksCannotReleaseReplacementOrReboundActivityEvenWithPendingNeutral() {
		MobileBase first = bind();
		controller.onEvent("r-joy-up-down", 1);
		Runnable stale = ticks.get(0);
		bind();
		for (MobileBase target : new MobileBase[]{controller.getMobileBase().get(), first}) {
			controller.setMobileBase(Optional.of(target));
			controller.onEvent("r-joy-up-down", 1);
			int transitions = activity.size();
			stale.run();
			assertTrue(controller.isMoving());
			controller.onEvent("r-joy-up-down", 0);
			stale.run();
			assertTrue(controller.isMoving());
			assertEquals(transitions, activity.size());
			tick();
			assertFalse(controller.isMoving());
		}
	}

	@Test
	void listenerRegistrationRejectsNullAndDoesNotEmitSyntheticTransitions() {
		bind();
		assertThrows(NullPointerException.class, () -> controller.setMotionListener(null));
		controller.onEvent("l-joy-up-down", 1);
		List<Boolean> replacement = new ArrayList<>();
		controller.setMotionListener(() -> replacement.add(controller.isMoving()));
		assertTrue(replacement.isEmpty());
		controller.reset();
		assertEquals(java.util.Arrays.asList(true), activity);
		assertEquals(java.util.Arrays.asList(false), replacement);
	}

	private static void stubCurrentTips(MobileBase base, HashMap<DHParameterKinematics, TransformNR> tips) {
		when(base.getLegs()).thenReturn(new ArrayList<>(tips.keySet()));
		for (DHParameterKinematics leg : tips.keySet())
			when(leg.getCurrentTaskSpaceTransform()).thenReturn(tips.get(leg));
	}

	private MobileBase bind() {
		MobileBase base = mock(MobileBase.class);
		bases.add(base);
		when(base.isAvailable()).thenReturn(true);
		when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
		controller.setMobileBase(Optional.of(base));
		verify(executor, times(bases.size())).scheduleWithFixedDelay(any(Runnable.class), eq(30L), eq(30L),
				eq(TimeUnit.MILLISECONDS));
		return base;
	}

	private void tick() {
		ticks.get(ticks.size() - 1).run();
	}

	private void sticks(float rightY, float leftX, float rightX, float leftY) {
		controller.onEvent("r-joy-up-down", rightY);
		controller.onEvent("l-joy-left-right", leftX);
		controller.onEvent("r-joy-left-right", rightX);
		controller.onEvent("l-joy-up-down", leftY);
	}

	private List<TransformNR> walks(MobileBase base, int count) {
		ArgumentCaptor<TransformNR> commands = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(count)).DriveArc(commands.capture(), eq(.002));
		return commands.getAllValues();
	}

	private static void assertTransform(TransformNR actual, double x, double y, double z, double yaw, double pitch) {
		assertEquals(x, actual.getX(), 1e-6);
		assertEquals(y, actual.getY(), 1e-6);
		assertEquals(z, actual.getZ(), 1e-6);
		assertEquals(0, actual.getRotation().getRotationTiltDegrees(), 1e-6);
		assertEquals(yaw, actual.getRotation().getRotationAzimuthDegrees(), 1e-6);
		assertEquals(pitch, actual.getRotation().getRotationElevationDegrees(), 1e-6);
	}
}
