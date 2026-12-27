package com.commonwealthrobotics.robot;

import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;

import java.io.File;
import java.nio.file.WatchEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.util.FileChangeWatcher;
import com.neuronrobotics.bowlerstudio.util.IFileChangeListener;
import com.neuronrobotics.sdk.common.Log;

/** Project-local dependencies; saves remain pending until the timeline is idle. */
public final class RobotCadScriptSession implements AutoCloseable {
	@FunctionalInterface
	public interface WatchFactory {
		AutoCloseable watch(File file, Runnable changed) throws Exception;
	}

	private final ActiveProject active;
	private final Executor executor;
	private final WatchFactory factory;
	private final Map<AddRobotLimb, Set<File>> dependencies = new HashMap<>();
	private final Map<File, Subscription> watches = new HashMap<>();
	private final Set<File> pending = new HashSet<>();
	private Optional<CaDoodleFile> project = Optional.empty();
	private boolean running;
	private long generation;
	private Optional<ScheduledExecutorService> timer = Optional.empty();

	public RobotCadScriptSession(ActiveProject active) {
		this(active, command -> {
			Thread worker = new Thread(command, "Robot CAD replay");
			worker.setDaemon(true);
			worker.start();
		}, RobotCadScriptSession::watchFile);
		ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(command -> {
			Thread worker = new Thread(command, "Robot CAD dependencies");
			worker.setDaemon(true);
			return worker;
		});
		timer = Optional.of(scheduler);
		// Project close and failed operations have no reliable idle notification;
		scheduler.scheduleWithFixedDelay(() -> {
			try {
				refresh();
			} catch (Exception failure) {
				Log.error(failure);
				ScriptErrorReporter.report(Optional.empty(), Optional.empty(),
						failure);
			}
		}, 100, 100, TimeUnit.MILLISECONDS);
	}

	public RobotCadScriptSession(ActiveProject active, Executor executor, WatchFactory factory) {
		this.active = active;
		this.executor = executor;
		this.factory = factory;
	}

	public void register(CaDoodleFile file, AddRobotLimb operation) throws Exception {
		register(file, operation,
				ScriptingEngine.fileFromGit(operation.getLimbOption().getUrl(),
						operation.getLimbOption().getSourceFile()),
				ScriptingEngine.fileFromGit(operation.getKinematics().getGitCadEngine()));
	}

	public synchronized void register(CaDoodleFile file, AddRobotLimb operation, File... sources) throws Exception {
		if (!active.isOpen() || active.get() != file || !file.getOperations().contains(operation))
			return;
		if (!project.isPresent() || project.get() != file) {
			reset();
			project = Optional.of(file);
		}
		Set<File> files = new HashSet<>();
		for (File source : sources) {
			File canonical = source.getCanonicalFile();
			files.add(canonical);
			if (!watches.containsKey(canonical)) {
				Subscription subscription = new Subscription(canonical);
				watches.put(canonical, subscription);
			}
		}
		dependencies.put(operation, files);
		prune();
	}

	private synchronized void changed(File source, Subscription subscription) {
		if (watches.get(source) != subscription)
			return;
		pending.add(source);
		refresh();
	}

	public synchronized void refresh() {
		if (!project.isPresent())
			return;
		if (!active.isOpen() || active.get() != project.get()) {
			reset();
			return;
		}
		prune();
		CaDoodleFile file = project.get();
		if (running || active.isDisableRegenerate() || pending.isEmpty() || file.isOperationRunning()
				|| file.isRegenerating() || file.getPercentInitialized() < 1)
			return;
		running = true;
		long token = generation;
		executor.execute(() -> replay(file, token));
	}

	private void replay(CaDoodleFile file, long token) {
		try {
			CaDoodleOperation earliest;
			synchronized (this) {
				if (token != generation || !active.isOpen() || active.get() != file)
					return;
				if (active.isDisableRegenerate() || file.isOperationRunning() || file.isRegenerating()
						|| file.getPercentInitialized() < 1)
					return;
				prune();
				Map<MobileBaseBuilder, AddRobotLimb> builders = new LinkedHashMap<>();
				for (CaDoodleOperation operation : new ArrayList<>(file.getOperations())) {
					Set<File> files = dependencies.get(operation);
					if (files != null && files.stream().anyMatch(pending::contains)) {
						AddRobotLimb limb = (AddRobotLimb) operation;
						builders.putIfAbsent(limb.getMobilBaseBuilder(), limb);
					}
				}
				pending.clear();
				if (builders.isEmpty())
					return;
				earliest = builders.values().iterator().next();
				file.getCsgDBinstance().saveDatabase();
				for (Map.Entry<MobileBaseBuilder, AddRobotLimb> entry : builders.entrySet())
					entry.getKey().clear(entry.getValue());
			}
			if (!active.isOpen() || active.get() != file)
				return;
			Thread replay = active.regenerateFrom(file, earliest);
			if (replay == null)
				throw new IllegalStateException("Robot CAD regeneration was not started");
			replay.join();
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			Log.error(interrupted);
		} catch (Exception failure) {
			Log.error(failure);
			ScriptErrorReporter.report(Optional.of(file.getCsgDBinstance()),
					Optional.empty(), failure);
		} finally {
			synchronized (this) {
				running = false;
			}
			refresh();
		}
	}

	private void prune() {
		dependencies.keySet().removeIf(operation -> !project.get().getOperations().contains(operation)
				|| operation.getCaDoodleFile() != project.get());
		Set<File> needed = new HashSet<>();
		for (Set<File> files : dependencies.values())
			needed.addAll(files);
		for (File file : new ArrayList<>(watches.keySet())) {
			if (!needed.contains(file))
				closeResource(watches.remove(file).resource);
		}
		pending.retainAll(needed);
	}

	private void reset() {
		generation++;
		for (Subscription subscription : watches.values())
			closeResource(subscription.resource);
		watches.clear();
		dependencies.clear();
		pending.clear();
		project = Optional.empty();
	}

	@Override
	public synchronized void close() {
		reset();
		timer.ifPresent(ScheduledExecutorService::shutdown);
	}

	private static void closeResource(AutoCloseable resource) {
		try {
			resource.close();
		} catch (Exception failure) {
			Log.error(failure);
			ScriptErrorReporter.report(Optional.empty(), Optional.empty(),
					failure);
		}
	}

	static AutoCloseable watchFile(File file, Runnable changed) throws Exception {
		FileChangeWatcher watcher = FileChangeWatcher.watch(file);
		IFileChangeListener listener = new IFileChangeListener() {
			@Override
			public void onFileChange(File changedFile, WatchEvent event) {
				changed.run();
			}

			@Override
			public void onFileDelete(File deletedFile) {
				changed.run();
			}
		};
		watcher.addIFileChangeListener(listener);
		return () -> watcher.removeIFileChangeListener(listener);
	}

	private final class Subscription {
		final AutoCloseable resource;

		Subscription(File file) throws Exception {
			resource = factory.watch(file, () -> changed(file, this));
		}
	}
}
