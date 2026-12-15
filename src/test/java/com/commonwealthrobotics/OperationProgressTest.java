package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class OperationProgressTest {
	@Test
	void closesAfterWorkerFinishesWhileProgressIsRendering() throws InterruptedException {
		CountDownLatch release = new CountDownLatch(1);
		Thread worker = new Thread(() -> {
			try {
				release.await();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
		});
		worker.start();
		AtomicInteger renders = new AtomicInteger();
		AtomicInteger closes = new AtomicInteger();
		try {
			OperationProgress.await(worker, 0, () -> {
				renders.incrementAndGet();
				release.countDown();
				try {
					worker.join();
				} catch (InterruptedException interrupted) {
					throw new AssertionError(interrupted);
				}
			}, closes::incrementAndGet);
			assertEquals(1, renders.get());
			assertEquals(1, closes.get());
		} finally {
			release.countDown();
			worker.join();
		}
	}

	@Test
	void closesEvenWhenWorkerFailsBeforeProgressStarts() throws InterruptedException {
		Thread worker = new Thread(() -> {
			throw new IllegalStateException("operation failed");
		});
		worker.setUncaughtExceptionHandler((thread, failure) -> {
		});
		worker.start();
		worker.join();
		AtomicInteger closes = new AtomicInteger();
		OperationProgress.await(worker, 0, () -> {
			throw new AssertionError("completed operation must not reopen splash");
		}, closes::incrementAndGet);
		assertEquals(1, closes.get());
	}

	@Test
	void closesIfProgressRenderingThrows() throws InterruptedException {
		CountDownLatch release = new CountDownLatch(1);
		Thread worker = new Thread(() -> {
			try {
				release.await();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
		});
		worker.start();
		AtomicInteger closes = new AtomicInteger();
		IllegalStateException failure = new IllegalStateException("render failed");
		try {
			assertSame(failure,
					assertThrows(IllegalStateException.class, () -> OperationProgress.await(worker, 0, () -> {
						throw failure;
					}, closes::incrementAndGet)));
			assertEquals(1, closes.get());
		} finally {
			release.countDown();
			worker.join();
		}
	}

	@Test
	void interruptionClosesAndPreservesInterruptStatus() {
		AtomicInteger closes = new AtomicInteger();
		Thread.currentThread().interrupt();
		try {
			OperationProgress.await(new Thread(), 0, () -> {
				throw new AssertionError("interrupted monitor must not render");
			}, closes::incrementAndGet);
			assertTrue(Thread.currentThread().isInterrupted());
			assertEquals(1, closes.get());
		} finally {
			Thread.interrupted();
		}
	}
}
