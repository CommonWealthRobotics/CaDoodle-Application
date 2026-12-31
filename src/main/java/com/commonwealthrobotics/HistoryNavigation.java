package com.commonwealthrobotics;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.common.Log;

/** Keeps user history requests ordered and bound to the project that received them. */
final class HistoryNavigation {
	private final Supplier<Optional<CaDoodleFile>> active;
	private final Executor executor;
	private final Consumer<Throwable> failure;

	HistoryNavigation(Supplier<Optional<CaDoodleFile>> active) {
		this(active, Executors.newSingleThreadExecutor(work -> {
			Thread thread = new Thread(work, "History navigation");
			thread.setDaemon(true);
			return thread;
		}), Log::error);
	}

	HistoryNavigation(Supplier<Optional<CaDoodleFile>> active, Executor executor, Consumer<Throwable> failure) {
		this.active = active;
		this.executor = executor;
		this.failure = failure;
	}

	void submit(Consumer<CaDoodleFile> action) {
		Objects.requireNonNull(action, "history action");
		Optional<CaDoodleFile> requested = active.get();
		if (!requested.isPresent())
			return;
		CaDoodleFile file = requested.get();
		if (!canNavigate(file))
			return;
		executor.execute(() -> {
			try {
				if (!canNavigate(file))
					return;
				synchronized (file) {
					if (!canNavigate(file))
						return;
					action.accept(file);
				}
			} catch (Throwable problem) {
				failure.accept(problem);
			}
		});
	}

	private boolean canNavigate(CaDoodleFile file) {
		return active.get().filter(current -> current == file).isPresent() && file.isInitialized()
				&& !file.isRegenerating() && !file.isOperationRunning();
	}
}
