package com.neuronrobotics.bowlerstudio.physics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsManager.State;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Transform;

class CaDoodlePhysicsNativeTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void realEngineStepsVisibleFreePartAndStopRestoresDocumentMesh() throws Exception {
		CSG free = new Cube(10).toCSG().toZMin().movez(20);
		CSG fixed = new Cube(100, 100, 10).toCSG().toZMax();
		CSG hidden = new Cube(10).toCSG().toZMin().movez(40);
		hidden.setIsHide(true);
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(file.getCurrentState()).thenReturn(Arrays.asList(free, fixed, hidden));
		when(file.getMobileBases()).thenReturn(new ArrayList<MobileBase>());
		when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
		CountDownLatch initialized = new CountDownLatch(1);
		CountDownLatch moved = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();
		AtomicReference<MeshView> mesh = new AtomicReference<>();
		onFx(() -> {
			mesh.set(free.getMesh());
			mesh.get().getTransforms().addListener((ListChangeListener<Transform>) change -> {
				while (change.next()) {
					for (Transform transform : change.getAddedSubList()) {
						assertTrue(transform instanceof Affine);
						((Affine) transform).tzProperty().addListener((observable, previous, next) -> {
							if (next.doubleValue() < 0)
								moved.countDown();
						});
					}
				}
			});
		});
		CaDoodlePhysicsManager manager = new CaDoodlePhysicsManager(file, directory.toFile());
		manager.addListener(new CaDoodlePhysicsManager.Listener() {
			public void onStateChanged(State state) {
				if (state == State.RUNNING)
					manager.pause();
				if (state == State.PAUSED)
					initialized.countDown();
			}

			public void onError(Throwable error) {
				failure.set(error);
				initialized.countDown();
				moved.countDown();
			}
		});
		File previousWorkspace = ScriptingEngine.getWorkspace();
		try {
			ScriptingEngine.setWorkspace(directory.toFile());
			MaterialCatalogFixture.install();
			onFx(manager::start);
			assertTrue(initialized.await(30, TimeUnit.SECONDS), "Physics initialization completed");
			assertNull(failure.get(), () -> String.valueOf(failure.get()));
			assertEquals(State.PAUSED, manager.getState());
			manager.step();
			assertTrue(moved.await(10, TimeUnit.SECONDS), "A physics step updates the existing document mesh");
			assertNull(failure.get(), () -> String.valueOf(failure.get()));
			assertEquals(State.PAUSED, manager.getState());
			onFx(() -> {
				assertFalse(mesh.get().getTransforms().isEmpty());
				assertFalse(free.hasManipulator());
				assertTrue(fixed.getMesh().getTransforms().isEmpty());
				assertTrue(hidden.getMesh().getTransforms().isEmpty());
				manager.stop();
				assertTrue(mesh.get().getTransforms().isEmpty());
				assertEquals(20, free.getMinZ(), 0.000001);
			});
		} finally {
			onFx(manager::close);
			ScriptingEngine.setWorkspace(previousWorkspace);
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
}
