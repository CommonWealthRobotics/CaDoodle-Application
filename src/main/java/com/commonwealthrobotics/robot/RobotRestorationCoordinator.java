package com.commonwealthrobotics.robot;

import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Serial background restoration; invalidated deadlines never execute builder work. */
final class RobotRestorationCoordinator implements AutoCloseable {
	private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(1);
	private final ScheduledExecutorService worker;
	private final LongSupplier clock;
	private long lifecycle;
	private long idleGeneration;
	private boolean physics;
	private boolean closed;
	private boolean moving;

	RobotRestorationCoordinator() {
		this(Executors.newSingleThreadScheduledExecutor(work -> {
			Thread thread = new Thread(work, "Robot builder restoration");
			thread.setDaemon(true);
			return thread;
		}), System::nanoTime);
	}

	RobotRestorationCoordinator(ScheduledExecutorService worker, LongSupplier clock) {
		this.worker = Objects.requireNonNull(worker, "worker");
		this.clock = Objects.requireNonNull(clock, "clock");
	}

	synchronized void motion(boolean active, BooleanSupplier valid, Runnable restore) {
		if (closed || moving == active)
			return;
		moving = active;
		long idle = ++idleGeneration;
		if (!active && !physics) {
			long epoch = lifecycle;
			long deadline = clock.getAsLong() + IDLE_NANOS;
			worker.schedule(() -> idle(epoch, idle, deadline, valid, restore), IDLE_NANOS, TimeUnit.NANOSECONDS);
		}
	}

	private void idle(long epoch, long idle, long deadline, BooleanSupplier valid, Runnable restore) {
		synchronized (this) {
			if (!eligible(epoch) || idle != idleGeneration || moving)
				return;
			long remaining = deadline - clock.getAsLong();
			if (remaining > 0) {
				worker.schedule(() -> idle(epoch, idle, deadline, valid, restore), remaining, TimeUnit.NANOSECONDS);
				return;
			}
			++idleGeneration;
		}
		if (valid.getAsBoolean())
			restore.run();
	}

	synchronized void physics(boolean active) {
		if (physics != active) {
			physics = active;
			cancel();
		}
	}

	synchronized void stopped(BooleanSupplier valid, Runnable restore) {
		if (closed)
			return;
		long epoch = lifecycle;
		worker.execute(() -> {
			synchronized (RobotRestorationCoordinator.this) {
				if (!eligible(epoch))
					return;
			}
			if (valid.getAsBoolean())
				restore.run();
		});
	}

	private boolean eligible(long epoch) {
		return !closed && !physics && epoch == lifecycle;
	}

	synchronized BooleanSupplier validity() {
		long epoch = lifecycle;
		return () -> {
			synchronized (RobotRestorationCoordinator.this) {
				return eligible(epoch);
			}
		};
	}

	synchronized void cancel() {
		++lifecycle;
		++idleGeneration;
		moving = false;
	}

	@Override
	public synchronized void close() {
		closed = true;
		cancel();
		worker.shutdown();
	}
}
