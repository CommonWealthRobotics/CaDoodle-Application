package com.commonwealthrobotics.robot.gamecontroller;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Optional;
import java.util.Objects;

import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;

/**
 * Runs a mapping script with the selected MobileBase in args[0].
 * Profiles may expose public getControllerMode() returning "drive", "pose", or
 * "unavailable" for their committed mode, and optional public getDriveModeButton()
 * and getPoseModeButton() returning nonblank display labels. Legacy profiles need
 * no extension and report unavailable; fields and input events are not inferred.
 * A public setWalkingSpeedMetersPerSecond(double) opts into full-stick speed
 * configuration; profiles without it retain their own motion policy.
 */
public final class GroovyControllerMapping implements ControllerMapping {
	private final Object delegate;
	private final File source;
	private final CSGDatabaseInstance database;
	private final Method reset;
	private final Method isMoving;
	private final Optional<Method> controllerMode;
	private final Optional<Method> driveButton;
	private final Optional<Method> poseButton;
	private final Optional<Method> walkingSpeed;
	private boolean closed;

	private GroovyControllerMapping(Object delegate, Method reset, Method isMoving, File source,
			CSGDatabaseInstance database) {
		this.source = source;
		this.database = database;
		this.delegate = delegate;
		this.reset = reset;
		this.isMoving = isMoving;
		this.controllerMode = optionalMethod(delegate, "getControllerMode");
		this.driveButton = optionalMethod(delegate, "getDriveModeButton");
		this.poseButton = optionalMethod(delegate, "getPoseModeButton");
		this.walkingSpeed = optionalMethod(delegate, "setWalkingSpeedMetersPerSecond", double.class);
	}

	public static ControllerMapping load(File file, MobileBase base, CSGDatabaseInstance db) {
		Objects.requireNonNull(file, "file");
		Objects.requireNonNull(base, "base");
		Objects.requireNonNull(db, "db");
		ArrayList<Object> args = new ArrayList<Object>(Collections.singletonList(base));
		Optional<AutoCloseable> cleanupCandidate = Optional.empty();
		try {
			Object candidate = ScriptingEngine.inlineFileScriptRun(db, file, args);
			if (candidate instanceof AutoCloseable)
				cleanupCandidate = Optional.of((AutoCloseable) candidate);
			if (!(candidate instanceof IGameControlEvent) || !(candidate instanceof Runnable)
					|| !(candidate instanceof AutoCloseable))
				throw new IllegalArgumentException("Script must return IGameControlEvent, Runnable and AutoCloseable");
			Method reset = candidate.getClass().getMethod("reset");
			Method moving = candidate.getClass().getMethod("isMoving");
			GroovyControllerMapping mapping = new GroovyControllerMapping(candidate, reset, moving, file, db);
			if (!(mapping.invoke(moving, candidate) instanceof Boolean))
				throw new IllegalArgumentException("Mapping isMoving() must return boolean");
			mapping.getModeStatus();
			return mapping;
		} catch (Exception | AssertionError failure) {
			IllegalArgumentException error = new IllegalArgumentException(
					"Invalid controller mapping in " + file + ": " + failure.getMessage(), failure);
			if (cleanupCandidate.isPresent()) {
				try {
					cleanupCandidate.get().close();
				} catch (Exception | AssertionError cleanup) {
					ScriptErrorReporter.reportExecution(db, file, cleanup);
					error.addSuppressed(cleanup);
				} catch (Error cleanup) {
					ScriptErrorReporter.reportExecution(db, file, cleanup);
					throw cleanup;
				}
			}
			throw error;
		}
	}

	private static Optional<Method> optionalMethod(Object target, String name, Class<?>... parameterTypes) {
		try {
			return Optional.of(target.getClass().getMethod(name, parameterTypes));
		} catch (NoSuchMethodException exception) {
			return Optional.empty();
		}
	}

	@Override
	public synchronized boolean supportsWalkingSpeedOverride() {
		return !closed && walkingSpeed.isPresent();
	}

	@Override
	public synchronized void setWalkingSpeedMetersPerSecond(double speed) {
		WalkingSpeedSettings.validate(speed);
		if (closed)
			throw new IllegalStateException("Controller mapping is closed");
		if (!walkingSpeed.isPresent())
			throw new UnsupportedOperationException("Controller mapping does not expose walking speed");
		invoke(walkingSpeed.get(), delegate, speed);
	}

	@Override
	public synchronized ModeStatus getModeStatus() {
		if (closed || !controllerMode.isPresent())
			return ModeStatus.UNAVAILABLE;
		Object value = invoke(controllerMode.get(), delegate);
		Mode mode;
		if ("drive".equals(value))
			mode = Mode.DRIVE;
		else if ("pose".equals(value))
			mode = Mode.POSE;
		else if ("unavailable".equals(value))
			mode = Mode.UNAVAILABLE;
		else
			throw new IllegalArgumentException("Mapping getControllerMode() must return drive, pose, or unavailable");
		return new ModeStatus(mode, buttonLabel(driveButton), buttonLabel(poseButton));
	}

	private Optional<String> buttonLabel(Optional<Method> getter) {
		if (!getter.isPresent())
			return Optional.empty();
		Object value = invoke(getter.get(), delegate);
		if (!(value instanceof String))
			throw new IllegalArgumentException(
					"Mapping " + getter.get().getName() + "() must return a nonblank String");
		return Optional.of((String) value);
	}

	private Object invoke(Method method, Object target, Object... args) {
		try {
			return method.invoke(target, args);
		} catch (InvocationTargetException exception) {
			ScriptErrorReporter.reportExecution(database, source, exception.getCause());
			throw new IllegalStateException("Controller mapping " + method.getName() + " failed", exception.getCause());
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Cannot invoke controller mapping " + method.getName(), exception);
		}
	}

	private void execute(Runnable invocation) {
		try {
			invocation.run();
		} catch (RuntimeException | Error failure) {
			ScriptErrorReporter.reportExecution(database, source, failure);
			throw failure;
		}
	}

	@Override
	public synchronized void onEvent(String name, float value) {
		if (!closed)
			execute(() -> ((IGameControlEvent) delegate).onEvent(name, value));
	}

	@Override
	public synchronized void run() {
		if (!closed)
			execute(() -> ((Runnable) delegate).run());
	}

	@Override
	public synchronized void reset() {
		if (!closed)
			invoke(reset, delegate);
	}

	@Override
	public synchronized boolean isMoving() {
		if (closed)
			return false;
		Object result = invoke(isMoving, delegate);
		if (!(result instanceof Boolean))
			throw new IllegalStateException("Mapping isMoving() must return boolean");
		return (Boolean) result;
	}

	@Override
	public synchronized void close() {
		if (closed)
			return;
		closed = true;
		try {
			((AutoCloseable) delegate).close();
		} catch (Exception | AssertionError exception) {
			ScriptErrorReporter.reportExecution(database, source, exception);
			throw new IllegalStateException("Controller mapping close failed", exception);
		} catch (Error failure) {
			ScriptErrorReporter.reportExecution(database, source, failure);
			throw failure;
		}
	}
}
