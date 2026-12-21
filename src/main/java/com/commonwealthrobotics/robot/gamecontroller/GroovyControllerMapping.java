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
import groovy.lang.Binding;
import groovy.lang.GroovyClassLoader;
import groovy.lang.GroovyShell;
import groovy.lang.Script;
import groovy.lang.MetaMethod;

/** Loads only the mapping factory; the script's standalone entry point is never run. */
public final class GroovyControllerMapping implements ControllerMapping {
	private final Object delegate;
	private final Method reset;
	private final Method isMoving;
	private final GroovyClassLoader loader;
	private boolean closed;

	private GroovyControllerMapping(Object delegate, Method reset, Method isMoving, GroovyClassLoader loader) {
		this.delegate = delegate;
		this.reset = reset;
		this.isMoving = isMoving;
		this.loader = loader;
	}

	public static ControllerMapping load(File file, MobileBase base, CSGDatabaseInstance db) {
		Objects.requireNonNull(file, "file");
		Objects.requireNonNull(base, "base");
		Objects.requireNonNull(db, "db");
		Binding binding = new Binding();
		binding.setVariable("args", new ArrayList<Object>(Collections.singletonList(base)));
		binding.setVariable("csgdb", db);
		GroovyShell shell = new GroovyShell(GroovyControllerMapping.class.getClassLoader(), binding);
		Optional<AutoCloseable> cleanupCandidate = Optional.empty();
		try {
			Script script = shell.parse(file);
			Object[] arguments = {base};
			MetaMethod factory = script.getMetaClass().getMetaMethod("createControllerMapping", arguments);
			if (factory == null || !factory.isPublic())
				throw new IllegalArgumentException("Missing public createControllerMapping(base) factory");
			Object candidate = factory.invoke(script, arguments);
			if (candidate instanceof AutoCloseable)
				cleanupCandidate = Optional.of((AutoCloseable) candidate);
			if (!(candidate instanceof IGameControlEvent) || !(candidate instanceof Runnable)
					|| !(candidate instanceof AutoCloseable))
				throw new IllegalArgumentException("Factory must return IGameControlEvent, Runnable and AutoCloseable");
			Method reset = candidate.getClass().getMethod("reset");
			Method moving = candidate.getClass().getMethod("isMoving");
			if (!(invoke(moving, candidate) instanceof Boolean))
				throw new IllegalArgumentException("Mapping isMoving() must return boolean");
			return new GroovyControllerMapping(candidate, reset, moving, shell.getClassLoader());
		} catch (Exception | AssertionError failure) {
			IllegalArgumentException error = new IllegalArgumentException(
					"Invalid controller mapping (createControllerMapping) in " + file + ": " + failure.getMessage(),
					failure);
			if (cleanupCandidate.isPresent()) {
				try {
					cleanupCandidate.get().close();
				} catch (Exception | AssertionError cleanup) {
					error.addSuppressed(cleanup);
				}
			}
			try {
				shell.getClassLoader().close();
			} catch (Exception | AssertionError cleanup) {
				error.addSuppressed(cleanup);
			}
			throw error;
		}
	}

	private static Object invoke(Method method, Object target, Object... args) {
		try {
			return method.invoke(target, args);
		} catch (InvocationTargetException exception) {
			throw new IllegalStateException("Controller mapping " + method.getName() + " failed", exception.getCause());
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Cannot invoke controller mapping " + method.getName(), exception);
		}
	}

	@Override
	public synchronized void onEvent(String name, float value) {
		if (!closed)
			((IGameControlEvent) delegate).onEvent(name, value);
	}

	@Override
	public synchronized void run() {
		if (!closed)
			((Runnable) delegate).run();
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
		try (GroovyClassLoader resource = loader) {
			((AutoCloseable) delegate).close();
		} catch (Exception | AssertionError exception) {
			throw new IllegalStateException("Controller mapping close failed", exception);
		}
	}
}
