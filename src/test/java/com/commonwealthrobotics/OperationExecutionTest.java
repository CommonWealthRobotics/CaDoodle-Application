package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;

class OperationExecutionTest {
	private static final class Display implements OperationExecution.Feedback {
		final List<BooleanSupplier> holds = new ArrayList<>();
		final AtomicInteger renders = new AtomicInteger();
		final AtomicInteger closes = new AtomicInteger();
		volatile boolean visible;
		Runnable onRender = () -> {
		};
		Runnable onClose = () -> {
		};

		@Override
		public synchronized OperationExecution.Release preventOpening(BooleanSupplier condition) {
			holds.add(condition);
			return () -> {
				synchronized (Display.this) {
					holds.remove(condition);
				}
			};
		}

		@Override
		public synchronized boolean isOpeningPrevented() {
			return holds.stream().anyMatch(BooleanSupplier::getAsBoolean);
		}

		@Override
		public boolean isVisible() {
			return visible;
		}

		@Override
		public void render(int percent, String message) {
			visible = true;
			renders.incrementAndGet();
			onRender.run();
		}

		@Override
		public void close() {
			visible = false;
			closes.incrementAndGet();
			onClose.run();
		}
	}

	private static final class Worker implements AutoCloseable {
		final CountDownLatch release = new CountDownLatch(1);
		final Thread thread;

		Worker(boolean fail) {
			thread = new Thread(() -> {
				try {
					release.await();
				} catch (InterruptedException e) {
					throw new AssertionError(e);
				}
				if (fail)
					throw new IllegalStateException("native failure");
			});
			thread.setUncaughtExceptionHandler((t, e) -> {
			});
			thread.start();
		}

		@Override
		public void close() throws InterruptedException {
			release.countDown();
			thread.join();
		}
	}

	private static void await(CountDownLatch latch) throws InterruptedException {
		assertTrue(latch.await(5, TimeUnit.SECONDS), "test synchronization stalled");
	}

	private static void joined(Thread thread) throws InterruptedException {
		thread.join(5000);
		assertFalse(thread.isAlive(), "completion monitor stalled");
	}

	private OperationExecution execution(AtomicInteger leases, Display display, AtomicLong clock,
			OperationExecution.Waiter waiter, OperationExecution.Starter starter) {
		return new OperationExecution(() -> {
			leases.incrementAndGet();
			return () -> leases.decrementAndGet();
		}, display, clock::get, waiter, starter);
	}

	@Test
	void receiptLocksAndNullOrSynchronousFailureReleasesWithoutClosingUnrelatedSplash() {
		AtomicInteger leases = new AtomicInteger();
		Display display = new Display();
		display.visible = true;
		OperationExecution execution = execution(leases, display, new AtomicLong(), Thread::join, Thread::start);
		try (OperationExecution.Scope scope = execution.begin()) {
			assertEquals(1, leases.get());
			assertTrue(display.isOpeningPrevented());
			execution.render(0, "nested save");
			assertNull(scope.monitor(null, () -> fail("no worker")));
		}
		RuntimeException failure = new RuntimeException("launch");
		assertSame(failure, assertThrows(RuntimeException.class, () -> {
			try (OperationExecution.Scope scope = execution.begin()) {
				throw failure;
			}
		}));
		assertEquals(0, leases.get());
		assertEquals(0, display.renders.get());
		assertEquals(0, display.closes.get());
		assertTrue(display.holds.isEmpty());
	}

	@Test
	void aQueuedRequestDoesNotRestartTheSplashDelayForWorkAlreadyOverOneSecond() {
		AtomicInteger leases = new AtomicInteger();
		AtomicLong clock = new AtomicLong();
		Display display = new Display();
		OperationExecution execution = execution(leases, display, clock, Thread::join, Thread::start);
		try (OperationExecution.Scope first = execution.begin()) {
			clock.set(TimeUnit.SECONDS.toNanos(1) + 1);
			try (OperationExecution.Scope second = execution.begin()) {
				assertFalse(display.isOpeningPrevented());
				execution.render(50, "ongoing work");
				assertEquals(1, display.renders.get());
				first.close();
				assertFalse(display.isOpeningPrevented());
				assertEquals(1, leases.get());
			}
		}
		assertEquals(0, leases.get());
		assertEquals(1, display.closes.get());
	}

