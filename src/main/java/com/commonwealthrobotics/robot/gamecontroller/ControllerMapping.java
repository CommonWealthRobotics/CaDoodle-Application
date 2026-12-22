package com.commonwealthrobotics.robot.gamecontroller;

import java.util.Objects;
import java.util.Optional;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;

/** A loaded controller profile owns input state and robot motion cleanup. */
public interface ControllerMapping extends IGameControlEvent, Runnable, AutoCloseable {
	enum Mode {
		DRIVE, POSE, UNAVAILABLE
	}

	final class ModeStatus {
		public static final ModeStatus UNAVAILABLE = new ModeStatus(Mode.UNAVAILABLE, Optional.empty(),
				Optional.empty());
		private final Mode mode;
		private final Optional<String> driveButton;
		private final Optional<String> poseButton;

		public ModeStatus(Mode mode, Optional<String> driveButton, Optional<String> poseButton) {
			this.mode = Objects.requireNonNull(mode, "mode");
			this.driveButton = validateButton(driveButton);
			this.poseButton = validateButton(poseButton);
		}

		private static Optional<String> validateButton(Optional<String> button) {
			Objects.requireNonNull(button, "button");
			if (button.isPresent() && button.get().codePoints().allMatch(Character::isWhitespace))
				throw new IllegalArgumentException("Button label must not be blank");
			return button;
		}

		public Mode getMode() {
			return mode;
		}

		public Optional<String> getDriveButton() {
			return driveButton;
		}

		public Optional<String> getPoseButton() {
			return poseButton;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other)
				return true;
			if (!(other instanceof ModeStatus))
				return false;
			ModeStatus status = (ModeStatus) other;
			return mode == status.mode && driveButton.equals(status.driveButton)
					&& poseButton.equals(status.poseButton);
		}

		@Override
		public int hashCode() {
			return Objects.hash(mode, driveButton, poseButton);
		}
	}

	default ModeStatus getModeStatus() {
		return ModeStatus.UNAVAILABLE;
	}

	default boolean supportsWalkingSpeedOverride() {
		return false;
	}

	default void setWalkingSpeedMetersPerSecond(double speed) {
		throw new UnsupportedOperationException("This controller profile does not expose walking speed");
	}

	void reset();

	boolean isMoving();

	@Override
	void close();
}
