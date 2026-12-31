package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import eu.mihosoft.vrl.v3d.CSG;

class HistoryNavigationConcurrencyTest {
	@TempDir
	Path directory;

	@Test
	void boundsAndCurrentStepRequestsDoNotUndoRedoOrPublishAgain() {
		CaDoodleFile file = file();
		CountingOperation first = new CountingOperation(), last = new CountingOperation();
		file.getOperations().add(first);
		file.getOperations().add(last);
		ICaDoodleStateUpdate listener = mock(ICaDoodleStateUpdate.class);
		file.addListener(listener);
		file.setCurrentIndex(1);
		file.back();
		file.moveToOpIndex(-1);
		file.moveToOpIndex(0);
		file.moveToOpIndex(2);
		assertEquals(1, file.getCurrentIndex());
		assertEquals(0, first.undos);
		verifyZeroInteractions(listener);
		file.moveToOpIndex(1);
		assertEquals(2, file.getCurrentIndex());
		assertEquals(1, last.redos);
		reset(listener);
		file.forward();
		file.moveToOpIndex(2);
		assertEquals(2, file.getCurrentIndex());
		assertEquals(1, last.redos);
		verifyZeroInteractions(listener);
	}

	@Test
	void directNavigationCannotChangeTheCursorDuringRegeneration() throws Exception {
		CaDoodleFile file = file();
		CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
		CountingOperation first = new CountingOperation();
		file.getOperations().add(first);
		file.getOperations().add(new CountingOperation());
		file.getOperations().add(new CountingOperation() {
			@Override
			public List<CSG> process(List<CSG> incoming) {
				entered.countDown();
				await(release);
				return incoming;
			}
		});
		file.getOperations().add(new CountingOperation());
		file.setCurrentIndex(4);
		Thread worker = file.regenerateFrom(first);
		try {
			assertTrue(entered.await(10, TimeUnit.SECONDS));
			assertEquals(3, file.getCurrentIndex());
			assertThrows(IllegalStateException.class, file::back);
			assertThrows(IllegalStateException.class, file::forward);
			assertThrows(IllegalStateException.class, () -> file.moveToOpIndex(0));
			assertEquals(3, file.getCurrentIndex());
		} finally {
			release.countDown();
			worker.join(10000);
		}
		assertFalse(worker.isAlive());
		assertEquals(4, file.getCurrentIndex());
		file.moveToOpIndex(0);
		assertEquals(1, file.getCurrentIndex());
	}

	@Test
	void waitingRegenerationReleasesTheModelLockUntilTheActiveOperationFinishes() throws Exception {
		CaDoodleFile file = file();
		CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1),
				requested = new CountDownLatch(1);
		AtomicInteger calls = new AtomicInteger();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		CountingOperation operation = new CountingOperation() {
			@Override
			public List<CSG> process(List<CSG> incoming) {
				if (calls.incrementAndGet() == 1) {
					entered.countDown();
					await(release);
				}
				return incoming;
			}
		};
		Thread adding = file.addOperation(operation);
		assertTrue(entered.await(10, TimeUnit.SECONDS));
		Thread requesting = new Thread(() -> {
			requested.countDown();
			try {
				Thread replay = file.regenerateFrom(operation);
				replay.join(10000);
				if (replay.isAlive())
					throw new AssertionError("Regeneration did not finish");
			} catch (Throwable problem) {
				failure.set(problem);
			}
		});
		requesting.setDaemon(true);
		requesting.start();
		try {
			assertTrue(requested.await(10, TimeUnit.SECONDS));
		} finally {
			release.countDown();
		}
		adding.join(10000);
		requesting.join(10000);
		assertFalse(adding.isAlive());
		assertFalse(requesting.isAlive());
		assertNull(failure.get());
		assertEquals(2, calls.get());
		assertEquals(1, file.getCurrentIndex());
	}

	private CaDoodleFile file() {
		return new CaDoodleFile() {
			@Override
			public File getSelf() {
				return null;
			}

			@Override
			public File getTimelineImageFile(CaDoodleOperation operation) {
				return directory.resolve("timeline-" + opToIndex(operation) + ".png").toFile();
			}
		};
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue(latch.await(10, TimeUnit.SECONDS));
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new AssertionError(interrupted);
		}
	}

	private static class CountingOperation extends CaDoodleOperation implements ICadoodleOperationUndo {
		int undos, redos;
		@Override
		public void undo() {
			undos++;
		}

		@Override
		public void redo() {
			redos++;
		}

		@Override
		public String getType() {
			return "test history";
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			return incoming;
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Collections.emptyList();
		}
	}
}
