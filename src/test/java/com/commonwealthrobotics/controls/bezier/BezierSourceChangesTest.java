package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BezierSourceChangesTest {
	@TempDir
	Path directory;

	private void write(Path file, String contents) {
		try {
			Files.write(file, contents.getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void ownSaveAndLateDuplicateEventsDoNotRegenerateButExternalEditsDo() {
		Path file = directory.resolve("curve.bez");
		write(file, "original");
		BezierSourceChanges changes = new BezierSourceChanges(file);
		changes.internalEdit(() -> write(file, "dragged"));
		assertFalse(changes.changedExternally());
		assertFalse(changes.changedExternally());
		write(file, "external");
		assertTrue(changes.changedExternally());
		assertFalse(changes.changedExternally());
	}

	@Test
	void watcherWaitsUntilTheWholeCommitAndRegenerationHaveFinished() throws Exception {
		Path file = directory.resolve("curve.bez");
		write(file, "original");
		BezierSourceChanges changes = new BezierSourceChanges(file);
		CountDownLatch written = new CountDownLatch(1), release = new CountDownLatch(1);
		FutureTask<Void> transaction = new FutureTask<>(() -> changes.internalEdit(() -> {
			write(file, "first-save");
			written.countDown();
			try {
				release.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
			write(file, "regenerated-save");
		}), null);
		new Thread(transaction).start();
		assertTrue(written.await(5, TimeUnit.SECONDS));
		FutureTask<Boolean> notification = new FutureTask<>(changes::changedExternally);
		new Thread(notification).start();
		try {
			assertThrows(TimeoutException.class, () -> notification.get(100, TimeUnit.MILLISECONDS));
		} finally {
			release.countDown();
		}
		transaction.get(5, TimeUnit.SECONDS);
		assertFalse(notification.get(5, TimeUnit.SECONDS));
	}

	@Test
	void failedRegenerationStillAcknowledgesTheSourceAlreadyWritten() {
		Path file = directory.resolve("curve.bez");
		write(file, "original");
		BezierSourceChanges changes = new BezierSourceChanges(file);
		assertThrows(IllegalStateException.class, () -> changes.internalEdit(() -> {
			write(file, "saved-before-failure");
			throw new IllegalStateException("failed");
		}));
		assertFalse(changes.changedExternally());
		write(file, "fixed-externally");
		assertTrue(changes.changedExternally());
	}
}
