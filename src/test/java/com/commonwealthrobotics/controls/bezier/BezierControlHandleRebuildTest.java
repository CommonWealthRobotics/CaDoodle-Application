package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.SceneStyleConfig;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.scene.shape.Mesh;

class BezierControlHandleRebuildTest {
	private final Queue<Runnable> jobs = new ArrayDeque<>();
	private BezierControlHandle handle;
	private BowlerStudio3dEngine engine;
	private Mesh initial;

	@BeforeAll
	static void startFx() {
		new javafx.embed.swing.JFXPanel();
	}

	@BeforeEach
	void createHandle() throws Exception {
		engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(camera.getCamerFrame()).thenReturn(new TransformNR());
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(project.get()).thenReturn(file);
		when(file.getWorkplane()).thenReturn(new TransformNR());
		fx(() -> {
			handle = new BezierControlHandle(project, engine, point -> {
			}, () -> {
			}, jobs::add);
			initial = handle.meshes().get(3).getMesh();
		});
	}

	@AfterEach
	void disposeHandle() throws Exception {
		fx(() -> handle.dispose());
	}

	@Test
	void coalescesChangesAndDiscardsOutdatedGeometry() throws Exception {
		update(2);
		update(3);
		update(4);
		assertEquals(1, jobs.size());
		jobs.remove().run();
		fx(() -> assertSame(initial, handle.meshes().get(3).getMesh()));
		assertEquals(1, jobs.size());
		jobs.remove().run();
		fx(() -> assertNotSame(initial, handle.meshes().get(3).getMesh()));
		assertTrue(jobs.isEmpty());
		update(4);
		assertTrue(jobs.isEmpty());
	}

	@Test
	void returningToBuiltSizeDiscardsPendingRebuildWithoutAnotherJob() throws Exception {
		update(2);
		update(1 / SceneStyleConfig.getDouble("handle.scale", 0.75));
		jobs.remove().run();
		fx(() -> assertSame(initial, handle.meshes().get(3).getMesh()));
		assertTrue(jobs.isEmpty());
	}

	@Test
	void disposalBeforeWorkerStartsPreventsApplyingGeometry() throws Exception {
		update(2);
		fx(() -> handle.dispose());
		jobs.remove().run();
		fx(() -> assertSame(initial, handle.meshes().get(3).getMesh()));
		update(3);
		assertTrue(jobs.isEmpty());
	}

	@Test
	void disposalAfterBuildBeforeApplyPreventsApplyingGeometry() throws Exception {
		update(2);
		Runnable job = jobs.remove();
		fx(() -> {
			Thread worker = new Thread(job);
			worker.start();
			try {
				worker.join();
			} catch (InterruptedException failure) {
				Thread.currentThread().interrupt();
				throw new AssertionError(failure);
			}
			handle.dispose();
		});
		fx(() -> assertSame(initial, handle.meshes().get(3).getMesh()));
		assertTrue(jobs.isEmpty());
	}

	private void update(double zoom) throws Exception {
		when(engine.screenToSceneMMscale(any())).thenReturn(zoom);
		fx(() -> handle.update(new Vector3d(0, 0, 0), true));
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
