package com.commonwealthrobotics;

import java.util.concurrent.Callable;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.SplashManager;

/** Latest-selection-wins loading; resource construction never holds the publication lock. */
final class PaletteLoadSession {
	interface Work {
		void run(Load load) throws Exception;
	}

	private final Consumer<Runnable> dispatch;
	private final Consumer<Throwable> errors;
	private Load current;

	PaletteLoadSession(Consumer<Runnable> dispatch, Consumer<Throwable> errors) {
		this.dispatch = dispatch;
		this.errors = errors;
	}

	synchronized Load start(Runnable clear, Work work) {
		if (current != null)
			current.worker.interrupt();
		Load load = new Load();
		current = load;
		load.worker = new Thread(() -> {
			try (SplashManager.SilentScope ignored = SplashManager.suppressForCurrentThread()) {
				try {
					if (load.isCurrent())
						work.run(load);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
				} catch (Throwable failure) {
					if (load.isCurrent())
						errors.accept(failure);
				}
			}
		}, "palette-load");
		load.worker.setDaemon(true);
		load.publish(clear);
		load.worker.start();
		return load;
	}

	final class Load {
		private Thread worker;

		boolean isCurrent() {
			synchronized (PaletteLoadSession.this) {
				return current == this;
			}
		}

		<T> void build(Callable<T> factory, Consumer<T> publish) throws Exception {
			if (!isCurrent())
				return;
			T resource = factory.call();
			if (isCurrent())
				publish(() -> publish.accept(resource));
		}

		void publish(Runnable action) {
			if (!isCurrent())
				return;
			dispatch.accept(() -> {
				synchronized (PaletteLoadSession.this) {
					if (current != this)
						return;
					try (SplashManager.SilentScope ignored = SplashManager.suppressForCurrentThread()) {
						try {
							action.run();
						} catch (Throwable failure) {
							errors.accept(failure);
						}
					}
				}
			});
		}
	}
}
