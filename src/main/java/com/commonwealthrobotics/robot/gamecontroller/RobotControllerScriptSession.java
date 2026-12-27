package com.commonwealthrobotics.robot.gamecontroller;

import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;

import java.io.File;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

/** Owns one project-local mapping and watch for the currently active robot tab. */
public final class RobotControllerScriptSession implements AutoCloseable {
	private enum Phase {
		INACTIVE, LOADING, READY, FAILED
	}
	private Phase phase = Phase.INACTIVE;
	@FunctionalInterface
	public interface MappingLoader {
		ControllerMapping load(File file, MobileBase base, CSGDatabaseInstance database) throws Exception;
	}

	@FunctionalInterface
	public interface WatchFactory {
		AutoCloseable watch(File file, Runnable changed) throws Exception;
	}

	private final MobileBaseJogController controller;
	private final Executor background;
	private final Consumer<Runnable> ui;
	private final Runnable resetInput;
	private final MappingLoader loader;
	private final WatchFactory watchers;
	private Optional<Target> active = Optional.empty();
	private Optional<File> localFile = Optional.empty();
	private Optional<AutoCloseable> watch = Optional.empty();
	private long revision;

	public RobotControllerScriptSession(MobileBaseJogController controller, Executor background, Consumer<Runnable> ui,
			Runnable resetInput) {
		this(controller, background, ui, resetInput, GroovyControllerMapping::load, ControllerFileWatcher::new);
	}

	public RobotControllerScriptSession(MobileBaseJogController controller, Executor background, Consumer<Runnable> ui,
			Runnable resetInput, MappingLoader loader, WatchFactory watchers) {
		this.controller = Objects.requireNonNull(controller, "controller");
		this.background = Objects.requireNonNull(background, "background");
		this.ui = Objects.requireNonNull(ui, "ui");
		this.resetInput = Objects.requireNonNull(resetInput, "resetInput");
		this.loader = Objects.requireNonNull(loader, "loader");
		this.watchers = Objects.requireNonNull(watchers, "watchers");
	}

	public synchronized Optional<File> getFile() {
		return localFile;
	}

	public synchronized void activate(CaDoodleFile project, MobileBaseBuilder builder) {
		if (active.isPresent() && active.get().matches(project, builder)) {
			if (phase == Phase.LOADING || (phase == Phase.READY && controller.getMobileBase().isPresent()))
				return;
			if (watch.isPresent() && localFile.isPresent()) {
				changed(active.get());
				return;
			}
		}
		clearActive();
		Target target = new Target(project, builder);
		active = Optional.of(target);
		phase = Phase.LOADING;
		long token = revision;
		resetInput(token);
		background.execute(() -> prepare(target, token));
	}

	public synchronized void deactivate() {
		if (!active.isPresent())
			return;
		clearActive();
		resetInput(revision);
	}

	private void clearActive() {
		Optional<Target> previousTarget = active;
		Optional<File> previousFile = localFile;
		revision++;
		phase = Phase.INACTIVE;
		active = Optional.empty();
		localFile = Optional.empty();
		Optional<AutoCloseable> previousWatch = watch;
		watch = Optional.empty();
		previousWatch.ifPresent(resource -> closeResource(resource, previousTarget, previousFile));
		stopMapping(previousTarget, previousFile);
	}

	private void prepare(Target target, long token) {
		try {
			synchronized (this) {
				if (!current(target, token))
					return;
			}
			File file = target.builder.getControllerScript(target.project);
			synchronized (this) {
				if (!current(target, token))
					return;
				localFile = Optional.of(file);
				watch = Optional.of(watchers.watch(file, () -> changed(target)));
			}
			load(target, token, file);
		} catch (Exception | AssertionError failure) {
			failed(target, token);
			report(target, Optional.empty(), failure);
		}
	}

