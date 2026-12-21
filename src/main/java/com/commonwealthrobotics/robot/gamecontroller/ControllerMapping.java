package com.commonwealthrobotics.robot.gamecontroller;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;

/** A loaded controller profile owns input state and robot motion cleanup. */
public interface ControllerMapping extends IGameControlEvent, Runnable, AutoCloseable {
	void reset();

	boolean isMoving();

	@Override
	void close();
}
