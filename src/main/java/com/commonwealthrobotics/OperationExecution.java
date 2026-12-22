package com.commonwealthrobotics;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Owns UI feedback until the native worker has actually terminated. */
final class OperationExecution {
	interface Release extends AutoCloseable {
		@Override
		void close();
	}

	interface Feedback {
		Release preventOpening(BooleanSupplier condition);

		boolean isOpeningPrevented();

		boolean isVisible();

		void render(int percent, String message);

		void close();
	}

	interface Waiter {
		void await(Thread worker) throws InterruptedException;
	}

	interface Starter {
		void start(Thread monitor);
	}

	private static final long DELAY_NANOS = 1_000_000_000L;
	private final Supplier<Release> acquire;
	private final Feedback feedback;
	private final LongSupplier clock;
	private final Waiter waiter;
	private final Starter starter;
	private int active;
	private long busySince;
	private boolean ownsSplash;
	private int rendering;
	private boolean closing;
	private final Queue<Runnable> idleCloses = new ArrayDeque<>();

	OperationExecution(Supplier<Release> acquire, Feedback feedback) {
		this(acquire, feedback, System::nanoTime, worker -> worker.join(100), Thread::start);
	}

	OperationExecution(Supplier<Release> acquire, Feedback feedback, LongSupplier clock, Waiter waiter,
			Starter starter) {
		this.acquire = acquire;
		this.feedback = feedback;
		this.clock = clock;
		this.waiter = waiter;
		this.starter = starter;
	}

	Scope begin() {
		long received = clock.getAsLong();
		Release lease = acquire.get();
		try {
			Release hold = feedback.preventOpening(() -> {
				synchronized (OperationExecution.this) {
					long start = active == 0 ? received : busySince;
					return clock.getAsLong() - start <= DELAY_NANOS;
				}
			});
			synchronized (this) {
				if (active == 0)
					busySince = received;
				active++;
			}
			return new Scope(received, lease, hold);
		} catch (RuntimeException | Error failure) {
			lease.close();
			throw failure;
		}
	}

	void render(int percent, String message) {
		boolean operation;
		synchronized (this) {
			// A close already owns the display; skip this frame instead of waiting on UI work
			if (closing)
				return;
			rendering++;
			operation = active > 0;
		}
		try {
			if (feedback.isOpeningPrevented())
				return;
			if (operation && !feedback.isVisible()) {
				synchronized (this) {
					ownsSplash = true;
				}
			}
			feedback.render(percent, message);
		} finally {
			synchronized (this) {
				rendering--;
			}
			closeIfIdle();
		}
	}

	void closeOnFailure() {
		closeWhenIdle(feedback::close);
	}

	void closeWhenIdle(Runnable close) {
		// Active workers own their feedback until completion; unrelated saves keep their own policy
		synchronized (this) {
			if (active > 0)
				return;
			idleCloses.add(close);
		}
		closeIfIdle();
	}

	private void closeIfIdle() {
		synchronized (this) {
			if (active > 0 || rendering > 0 || closing)
				return;
			if (ownsSplash) {
				ownsSplash = false;
				idleCloses.add(feedback::close);
			}
			if (idleCloses.isEmpty())
				return;
			closing = true;
		}
		try {
			while (true) {
				Runnable close;
				synchronized (this) {
					if (active > 0 || idleCloses.isEmpty()) {
						closing = false;
						return;
					}
					close = idleCloses.remove();
				}
				close.run();
			}
		} catch (RuntimeException | Error failure) {
			synchronized (this) {
				closing = false;
			}
			throw failure;
		}
	}

	final class Scope implements Release {
		private final long received;
		private final Release lease;
		private final Release hold;
		private boolean transferred;
		private boolean closed;

		private Scope(long received, Release lease, Release hold) {
			this.received = received;
			this.lease = lease;
			this.hold = hold;
		}

		Thread monitor(Thread worker, Runnable progress) {
			if (worker == null)
				return null;
			Thread monitor;
			try {
				monitor = new Thread(() -> await(worker, progress), "Operation completion");
				starter.start(monitor);
				transferred = true;
				return monitor;
			} catch (RuntimeException | Error failure) {
				// No replacement thread is guaranteed to start; retain ownership while draining inline
				drain(worker);
				throw failure;
			}
		}

		private void await(Thread worker, Runnable progress) {
			boolean interrupted = Thread.interrupted();
			try {
				while (worker.isAlive()) {
					if (!interrupted && clock.getAsLong() - received > DELAY_NANOS)
						progress.run();
					try {
						waiter.await(worker);
					} catch (InterruptedException failure) {
						interrupted = true;
					}
				}
			} finally {
				// Rendering and scheduler failures must not release a still-running operation
				drain(worker);
				try {
					finish();
				} finally {
					if (interrupted)
						Thread.currentThread().interrupt();
				}
			}
		}

		@Override
		public void close() {
			if (!transferred)
				finish();
		}

		private void finish() {
			synchronized (this) {
				if (closed)
					return;
				closed = true;
			}
			try {
				synchronized (OperationExecution.this) {
					active--;
				}
				closeIfIdle();
			} finally {
				try {
					hold.close();
				} finally {
					lease.close();
				}
			}
		}
	}

	private static void drain(Thread worker) {
		boolean interrupted = Thread.interrupted();
		try {
			while (worker.isAlive()) {
				try {
					worker.join();
				} catch (InterruptedException failure) {
					interrupted = true;
				}
			}
		} finally {
			if (interrupted)
				Thread.currentThread().interrupt();
		}
	}
}