	private synchronized void changed(Target target) {
		if (!active.isPresent() || active.get() != target || !localFile.isPresent())
			return;
		long token = ++revision;
		phase = Phase.LOADING;
		stopMapping(active, localFile);
		resetInput(token);
		File file = localFile.get();
		// Reload the existing project file; deletion must not replace a user's script with upstream content;
		background.execute(() -> load(target, token, file));
	}

	private void load(Target target, long token, File file) {
		synchronized (this) {
			if (!current(target, token))
				return;
		}
		try {
			ControllerMapping mapping = loader.load(file, target.base, target.project.getCsgDBinstance());
			try {
				ui.accept(() -> publish(target, token, file, mapping));
			} catch (RuntimeException | AssertionError failure) {
				closeResource(mapping, Optional.of(target), Optional.of(file));
				throw failure;
			}
		} catch (Exception | AssertionError failure) {
			failed(target, token);
			report(target, Optional.of(file),
					new IllegalStateException("Unable to load controller mapping " + file, failure));
		}
	}

	private synchronized void publish(Target target, long token, File file, ControllerMapping mapping) {
		if (!current(target, token)) {
			closeResource(mapping, Optional.of(target), Optional.of(file));
			return;
		}
		try {
			resetInput.run();
			if (!current(target, token)) {
				closeResource(mapping, Optional.of(target), Optional.of(file));
				return;
			}
			mapping.reset();
		} catch (Exception | AssertionError failure) {
			closeResource(mapping, Optional.of(target), Optional.of(file));
			failed(target, token);
			report(target, Optional.of(file), failure);
			return;
		}
		if (!current(target, token)) {
			closeResource(mapping, Optional.of(target), Optional.of(file));
			return;
		}
		try {
			controller.bind(target.base, mapping);
			if (current(target, token))
				phase = controller.getMobileBase().isPresent() ? Phase.READY : Phase.FAILED;
		} catch (Exception | AssertionError failure) {
			failed(target, token);
			report(target, Optional.of(file), failure);
		}
	}

	private synchronized void failed(Target target, long token) {
		if (current(target, token))
			phase = Phase.FAILED;
	}

	private boolean current(Target target, long token) {
		return revision == token && active.isPresent() && active.get() == target
				&& target.matches(target.project, target.builder);
	}

	private void resetInput(long token) {
		ui.accept(() -> {
			synchronized (this) {
				if (revision == token)
					resetInput.run();
			}
		});
	}

	private void stopMapping(Optional<Target> target, Optional<File> source) {
		try {
			controller.unbind();
		} catch (Exception | AssertionError failure) {
			report(target, source, failure);
		}
	}

	private void closeResource(AutoCloseable resource, Optional<Target> target, Optional<File> source) {
		try {
			resource.close();
		} catch (Exception | AssertionError failure) {
			report(target, source, failure);
		}
	}

	private void report(Optional<Target> target, Optional<File> source, Throwable failure) {
		Log.error(failure);
		ScriptErrorReporter.report(target.map(origin -> origin.project.getCsgDBinstance()), source, failure);
	}

	private void report(Target target, Optional<File> source, Throwable failure) {
		report(Optional.of(target), source, failure);
	}

	@Override
	public void close() {
		deactivate();
	}

	private static final class Target {
		final CaDoodleFile project;
		final MobileBaseBuilder builder;
		final MobileBase base;
		final File projectFile;

		Target(CaDoodleFile project, MobileBaseBuilder builder) {
			this.project = Objects.requireNonNull(project, "project");
			this.builder = Objects.requireNonNull(builder, "builder");
			base = Objects.requireNonNull(builder.getMobileBase(), "builder mobile base");
			projectFile = Objects.requireNonNull(project.getSelf(), "project file").getAbsoluteFile();
		}

		boolean matches(CaDoodleFile project, MobileBaseBuilder builder) {
			return this.project == project && this.builder == builder && base == builder.getMobileBase()
					&& projectFile.equals(project.getSelf().getAbsoluteFile());
		}
	}
}
