package com.commonwealthrobotics.controls.bezier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

/** Distinguishes external source edits from saves owned by a handle transaction. */
public final class BezierSourceChanges {
	private final Path file;
	private Optional<byte[]> observed;

	public BezierSourceChanges(Path file) {
		this.file = file;
		observed = read();
	}

	public synchronized boolean changedExternally() {
		Optional<byte[]> current = read();
		boolean changed = current.isPresent()
				&& (!observed.isPresent() || !Arrays.equals(observed.get(), current.get()));
		observed = current;
		return changed;
	}

	public synchronized void internalEdit(Runnable editAndRegenerate) {
		try {
			editAndRegenerate.run();
		} finally {
			observed = read();
		}
	}

	private Optional<byte[]> read() {
		try {
			return Files.exists(file) ? Optional.of(Files.readAllBytes(file)) : Optional.empty();
		} catch (IOException e) {
			throw new IllegalStateException("Cannot read Bezier source " + file, e);
		}
	}
}
