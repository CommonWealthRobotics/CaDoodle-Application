package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;

class ControllerFileWatcherTest {
	@TempDir
	Path directory;

	@Test
	void modificationAndAtomicReplacementNotifyForTheLocalFile() throws Exception {
		Path file = directory.resolve("controller.groovy");
		write(file, "initial");
		AtomicReference<Observation> expected = new AtomicReference<>(new Observation("modified"));
		try (ControllerFileWatcher watcher = new ControllerFileWatcher(file.toFile(),
				() -> expected.get().observe(file))) {
			Observation modification = expected.get();
			write(file, "modified");
			modification.await();

			Observation replacement = new Observation("replacement");
			expected.set(replacement);
			Path temporary = directory.resolve("controller-save.tmp");
			write(temporary, "replacement");
			try {
				Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException unsupported) {
				Assumptions.assumeTrue(false, "Filesystem does not support atomic replacement");
			}
			replacement.await();

			Observation subsequent = new Observation("after-replacement");
			expected.set(subsequent);
			write(file, "after-replacement");
			subsequent.await();
		}
	}

	@Test
	void independentlyOwnedWatchersBothObserveAndClosingOnePreservesTheOther() throws Exception {
		Path file = directory.resolve("shared.groovy");
		write(file, "initial");
		Observation firstEdit = new Observation("first");
		AtomicReference<Observation> secondExpected = new AtomicReference<>(new Observation("first"));
		try (ControllerFileWatcher first = new ControllerFileWatcher(file.toFile(), () -> firstEdit.observe(file));
				ControllerFileWatcher second = new ControllerFileWatcher(file.toFile(),
						() -> secondExpected.get().observe(file))) {
			write(file, "first");
			firstEdit.await();
			secondExpected.get().await();
			first.close();
			first.close();
			Observation afterClose = new Observation("second");
			secondExpected.set(afterClose);
			write(file, "second");
			afterClose.await();
		}
	}

	@Test
	void closedWatcherDoesNotReceiveLaterEditsWhileAnotherStillDoes() throws Exception {
		Path file = directory.resolve("closed.groovy");
		write(file, "initial");
		AtomicInteger closedCallbacks = new AtomicInteger();
		Observation survivingEdit = new Observation("edited");
		try (ControllerFileWatcher closed = new ControllerFileWatcher(file.toFile(), closedCallbacks::incrementAndGet);
				ControllerFileWatcher survivor = new ControllerFileWatcher(file.toFile(),
						() -> survivingEdit.observe(file))) {
			closed.close();
			write(file, "edited");
			survivingEdit.await();
			assertEquals(0, closedCallbacks.get());
		}
	}

	private static void write(Path file, String contents) throws IOException {
		Files.write(file, contents.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING);
	}

	private static final class Observation {
		private final String contents;
		private final CompletableFuture<Void> observed = new CompletableFuture<>();

		Observation(String contents) {
			this.contents = contents;
		}

		void observe(Path file) {
			try {
				if (contents.equals(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)))
					observed.complete(null);
			} catch (IOException transientChange) {
				// Replacement can briefly remove the file; await the next directory event;
			}
		}

		void await() throws Exception {
			observed.get(5, TimeUnit.SECONDS);
		}
	}
}
