package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RobotRestorationCoordinatorTest {
	private final ScheduledExecutorService worker = mock(ScheduledExecutorService.class);
	private final AtomicLong clock = new AtomicLong();
	private final Queue<Runnable> queued = new ArrayDeque<>();
	private final AtomicInteger builds = new AtomicInteger();
	private RobotRestorationCoordinator coordinator;

	@BeforeEach
	void setup() {
		doAnswer(call -> {
			queued.add((Runnable) call.getArguments()[0]);
			return mock(ScheduledFuture.class);
		}).when(worker).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.NANOSECONDS));
		doAnswer(call -> {
			queued.add((Runnable) call.getArguments()[0]);
			return null;
		}).when(worker).execute(any(Runnable.class));
		coordinator = new RobotRestorationCoordinator(worker, clock::get);
	}

	private void motion(boolean moving) {
		coordinator.motion(moving, () -> true, builds::incrementAndGet);
	}

	@Test
	void idleDeadlineIsMonotonicAndRunsOncePerMotionEpisode() {
		motion(true);
		motion(false);
		clock.set(TimeUnit.MILLISECONDS.toNanos(999));
		queued.remove().run();
		assertEquals(0, builds.get());
		clock.set(TimeUnit.SECONDS.toNanos(1));
		queued.remove().run();
		motion(false);
		assertEquals(1, builds.get());
		assertTrue(queued.isEmpty());
		motion(true);
		motion(false);
		clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
		queued.remove().run();
		assertEquals(2, builds.get());
	}

	@Test
	void ResumedInputInvalidatesEvenAnAlreadyQueuedDeadline() {
		motion(true);
		motion(false);
		motion(true);
		clock.set(TimeUnit.SECONDS.toNanos(1));
		queued.remove().run();
		assertEquals(0, builds.get());
		motion(false);
		clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
		queued.remove().run();
		assertEquals(1, builds.get());
	}

	@Test
	void physicsStartCancelsIdleAndPausedPhysicsNeverArmsIt() {
		motion(true);
		motion(false);
		coordinator.physics(true);
		motion(true);
		motion(false);
		clock.set(TimeUnit.SECONDS.toNanos(2));
		queued.remove().run();
		assertTrue(queued.isEmpty());
		assertEquals(0, builds.get());
		coordinator.physics(false);
		coordinator.stopped(() -> true, builds::incrementAndGet);
		assertEquals(0, builds.get());
		queued.remove().run();
		assertEquals(1, builds.get());
	}

	@Test
	void lifecycleAndCurrentTargetChecksInvalidateQueuedWork() {
		motion(true);
		motion(false);
		coordinator.cancel();
		clock.set(TimeUnit.SECONDS.toNanos(2));
		queued.remove().run();
		coordinator.stopped(() -> false, builds::incrementAndGet);
		queued.remove().run();
		coordinator.stopped(() -> true, builds::incrementAndGet);
		coordinator.cancel();
		queued.remove().run();
		assertEquals(0, builds.get());
	}

	@Test
	void closeInvalidatesPendingDeadlinesAndStopWork() {
		motion(true);
		motion(false);
		coordinator.stopped(() -> true, builds::incrementAndGet);
		coordinator.close();
		clock.set(TimeUnit.SECONDS.toNanos(2));
		while (!queued.isEmpty())
			queued.remove().run();
		assertEquals(0, builds.get());
		verify(worker).shutdown();
	}

	@Test
	void blockedBuilderDoesNotHoldLifecycleMonitorOrDelayCancellation() throws Exception {
		java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.FutureTask<Void> running = new java.util.concurrent.FutureTask<>(() -> {
			queued.remove().run();
			return null;
		});
		java.util.function.BooleanSupplier current = coordinator.validity();
		coordinator.stopped(current, () -> {
			entered.countDown();
			try {
				assertTrue(release.await(5, TimeUnit.SECONDS));
			} catch (InterruptedException error) {
				throw new AssertionError(error);
			}
		});
		Thread thread = new Thread(running, "blocked-builder-test");
		thread.setDaemon(true);
		thread.start();
		try {
			assertTrue(entered.await(5, TimeUnit.SECONDS));
			coordinator.cancel();
			assertFalse(current.getAsBoolean());
			assertFalse(running.isDone());
		} finally {
			release.countDown();
		}
		running.get(5, TimeUnit.SECONDS);
	}
}
