package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;

import com.commonwealthrobotics.robot.gamecontroller.ControllerMapping.Mode;
import com.commonwealthrobotics.robot.gamecontroller.ControllerMapping.ModeStatus;
import java.util.ArrayList;
import java.util.Arrays;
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

import com.neuronrobotics.bowlerstudio.creature.JogThread;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class MobileBaseJogControllerTest {
	private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
	private final List<Runnable> ticks = new ArrayList<>();
	private final List<ScheduledFuture<?>> futures = new ArrayList<>();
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
	}

	@Test
	void loadedWalkMappingScalesBothSignsAndRepeatsHeldValues() {
		MobileBase base = bindFixture();
		String[] axes = {"r-joy-up-down", "l-joy-left-right", "r-joy-left-right", "l-joy-up-down"};
		double[][] velocities = {{-200, 0, 0}, {0, -100, 0}, {0, 0, -100}, {0, 0, 0}};
		double seconds = JogThread.getToseconds();
		int count = 0;
		for (int i = 0; i < axes.length; i++) {
			for (float sign : new float[]{1, -1}) {
				controller.onEvent(axes[i], sign);
				tick();
				tick();
				List<TransformNR> commands = walks(base, count + 2);
				for (int j = count; j < count + 2; j++)
					assertTransform(commands.get(j), velocities[i][0] * sign * seconds,
							velocities[i][1] * sign * seconds, 0, velocities[i][2] * sign * seconds, 0);
				count += 2;
				controller.onEvent(axes[i], 0);
				tick();
				walks(base, count);
			}
		}
		verify(base, times(8)).stopDrive();
		verify(base, never()).connect();
	}

	@Test
	void loadedAxesShareDeadbandAndNotifyOnlyAfterNeutralTick() {
		bindFixture();
		for (String axis : new String[]{"r-joy-up-down", "l-joy-left-right", "r-joy-left-right", "l-joy-up-down"}) {
			for (float sign : new float[]{1, -1}) {
				activity.clear();
				controller.onEvent(axis, sign * .0009f);
				tick();
				assertFalse(controller.isMoving());
				controller.onEvent(axis, sign * .0011f);
				assertTrue(controller.isMoving());
				tick();
				controller.onEvent(axis, 0);
				assertTrue(controller.isMoving());
				tick();
				assertEquals(Arrays.asList(true, false), activity);
			}
		}
	}

	@Test
	void loadedPoseUsesAttachmentCentroidCurrentTipsAndPlacedOrigin() throws Exception {
		MobileBase base = bindFixture();
		TransformNR origin = new TransformNR(70, -30, 20, new RotationNR(0, 35, 0));
		TransformNR imu = new TransformNR(90, 100, 110, new RotationNR(0, 20, 0));
		when(base.getFiducialToGlobalTransform()).thenReturn(origin);
		when(base.getIMUFromCentroid()).thenReturn(imu);
		when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR(10, 20, 30));
		DHParameterKinematics first = mock(DHParameterKinematics.class);
		DHParameterKinematics second = mock(DHParameterKinematics.class);
		when(base.getAllDHChains()).thenReturn(new ArrayList<>(Arrays.asList(first, second)));
		when(base.getLegs()).thenReturn(new ArrayList<>(Arrays.asList(first)));
		when(first.getRobotToFiducialTransform()).thenReturn(new TransformNR(2, 4, 6));
		when(second.getRobotToFiducialTransform()).thenReturn(new TransformNR(8, 10, 12));
		TransformNR currentTip = new TransformNR(80, -30, 25);
		when(first.getCurrentTaskSpaceTransform()).thenReturn(currentTip);
		controller.onEvent("y-mode", 1);
		controller.onEvent("r-joy-up-down", .5f);
		controller.onEvent("l-joy-left-right", -.75f);
		controller.onEvent("r-joy-left-right", .25f);
		controller.onEvent("l-joy-up-down", -.5f);
		tick();
		controller.onEvent("r-joy-up-down", 0);
		controller.onEvent("l-joy-left-right", 0);
		controller.onEvent("r-joy-left-right", 0);
		controller.onEvent("l-joy-up-down", 0);
		controller.onEvent("x-mode", 1);
		assertTrue(controller.isMoving());
		tick();
		assertFalse(controller.isMoving());
		ArgumentCaptor<TransformNR> commands = ArgumentCaptor.forClass(TransformNR.class);
		ArgumentCaptor<TransformNR> pivots = ArgumentCaptor.forClass(TransformNR.class);
		ArgumentCaptor<HashMap> tips = ArgumentCaptor.forClass(HashMap.class);
		verify(base, times(2)).pose(commands.capture(), pivots.capture(), tips.capture());
		TransformNR pivot = pivots.getValue();
		assertNotSame(imu, pivot);
		assertTransform(pivot, 15, 27, 39, 20, 0);
		assertMatrix(currentTip, (TransformNR) tips.getValue().get(first));
		verify(base, never()).getTipLocations();
		TransformNR delta = new TransformNR(0, 2.5, -5, new RotationNR(0, 7.5, -2.5));
		assertMatrix(origin.times(pivot).times(delta).times(pivot.inverse()),
				pivot.times(commands.getAllValues().get(0)).times(pivot.inverse()));
		assertMatrix(origin, pivot.times(commands.getAllValues().get(1)).times(pivot.inverse()));
		assertEquals(Arrays.asList(true, false), activity);
	}

	@Test
	void forwardsArbitraryInputAndPollsMappingOnEventTickAndReset() {
		MobileBase base = base();
		ControllerMapping mapping = mapping();
		controller.bind(base, mapping);
		when(mapping.isMoving()).thenReturn(true);
		controller.onEvent("profile-specific-input", .7f);
		verify(mapping).onEvent("profile-specific-input", .7f);
		assertTrue(controller.isMoving());
		tick();
		verify(mapping).run();
		when(mapping.isMoving()).thenReturn(false);
		controller.reset();
		verify(mapping).reset();
		assertEquals(Arrays.asList(true, false), activity);
		verify(base, never()).stopDrive();
	}

	@Test
	void unbindAndRebindSameBaseRejectOldTasksAndCloseEachMappingOnce() {
		MobileBase base = base();
		ControllerMapping first = mapping();
		ControllerMapping second = mapping();
		controller.bind(base, first);
		Runnable stale = ticks.get(0);
		controller.unbind();
		controller.bind(base, second);
		when(second.isMoving()).thenReturn(true);
		controller.onEvent("held", 1);
		stale.run();
		verify(first, never()).run();
		verify(second, never()).run();
		assertTrue(controller.isMoving());
		tick();
		verify(second).run();
		controller.close();
		controller.close();
		verify(first).close();
		verify(second).close();
		for (ScheduledFuture<?> future : futures)
			verify(future).cancel(false);
		verify(executor).shutdown();
		verify(base, never()).stopDrive();
		assertEquals(Arrays.asList(true, false), activity);
	}

	@Test
	void closedAndInvalidBindsCleanCandidates() {
		ControllerMapping invalid = mapping();
		assertThrows(NullPointerException.class, () -> controller.bind(null, invalid));
		verify(invalid).close();
		controller.close();
		ControllerMapping late = mapping();
		assertThrows(IllegalStateException.class, () -> controller.bind(base(), late));
		verify(late).close();
		assertEquals(Optional.empty(), controller.getMobileBase());
	}

	@Test
	void replacementInterruptedByCloseCallbackCleansUnscheduledCandidate() {
		ControllerMapping previous = mapping();
		ControllerMapping candidate = mapping();
		controller.bind(base(), previous);
		doAnswer(invocation -> {
			controller.close();
			return null;
		}).when(previous).close();
		controller.bind(base(), candidate);
		verify(previous).close();
		verify(candidate).close();
		assertTrue(controller.isClosed());
		assertFalse(controller.getMobileBase().isPresent());
		assertEquals(1, ticks.size());
	}

	@Test
	void schedulingFailureClosesCandidateAndLeavesNoBinding() {
		doThrow(new IllegalStateException("rejected")).when(executor).scheduleWithFixedDelay(any(Runnable.class),
				anyLong(), anyLong(), any(TimeUnit.class));
		ControllerMapping candidate = mapping();
		controller.bind(base(), candidate);
		verify(candidate).close();
		assertFalse(controller.getMobileBase().isPresent());
	}

	@Test
	void mappingErrorsAndDisconnectDetachCloseAndReleaseActivity() {
		for (int failure = 0; failure < 6; failure++) {
			MobileBase base = base();
			ControllerMapping mapping = mapping();
			controller.bind(base, mapping);
			when(mapping.isMoving()).thenReturn(true);
			controller.onEvent("held", 1);
			IllegalStateException error = new IllegalStateException("profile failure");
			if (failure == 0) {
				doThrow(error).when(mapping).run();
				tick();
			} else if (failure == 1) {
				doThrow(error).when(mapping).onEvent(anyString(), anyFloat());
				controller.onEvent("held", 0);
			} else if (failure == 2) {
				doThrow(error).when(mapping).reset();
				controller.reset();
			} else if (failure == 3) {
				when(mapping.isMoving()).thenThrow(error);
				tick();
			} else if (failure == 4) {
				when(base.isAvailable()).thenReturn(false);
				tick();
			} else {
				when(base.isAvailable()).thenThrow(error);
				tick();
			}
			assertFalse(controller.isMoving());
			assertFalse(controller.getMobileBase().isPresent());
			verify(mapping).close();
			verify(futures.get(futures.size() - 1)).cancel(false);
		}
		assertEquals(12, activity.size());
	}

	@Test
	void listenerAndCleanupErrorsDoNotKeepBindingOrExecutorAlive() {
		ControllerMapping mapping = mapping();
		controller.bind(base(), mapping);
		controller.setMotionListener(() -> {
			throw new IllegalStateException("listener");
		});
		doThrow(new IllegalStateException("close")).when(mapping).close();
		when(mapping.isMoving()).thenReturn(true);
		controller.onEvent("held", 1);
		assertFalse(controller.isMoving());
		assertFalse(controller.getMobileBase().isPresent());
		verify(mapping).close();
		controller.close();
		assertTrue(controller.isClosed());
		verify(executor).shutdown();
	}

	@Test
	void listenerRegistrationDoesNotNotifyAndResetReleasesLoadedInput() {
		MobileBase base = bindFixture();
		assertThrows(NullPointerException.class, () -> controller.setMotionListener(null));
		controller.onEvent("r-joy-up-down", 1);
		List<Boolean> replacement = new ArrayList<>();
		controller.setMotionListener(() -> replacement.add(controller.isMoving()));
		assertTrue(replacement.isEmpty());
		controller.reset();
		tick();
		walks(base, 0);
		assertEquals(Arrays.asList(false), replacement);
		assertEquals(Arrays.asList(true), activity);
	}

	@Test
	void scriptAssertionsDetachTheMappingAndReleaseActivity() {
		for (int failure = 0; failure < 4; failure++) {
			ControllerMapping mapping = mapping();
			controller.bind(base(), mapping);
			when(mapping.isMoving()).thenReturn(true);
			controller.onEvent("held", 1);
			assertTrue(controller.isMoving());
			AssertionError error = new AssertionError("script assertion");
			if (failure == 0) {
				doThrow(error).when(mapping).run();
				assertDoesNotThrow(this::tick);
			} else if (failure == 1) {
				doThrow(error).when(mapping).onEvent(anyString(), anyFloat());
				assertDoesNotThrow(() -> controller.onEvent("held", 0));
			} else if (failure == 2) {
				doThrow(error).when(mapping).reset();
				assertDoesNotThrow(controller::reset);
			} else {
				doThrow(error).when(mapping).close();
				assertDoesNotThrow(controller::unbind);
			}
			assertFalse(controller.getMobileBase().isPresent());
			assertFalse(controller.isMoving());
			verify(mapping).close();
		}
	}

	@Test
	void committedModeChangesOnlyOnTickAndNotifiesWithoutMotion() {
		List<ModeStatus> modes = new ArrayList<>();
		controller.setModeListener(() -> modes.add(controller.getModeStatus()));
		assertTrue(modes.isEmpty());
		assertThrows(NullPointerException.class, () -> controller.setModeListener(null));
		bindFixture();
		ModeStatus drive = new ModeStatus(Mode.DRIVE, Optional.of("X"), Optional.of("Y"));
		ModeStatus pose = new ModeStatus(Mode.POSE, Optional.of("X"), Optional.of("Y"));
		assertEquals(drive, controller.getModeStatus());
		controller.onEvent("y-mode", 1);
		assertEquals(drive, controller.getModeStatus());
		tick();
		assertEquals(pose, controller.getModeStatus());
		controller.onEvent("x-mode", 1);
		assertEquals(pose, controller.getModeStatus());
		tick();
		assertEquals(drive, controller.getModeStatus());
		controller.onEvent("y-mode", 1);
		tick();
		controller.reset();
		assertEquals(drive, controller.getModeStatus());
		tick();
		controller.unbind();
		controller.unbind();
		assertEquals(Arrays.asList(drive, pose, drive, pose, drive, ModeStatus.UNAVAILABLE), modes);
		assertTrue(activity.isEmpty());
	}

	@Test
	void modePollingCoversEventsResetAndLabelOnlyTransitions() {
		ControllerMapping mapping = mapping();
		controller.bind(base(), mapping);
		List<ModeStatus> modes = new ArrayList<>();
		controller.setModeListener(() -> modes.add(controller.getModeStatus()));
		ModeStatus drive = status(Mode.DRIVE);
		ModeStatus labeled = new ModeStatus(Mode.DRIVE, Optional.of("A"), Optional.empty());
		when(mapping.getModeStatus()).thenReturn(drive);
		controller.onEvent("custom", 1);
		controller.onEvent("custom", 1);
		when(mapping.getModeStatus()).thenReturn(labeled);
		controller.reset();
		assertEquals(Arrays.asList(drive, labeled), modes);
		assertFalse(controller.isMoving());
	}

	@Test
	void failuresDisconnectAndCloseClearModeEvenWithoutMotion() {
		for (int failure = 0; failure < 5; failure++) {
			ControllerMapping mapping = mapping();
			MobileBase base = base();
			when(mapping.getModeStatus()).thenReturn(status(Mode.POSE));
			controller.bind(base, mapping);
			assertEquals(Mode.POSE, controller.getModeStatus().getMode());
			if (failure == 0)
				when(mapping.getModeStatus()).thenThrow(new IllegalStateException("getter failed"));
			else if (failure == 1)
				when(base.isAvailable()).thenReturn(false);
			else if (failure == 2)
				doThrow(new AssertionError("run failed")).when(mapping).run();
			else if (failure == 3)
				controller.setModeListener(() -> { throw new IllegalStateException("listener failed"); });
			else
				controller.close();
			if (failure == 3) {
				when(mapping.getModeStatus()).thenReturn(status(Mode.DRIVE));
			}
			tick();
			assertEquals(ModeStatus.UNAVAILABLE, controller.getModeStatus());
			assertFalse(controller.getMobileBase().isPresent());
			verify(mapping).close();
			controller.setModeListener(() -> { });
		}
	}

	@Test
	void staleGetterAndModeCallbacksCannotOverwriteReplacementBinding() {
		for (boolean getter : new boolean[]{true, false}) {
			ControllerMapping first = mapping();
			ControllerMapping replacement = mapping();
			when(replacement.getModeStatus()).thenReturn(status(Mode.DRIVE));
			controller.bind(base(), first);
			Runnable stale = ticks.get(ticks.size() - 1);
			if (getter) {
				doAnswer(invocation -> {
					controller.bind(base(), replacement);
					return status(Mode.POSE);
				}).when(first).getModeStatus();
			} else {
				when(first.getModeStatus()).thenReturn(status(Mode.POSE));
				controller.setModeListener(() -> {
					if (controller.getModeStatus().getMode() == Mode.POSE)
						controller.bind(base(), replacement);
				});
			}
			controller.onEvent("custom", 1);
			assertEquals(status(Mode.DRIVE), controller.getModeStatus());
			stale.run();
			verify(first, never()).run();
			assertEquals(status(Mode.DRIVE), controller.getModeStatus());
			controller.setModeListener(() -> {
			});
			controller.unbind();
		}
	}

	@Test
	void motionCallbackReplacementSkipsStaleModeGetter() {
		ControllerMapping first = mapping();
		ControllerMapping replacement = mapping();
		when(replacement.getModeStatus()).thenReturn(status(Mode.POSE));
		controller.bind(base(), first);
		when(first.isMoving()).thenReturn(true);
		controller.setMotionListener(() -> {
			if (controller.isMoving())
				controller.bind(base(), replacement);
		});
		controller.onEvent("held", 1);
		verify(first, times(1)).getModeStatus();
		assertEquals(status(Mode.POSE), controller.getModeStatus());
	}

	@Test
	void unbindModeCallbackCanInstallReplacementWithoutBeingCleared() {
		ControllerMapping first = mapping();
		ControllerMapping replacement = mapping();
		when(first.getModeStatus()).thenReturn(status(Mode.POSE));
		when(replacement.getModeStatus()).thenReturn(status(Mode.DRIVE));
		controller.bind(base(), first);
		controller.setModeListener(() -> {
			if (controller.getModeStatus().equals(ModeStatus.UNAVAILABLE))
				controller.bind(base(), replacement);
		});
		controller.unbind();
		assertEquals(status(Mode.DRIVE), controller.getModeStatus());
		controller.setModeListener(() -> {
		});
	}

	@Test
	void initialModeGetterFailureClosesBindingAndLeavesUnavailable() {
		ControllerMapping mapping = mapping();
		when(mapping.getModeStatus()).thenThrow(new IllegalArgumentException("invalid mode"));
		controller.bind(base(), mapping);
		assertEquals(ModeStatus.UNAVAILABLE, controller.getModeStatus());
		assertFalse(controller.getMobileBase().isPresent());
		verify(mapping).close();
	}

	@Test
	void failingStaleModeGetterDoesNotDetachNewBinding() {
		ControllerMapping first = mapping();
		ControllerMapping replacement = mapping();
		when(replacement.getModeStatus()).thenReturn(status(Mode.POSE));
		controller.bind(base(), first);
		doAnswer(invocation -> {
			controller.bind(base(), replacement);
			throw new IllegalStateException("old getter failed");
		}).when(first).getModeStatus();
		controller.onEvent("custom", 1);
		assertEquals(status(Mode.POSE), controller.getModeStatus());
		assertTrue(controller.getMobileBase().isPresent());
		verify(replacement, never()).close();
	}

	@Test
	void throwingMotionCleanupListenerStillClearsMode() {
		ControllerMapping mapping = mapping();
		when(mapping.getModeStatus()).thenReturn(status(Mode.POSE));
		when(mapping.isMoving()).thenReturn(true);
		controller.bind(base(), mapping);
		controller.setMotionListener(() -> {
			throw new IllegalStateException("cleanup listener");
		});
		controller.unbind();
		assertEquals(ModeStatus.UNAVAILABLE, controller.getModeStatus());
		assertFalse(controller.isMoving());
	}

	private ControllerMapping mapping() {
		ControllerMapping mapping = mock(ControllerMapping.class);
		when(mapping.getModeStatus()).thenReturn(ModeStatus.UNAVAILABLE);
		return mapping;
	}

	private ModeStatus status(Mode mode) {
		return new ModeStatus(mode, Optional.empty(), Optional.empty());
	}

	private MobileBase base() {
		MobileBase base = mock(MobileBase.class);
		when(base.isAvailable()).thenReturn(true);
		when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
		when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
		when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>());
		when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
		return base;
	}

	private MobileBase bindFixture() {
		MobileBase base = base();
		controller.bind(base,
				GroovyControllerMapping.load(
						new File("src/test/resources/robot-controller/mappingControl-legacy.groovy"), base,
						mock(CSGDatabaseInstance.class)));
		return base;
	}

	private void tick() {
		ticks.get(ticks.size() - 1).run();
	}

	private List<TransformNR> walks(MobileBase base, int count) {
		ArgumentCaptor<TransformNR> commands = ArgumentCaptor.forClass(TransformNR.class);
		verify(base, times(count)).DriveArc(commands.capture(), eq(JogThread.getToseconds()));
		return commands.getAllValues();
	}

	private static void assertMatrix(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 1e-8);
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
