package com.commonwealthrobotics.robot.gamecontroller;

import java.util.HashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

/**
 * Physical gamepad mapping from OperationSmallKat/Katapult launch.groovy;
 * uses MobileBase drive/pose commands without its device discovery or script UI.
 *
 * @see <a href="https://github.com/OperationSmallKat/Katapult/blob/a9d6cda09000929d01a72483b6e1714de74ede97/launch.groovy#L71-L136">Physical controller profile</a>
 */
public final class MobileBaseJogController implements IGameControlEvent, AutoCloseable {
	private enum Mode {
		WALK, POSE
	}
	private final ScheduledExecutorService executor;
	private Optional<MobileBase> mobileBase = Optional.empty();
	private Optional<ScheduledFuture<?>> task = Optional.empty();
	private Mode requestedMode = Mode.WALK;
	private Mode mode = Mode.WALK;
	private boolean capturePose;
	private boolean closed;
	private boolean moving;
	private Runnable motionListener = () -> {
	};
	private long binding;
	private double forward, strafe, turn, pitch;
	private TransformNR poseOrigin = new TransformNR();
	private HashMap<DHParameterKinematics, TransformNR> tips = new HashMap<>();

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

	/** Includes pending neutral input until its final drive tick completes. */
	public synchronized boolean isMoving() {
		return moving;
	}

	/** Called synchronously on transitions only; registration does not notify. */
	public synchronized void setMotionListener(Runnable listener) {
		motionListener = Objects.requireNonNull(listener, "listener");
	}

	private void setMoving(boolean active) {
		if (moving == active)
			return;
		moving = active;
		motionListener.run();
	}

	private boolean hasActiveInput() {
		return Math.abs(forward) > .001 || Math.abs(strafe) > .001 || Math.abs(turn) > .001 || Math.abs(pitch) > .001;
	}

	/** Changing targets clears held controls; binding never connects hardware. */
	public synchronized void setMobileBase(Optional<MobileBase> target) {
		Objects.requireNonNull(target, "target");
		if (closed && target.isPresent())
			throw new IllegalStateException("Controller is closed");
		if (mobileBase.equals(target))
			return;
		long generation = ++binding;
		task.ifPresent(scheduled -> scheduled.cancel(false));
		task = Optional.empty();
		Optional<MobileBase> previous = mobileBase;
		mobileBase = Optional.empty();
		try {
			previous.ifPresent(MobileBase::stopDrive);
		} finally {
			clearInput();
		}
		mobileBase = target;
		target.ifPresent(base -> task = Optional
				.of(executor.scheduleWithFixedDelay(() -> drive(base, generation), 30, 30, TimeUnit.MILLISECONDS)));
	}

	public synchronized boolean isClosed() {
		return closed;
	}

	public synchronized void reset() {
		try {
			mobileBase.ifPresent(MobileBase::stopDrive);
		} finally {
			clearInput();
		}
	}

	private void clearInput() {
		forward = strafe = turn = pitch = 0;
		mode = requestedMode = Mode.WALK;
		capturePose = false;
		poseOrigin = new TransformNR();
		tips = new HashMap<>();
		setMoving(false);
	}

	@Override
	public synchronized void onEvent(String name, float value) {
		if (!mobileBase.isPresent())
			return;
		switch (name) {
			case "r-joy-up-down" :
				forward = -value;
				break;
			case "l-joy-left-right" :
				strafe = -value;
				break;
			case "r-joy-left-right" :
				turn = -value;
				break;
			case "l-joy-up-down" :
				pitch = value;
				break;
			case "x-mode" :
				if (value > 0) {
					requestedMode = Mode.WALK;
					capturePose = false;
				}
				break;
			case "y-mode" :
				if (value > 0) {
					requestedMode = Mode.POSE;
					capturePose = true;
				}
				break;
			default :
				break;
		}
		if (hasActiveInput())
			setMoving(true);
	}

	private synchronized void drive(MobileBase base, long generation) {
		// A cancelled task must never deliver its input to a replacement robot;
		if (generation != binding || !mobileBase.isPresent() || mobileBase.get() != base)
			return;
		try {
			if (!base.isAvailable()) {
				setMobileBase(Optional.empty());
				return;
			}
			if (mode != requestedMode && requestedMode == Mode.POSE)
				base.stopDrive();
			if (capturePose) {
				tips = new HashMap<>();
				for (DHParameterKinematics leg : base.getLegs())
					tips.put(leg, leg.getCurrentTaskSpaceTransform());
				poseOrigin = base.getFiducialToGlobalTransform().copy();
				capturePose = false;
			}
			if (mode == Mode.POSE && requestedMode == Mode.WALK)
				pose(base, new TransformNR());
			mode = requestedMode;
			if (mode == Mode.POSE) {
				pose(base, new TransformNR(0, -10 * turn, 10 * forward, new RotationNR(0, 10 * strafe, 5 * pitch)));
			} else if (hasActiveInput()) {
				base.DriveArc(new TransformNR(forward * .4, strafe * .2, 0, new RotationNR(0, turn * .2, 0)), .002);
			}
			// Release only after the final neutral pose has reached the robot;
			if (generation == binding)
				setMoving(hasActiveInput());
		} catch (Exception exception) {
			setMobileBase(Optional.empty());
			Log.error(exception);
		}
	}

	private void pose(MobileBase base, TransformNR delta) throws Exception {
		TransformNR around = base.getIMUFromCentroid();
		// MobileBase.pose conjugates by the IMU frame; retain the placed body's origin;
		base.pose(around.inverse().times(poseOrigin).times(around).times(delta), around, tips);
	}

	@Override
	public synchronized void close() {
		try {
			setMobileBase(Optional.empty());
		} finally {
			closed = true;
			executor.shutdown();
		}
	}
}
