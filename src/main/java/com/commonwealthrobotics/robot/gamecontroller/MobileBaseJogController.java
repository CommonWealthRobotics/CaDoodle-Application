package com.commonwealthrobotics.robot.gamecontroller;

import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.common.Log;

/** Schedules a loaded controller profile without imposing motion policy. */
public final class MobileBaseJogController implements IGameControlEvent, AutoCloseable {
	private final ScheduledExecutorService executor;
	private Optional<MobileBase> mobileBase = Optional.empty();
	private Optional<ControllerMapping> mapping = Optional.empty();
	private Optional<ScheduledFuture<?>> task = Optional.empty();
	private boolean closed;
	private boolean moving;
	private boolean parked;
	private boolean restoring;
	private ControllerMapping.ModeStatus modeStatus = ControllerMapping.ModeStatus.UNAVAILABLE;
	private Runnable modeListener = () -> {
	};
	private double walkingSpeedMetersPerSecond = WalkingSpeedSettings.load();
	private boolean walkingSpeedSupported;
	private Runnable walkingSpeedSupportListener = () -> {
	};
	private long binding;
	private Runnable motionListener = () -> {
	};

	public MobileBaseJogController() {
		this(Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "Robot Lab game controller");
			thread.setDaemon(true);
			return thread;
		}));
	}

	MobileBaseJogController(ScheduledExecutorService executor) {
		this.executor = Objects.requireNonNull(executor, "executor");
	}

	public synchronized Optional<MobileBase> getMobileBase() {
		return mobileBase;
	}

	public synchronized boolean isMoving() {
		return moving;
	}

	/** Called synchronously on transitions only; registration does not notify. */
	public synchronized void setMotionListener(Runnable listener) {
		motionListener = Objects.requireNonNull(listener, "listener");
	}

	public synchronized ControllerMapping.ModeStatus getModeStatus() {
		return modeStatus;
	}

	/** Called synchronously on transitions only; registration does not notify. */
	public synchronized void setModeListener(Runnable listener) {
		modeListener = Objects.requireNonNull(listener, "listener");
	}

	public synchronized boolean isClosed() {
		return closed;
	}

	public synchronized double getWalkingSpeedMetersPerSecond() {
		return walkingSpeedMetersPerSecond;
	}

	public synchronized boolean supportsWalkingSpeedOverride() {
		return walkingSpeedSupported;
	}

	public synchronized void setWalkingSpeedSupportListener(Runnable listener) {
		walkingSpeedSupportListener = Objects.requireNonNull(listener, "listener");
	}

	public synchronized void setWalkingSpeedMetersPerSecond(double speed) {
		WalkingSpeedSettings.validate(speed);
		walkingSpeedMetersPerSecond = speed;
		if (walkingSpeedSupported)
			invoke(profile -> profile.setWalkingSpeedMetersPerSecond(speed));
	}

	private void setWalkingSpeedSupported(boolean supported) {
		if (walkingSpeedSupported != supported) {
			walkingSpeedSupported = supported;
			walkingSpeedSupportListener.run();
		}
	}

	/** Takes ownership of the candidate, including rejected or failed bindings. */
	public synchronized void bind(MobileBase base, ControllerMapping candidate) {
		Objects.requireNonNull(candidate, "candidate");
		if (base == null || closed) {
			closeMapping(candidate);
			if (base == null)
				throw new NullPointerException("base");
			throw new IllegalStateException("Controller is closed");
		}
		if (mapping.isPresent() && mapping.get() == candidate) {
			if (mobileBase.get() != base)
				throw new IllegalArgumentException("Mapping already belongs to another base");
			return;
		}
		long generation = binding + 1;
		unbind();
		// Cleanup callbacks can replace or close this binding reentrantly;
		if (closed || binding != generation) {
			closeMapping(candidate);
			return;
		}
		mobileBase = Optional.of(base);
		mapping = Optional.of(candidate);
		parked = false;
		restoring = false;
		try {
			boolean speedSupported = candidate.supportsWalkingSpeedOverride();
			if (speedSupported)
				candidate.setWalkingSpeedMetersPerSecond(walkingSpeedMetersPerSecond);
			if (binding != generation || closed)
				return;
			setWalkingSpeedSupported(speedSupported);
			if (binding != generation || closed)
				return;
			ScheduledFuture<?> scheduled = executor.scheduleWithFixedDelay(() -> tick(generation), 30, 30,
					TimeUnit.MILLISECONDS);
			if (binding == generation)
				task = Optional.of(scheduled);
			else
				scheduled.cancel(false);
			poll(candidate, generation);
		} catch (Exception | AssertionError exception) {
			failed(generation, exception);
		}
	}

	public synchronized void unbind() {
		long generation = ++binding;
		Optional<ControllerMapping> previous = mapping;
		Optional<ScheduledFuture<?>> previousTask = task;
		mapping = Optional.empty();
		mobileBase = Optional.empty();
		task = Optional.empty();
		try {
			previousTask.ifPresent(scheduled -> scheduled.cancel(false));
		} catch (Exception | AssertionError exception) {
			Log.error(exception);
		}
		previous.ifPresent(this::closeMapping);
		try {
			if (generation == binding)
				setMoving(false);
		} catch (Exception | AssertionError exception) {
			Log.error(exception);
		}
		try {
			if (generation == binding)
				setModeStatus(ControllerMapping.ModeStatus.UNAVAILABLE);
		} catch (Exception | AssertionError exception) {
			Log.error(exception);
		}
		try {
			if (generation == binding)
				setWalkingSpeedSupported(false);
		} catch (Exception | AssertionError exception) {
			Log.error(exception);
		}
	}

	public synchronized void reset() {
		invoke(ControllerMapping::reset);
	}

	/** Stops pose writes without releasing the loaded mapping; call off the JavaFX thread. */
	public synchronized boolean beginRestoration(boolean requireIdle) {
		if (restoring || (requireIdle && moving))
			return false;
		restoring = true;
		parked = true;
		invoke(ControllerMapping::reset);
		return true;
	}

	public synchronized void endRestoration() {
		restoring = false;
	}

	@Override
	public synchronized void onEvent(String name, float value) {
		if (restoring)
			return;
		invoke(profile -> profile.onEvent(name, value));
		if (moving || value != 0)
			parked = false;
	}

	private void invoke(java.util.function.Consumer<ControllerMapping> operation) {
		if (!mapping.isPresent())
			return;
		long generation = binding;
		ControllerMapping profile = mapping.get();
		try {
			operation.accept(profile);
			poll(profile, generation);
		} catch (Exception | AssertionError exception) {
			failed(generation, exception);
		}
	}

	private synchronized void tick(long generation) {
		if (generation != binding || !mapping.isPresent())
			return;
		try {
			if (!mobileBase.get().isAvailable()) {
				unbind();
				return;
			}
			if (parked)
				// Parking suppresses pose writes, not state observation; motion endings
				// during the parked window must still publish their transition.
				poll(mapping.get(), generation);
			else
				invoke(ControllerMapping::run);
		} catch (Exception | AssertionError exception) {
			failed(generation, exception);
		}
	}

	private void poll(ControllerMapping profile, long generation) {
		if (generation != binding)
			return;
		boolean active = profile.isMoving();
		if (generation == binding)
			setMoving(active);
		if (generation != binding)
			return;
		ControllerMapping.ModeStatus status = profile.getModeStatus();
		if (generation == binding)
			setModeStatus(Objects.requireNonNull(status, "modeStatus"));
	}

	private void setModeStatus(ControllerMapping.ModeStatus status) {
		if (!modeStatus.equals(status)) {
			modeStatus = status;
			modeListener.run();
		}
	}

	private void setMoving(boolean active) {
		if (moving != active) {
			moving = active;
			motionListener.run();
		}
	}

	private void failed(long generation, Throwable exception) {
		ScriptErrorReporter.report(Optional.empty(), Optional.empty(), exception);
		if (generation == binding)
			unbind();
		Log.error(exception);
	}

	private void closeMapping(ControllerMapping profile) {
		try {
			profile.close();
		} catch (Exception | AssertionError exception) {
			Log.error(exception);
		}
	}

	@Override
	public synchronized void close() {
		if (closed)
			return;
		closed = true;
		try {
			unbind();
		} finally {
			executor.shutdown();
		}
	}
}
