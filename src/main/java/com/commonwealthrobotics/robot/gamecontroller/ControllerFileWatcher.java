package com.commonwealthrobotics.robot.gamecontroller;

import java.io.File;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;

import com.neuronrobotics.sdk.common.Log;

/** Each tab owns its watch; closing it must not close another consumer's listener. */
final class ControllerFileWatcher implements AutoCloseable {
	private final WatchService service;
	private final Path filename;
	private final Runnable changed;
	private volatile boolean open = true;

	ControllerFileWatcher(File file, Runnable changed) throws IOException {
		Path path = file.toPath().toAbsolutePath().normalize();
		filename = path.getFileName();
		this.changed = changed;
		service = FileSystems.getDefault().newWatchService();
		try {
			path.getParent().register(service, StandardWatchEventKinds.ENTRY_CREATE,
					StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
		} catch (IOException | RuntimeException failure) {
			service.close();
			throw failure;
		}
		Thread thread = new Thread(this::watch, "Robot controller script: " + filename);
		thread.setDaemon(true);
		thread.start();
	}

	private void watch() {
		try {
			while (open) {
				WatchKey key = service.take();
				for (WatchEvent<?> event : key.pollEvents()) {
					if (!open)
						return;
					if (event.kind() == StandardWatchEventKinds.OVERFLOW || filename.equals(event.context()))
						changed.run();
				}
				if (!key.reset()) {
					if (open)
						changed.run();
					return;
				}
			}
		} catch (ClosedWatchServiceException closed) {
			// Normal tab deactivation;
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} catch (RuntimeException failure) {
			Log.error(failure);
		} finally {
			try {
				close();
			} catch (IOException failure) {
				Log.error(failure);
			}
		}
	}

	@Override
	public synchronized void close() throws IOException {
		if (!open)
			return;
		open = false;
		service.close();
	}
}