	@Test
	void fastFailedWorkerDoesNotWaitForSplashDeadline() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		Display display = new Display();
		OperationExecution execution = execution(leases, display, new AtomicLong(),
				worker -> fail("finished worker must not wait"), Thread::start);
		try (Worker worker = new Worker(true)) {
			worker.close();
			Thread monitor;
			try (OperationExecution.Scope scope = execution.begin()) {
				monitor = scope.monitor(worker.thread, () -> fail("fast operation rendered"));
			}
			joined(monitor);
			assertEquals(0, leases.get());
			assertEquals(0, display.closes.get());
		}
	}

	@Test
	void strictBoundaryIncludesSynchronousLaunchAndGatesNestedCallbacks() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		AtomicLong clock = new AtomicLong();
		Display display = new Display();
		CountDownLatch atBoundary = new CountDownLatch(1);
		CountDownLatch advance = new CountDownLatch(1);
		AtomicInteger waits = new AtomicInteger();
		OperationExecution execution = execution(leases, display, clock, worker -> {
			if (waits.getAndIncrement() == 0) {
				atBoundary.countDown();
				advance.await();
			} else
				worker.join();
		}, Thread::start);
		try (Worker worker = new Worker(false)) {
			Thread monitor;
			try (OperationExecution.Scope scope = execution.begin()) {
				clock.set(1_000_000_000L);
				execution.render(0, "synchronous callback");
				display.onRender = worker.release::countDown;
				monitor = scope.monitor(worker.thread, () -> execution.render(50, "progress"));
			}
			try {
				await(atBoundary);
				assertEquals(0, display.renders.get());
				assertEquals(1, leases.get());
				clock.incrementAndGet();
			} finally {
				advance.countDown();
			}
			joined(monitor);
			assertEquals(1, display.renders.get());
			assertEquals(1, display.closes.get());
			assertEquals(0, leases.get());
		}
	}

	@Test
	void overlappingRequestsAndSharedWorkerRetainIndependentLeases() throws Exception {
		for (boolean shared : new boolean[]{false, true}) {
			AtomicInteger leases = new AtomicInteger();
			Display display = new Display();
			OperationExecution execution = execution(leases, display, new AtomicLong(), Thread::join, Thread::start);
			try (Worker first = new Worker(false); Worker second = new Worker(true)) {
				Thread a;
				Thread b;
				try (OperationExecution.Scope scope = execution.begin()) {
					a = scope.monitor(first.thread, () -> fail("early render"));
				}
				try (OperationExecution.Scope scope = execution.begin()) {
					b = scope.monitor(shared ? first.thread : second.thread, () -> fail("early render"));
				}
				assertEquals(2, leases.get());
				first.close();
				joined(a);
				if (!shared)
					assertEquals(1, leases.get());
				second.close();
				joined(b);
				assertEquals(0, leases.get());
			}
		}
	}

	@Test
	void renderingFailureDrainsWorkerBeforeCleanup() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		AtomicLong clock = new AtomicLong();
		Display display = new Display();
		CountDownLatch rendering = new CountDownLatch(1);
		RuntimeException failure = new RuntimeException("render");
		AtomicReference<Throwable> observed = new AtomicReference<>();
		OperationExecution execution = execution(leases, display, clock, Thread::join, monitor -> {
			monitor.setUncaughtExceptionHandler((t, e) -> observed.set(e));
			monitor.start();
		});
		try (Worker worker = new Worker(true)) {
			Thread monitor;
			try (OperationExecution.Scope scope = execution.begin()) {
				clock.set(1_000_000_001L);
				display.onRender = () -> {
					rendering.countDown();
					throw failure;
				};
				monitor = scope.monitor(worker.thread, () -> execution.render(50, "running"));
			}
			await(rendering);
			assertEquals(1, leases.get());
			assertEquals(0, display.closes.get());
			worker.close();
			joined(monitor);
			assertSame(failure, observed.get());
			assertEquals(0, leases.get());
			assertEquals(1, display.closes.get());
		}
	}

	@Test
	void interruptedMonitorKeepsOwnershipAndRestoresInterrupt() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		Display display = new Display();
		CountDownLatch interrupted = new CountDownLatch(1);
		CountDownLatch waiting = new CountDownLatch(1);
		OperationExecution execution = execution(leases, display, new AtomicLong(), worker -> {
			waiting.countDown();
			try {
				worker.join();
			} catch (InterruptedException e) {
				interrupted.countDown();
				throw e;
			}
		}, Thread::start);
		try (Worker worker = new Worker(false)) {
			Thread monitor;
			try (OperationExecution.Scope scope = execution.begin()) {
				monitor = scope.monitor(worker.thread, () -> fail("early render"));
			}
			await(waiting);
			monitor.interrupt();
			await(interrupted);
			assertEquals(1, leases.get());
			worker.close();
			joined(monitor);
			assertTrue(monitor.isInterrupted());
			assertEquals(0, leases.get());
		}
	}

	@Test
	void monitorStartFailureDrainsBeforeRethrowingOriginalFailure() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		Display display = new Display();
		CountDownLatch starting = new CountDownLatch(1);
		RuntimeException failure = new RuntimeException("start");
		AtomicReference<Throwable> observed = new AtomicReference<>();
		OperationExecution execution = execution(leases, display, new AtomicLong(), Thread::join, monitor -> {
			starting.countDown();
			throw failure;
		});
		try (Worker worker = new Worker(false)) {
			Thread caller = new Thread(() -> {
				try (OperationExecution.Scope scope = execution.begin()) {
					scope.monitor(worker.thread, () -> {
					});
				} catch (Throwable e) {
					observed.set(e);
				}
			});
			caller.start();
			await(starting);
			assertEquals(1, leases.get());
			worker.close();
			joined(caller);
			assertSame(failure, observed.get());
			assertEquals(0, leases.get());
			assertTrue(display.holds.isEmpty());
		}
	}

	@Test
	void overlappingRenderedScopesCloseOnlyAfterLastOwnerAndCleanupSurvivesCloseFailure() {
		AtomicInteger leases = new AtomicInteger();
		AtomicLong clock = new AtomicLong();
		Display display = new Display();
		OperationExecution execution = execution(leases, display, clock, Thread::join, Thread::start);
		OperationExecution.Scope first = execution.begin();
		OperationExecution.Scope second = execution.begin();
		clock.set(1_000_000_001L);
		execution.render(50, "nested regenerate callback");
		first.close();
		execution.closeOnFailure();
		assertEquals(1, leases.get());
		assertEquals(0, display.closes.get());
		RuntimeException failure = new RuntimeException("close");
		display.onClose = () -> {
			throw failure;
		};
		assertSame(failure, assertThrows(RuntimeException.class, second::close));
		assertEquals(0, leases.get());
		assertTrue(display.holds.isEmpty());
		second.close();
		assertEquals(1, display.closes.get());
	}

	@Test
	void blockedRenderDoesNotBlockFailureReceiptOrScopeCleanupAndCannotReopenAfterClose() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		AtomicLong clock = new AtomicLong();
		Display display = new Display();
		CountDownLatch rendering = new CountDownLatch(1);
		CountDownLatch releaseRender = new CountDownLatch(1);
		CountDownLatch callbacksDone = new CountDownLatch(1);
		AtomicReference<Throwable> observed = new AtomicReference<>();
		OperationExecution execution = execution(leases, display, clock, Thread::join, Thread::start);
		OperationExecution.Scope first = execution.begin();
		clock.set(1_000_000_001L);
		display.onRender = () -> {
			rendering.countDown();
			try {
				releaseRender.await();
			} catch (InterruptedException failure) {
				throw new AssertionError(failure);
			}
			display.visible = true;
		};
		Thread renderer = new Thread(() -> execution.render(50, "running"));
		renderer.setUncaughtExceptionHandler((thread, failure) -> observed.set(failure));
		Thread callbacks = new Thread(() -> {
			try {
				execution.closeOnFailure();
				execution.closeWhenIdle(() -> fail("active scope must retain feedback"));
				try (OperationExecution.Scope second = execution.begin()) {
					assertEquals(2, leases.get());
					assertEquals(0, display.closes.get());
				}
				first.close();
				assertEquals(0, leases.get());
				assertEquals(0, display.closes.get());
			} catch (Throwable failure) {
				observed.set(failure);
			} finally {
				callbacksDone.countDown();
			}
		});
		renderer.start();
		try {
			await(rendering);
			callbacks.start();
			await(callbacksDone);
			assertNull(observed.get());
		} finally {
			releaseRender.countDown();
			joined(renderer);
			joined(callbacks);
			first.close();
		}
		assertNull(observed.get());
		assertEquals(1, display.closes.get());
		assertFalse(display.visible);
		assertTrue(display.holds.isEmpty());
	}

	@Test
	void idleCloseWaitsForRenderWithoutBlockingCaller() throws Exception {
		Display display = new Display();
		OperationExecution execution = execution(new AtomicInteger(), display, new AtomicLong(), Thread::join,
				Thread::start);
		CountDownLatch rendering = new CountDownLatch(1);
		CountDownLatch releaseRender = new CountDownLatch(1);
		CountDownLatch closeRequested = new CountDownLatch(1);
		AtomicReference<Throwable> observed = new AtomicReference<>();
		display.onRender = () -> {
			rendering.countDown();
			try {
				releaseRender.await();
			} catch (InterruptedException failure) {
				throw new AssertionError(failure);
			}
		};
		Thread renderer = new Thread(() -> execution.render(50, "save"));
		renderer.setUncaughtExceptionHandler((thread, failure) -> observed.set(failure));
		Thread closer = new Thread(() -> {
			execution.closeOnFailure();
			closeRequested.countDown();
		});
		renderer.start();
		try {
			await(rendering);
			closer.start();
			await(closeRequested);
			assertEquals(0, display.closes.get());
		} finally {
			releaseRender.countDown();
			joined(renderer);
			joined(closer);
		}
		assertNull(observed.get());
		assertEquals(1, display.closes.get());
		assertFalse(display.visible);
	}

	@Test
	void blockedCloseDoesNotBlockReceiptOrAllowALateFrame() throws Exception {
		AtomicInteger leases = new AtomicInteger();
		AtomicLong clock = new AtomicLong();
		Display display = new Display();
		OperationExecution execution = execution(leases, display, clock, Thread::join, Thread::start);
		CountDownLatch closing = new CountDownLatch(1);
		CountDownLatch releaseClose = new CountDownLatch(1);
		CountDownLatch callbacksDone = new CountDownLatch(1);
		AtomicReference<Throwable> observed = new AtomicReference<>();
		display.onClose = () -> {
			closing.countDown();
			try {
				releaseClose.await();
			} catch (InterruptedException failure) {
				throw new AssertionError(failure);
			}
		};
		Thread closer = new Thread(execution::closeOnFailure);
		closer.setUncaughtExceptionHandler((thread, failure) -> observed.set(failure));
		Thread callbacks = new Thread(() -> {
			try (OperationExecution.Scope scope = execution.begin()) {
				assertEquals(1, leases.get());
				clock.set(1_000_000_001L);
				execution.render(50, "concurrent progress");
				assertEquals(0, display.renders.get());
			} catch (Throwable failure) {
				observed.set(failure);
			} finally {
				callbacksDone.countDown();
			}
		});
		closer.start();
		try {
			await(closing);
			callbacks.start();
			await(callbacksDone);
			assertNull(observed.get());
		} finally {
			releaseClose.countDown();
			joined(closer);
			joined(callbacks);
		}
		assertNull(observed.get());
		assertEquals(0, leases.get());
		assertEquals(1, display.closes.get());
		assertFalse(display.visible);
	}

}
