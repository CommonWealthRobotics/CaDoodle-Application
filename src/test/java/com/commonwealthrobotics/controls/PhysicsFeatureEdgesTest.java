package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.controls.bezier.BezierHandleControllers;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.FeatureEdgeExtractor.Edge;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;

class PhysicsFeatureEdgesTest extends JavaFxTest {
	@Test
	void physicsIgnoresCameraSettingsAndExtractionRequestsButKeepsLiveLines() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.session.setPhysicsActive(true);
			for (int i = 0; i < 20; i++) {
				invoke(f.session, "requestCameraSettleUpdate");
				invoke(f.session, "refreshFeatureEdgeWidths");
				invoke(f.session, "rebuildFeatureEdges");
				f.session.refreshEdgeWidths();
				f.session.requestFeatureEdgeRebuildPublic();
				f.requestWidth();
			}
			assertTrue(f.tasks.isEmpty());
			verifyZeroInteractions(f.engine);
			assertSame(f.line, f.holder.edges.getChildren().get(0));
			f.pose.setTx(42);
			assertEquals(42, f.holder.edges.localToParent(0, 0).getX(), 0.001);
			assertSame(f.pose, f.holder.edges.getTransforms().get(0));
		});
	}

	@Test
	void queuedWidthSweepAndExtractionJobsCannotRunAfterStartOrAfterStop() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.requestWidth();
			invoke(f.session, "rebuildFeatureEdges");
			invoke(f.session, "refreshFeatureEdgeWidths");
			assertEquals(3, f.tasks.size());
			List<Runnable> stale = new ArrayList<>(f.tasks);
			f.session.setPhysicsActive(true);
			for (Runnable task : stale)
				task.run();
			f.session.setPhysicsActive(false);
			for (Runnable task : stale)
				task.run();
			verifyZeroInteractions(f.engine);
			assertSame(f.line, f.holder.edges.getChildren().get(0));
			PauseTransition timer = (PauseTransition) get(f.session, "edgeRebuildTimer");
			assertNotNull(timer);
			timer.stop();
		});
	}

	@Test
	void completionQueuedBeforePhysicsCannotReplaceLinesEvenAfterStop() throws Exception {
		Fixture[] fixture = new Fixture[1];
		onFx(() -> {
			Fixture f = new Fixture();
			fixture[0] = f;
			f.requestWidth();
			Thread worker = new Thread(f.tasks.remove(0));
			worker.start();
			worker.join();
			f.session.setPhysicsActive(true);
			f.session.setPhysicsActive(false);
			((PauseTransition) get(f.session, "cameraSettleTimer")).stop();
		});
		onFx(() -> {
			Fixture f = fixture[0];
			assertSame(f.line, f.holder.edges.getChildren().get(0));
			assertSame(f.pose, f.holder.edges.getTransforms().get(0));
		});
	}

	@Test
	void stoppingResumesWidthsUsingTheExistingGroupAndPhysicsTransform() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			CSG second = new Cube(2).toCSG();
			SelectionSession.MeshHolder secondHolder = f.session.new MeshHolder(new MeshView(), null,
					second.getBounds());
			secondHolder.visibleEdges = f.holder.visibleEdges;
			f.session.getMeshes().put(second, secondHolder);
			f.session.setPhysicsActive(true);
			invoke(f.session, "requestCameraSettleUpdate");
			f.session.setPhysicsActive(false);
			PauseTransition timer = (PauseTransition) get(f.session, "cameraSettleTimer");
			timer.stop();
			timer.getOnFinished().handle(new ActionEvent());
			assertEquals(1, f.tasks.size());
			f.tasks.remove(0).run();
			assertNotSame(f.line, f.holder.edges.getChildren().get(0));
			assertFalse(secondHolder.edges.getChildren().isEmpty());
			assertEquals(false, get(f.session, "edgeWidthRefreshPending"));
			assertSame(f.pose, f.holder.edges.getTransforms().get(0));
		});
	}

	@Test
	void physicsStopsExistingTimersAndDefersDisablingLinesUntilStop() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			invoke(f.session, "requestCameraSettleUpdate");
			f.session.requestFeatureEdgeRebuildPublic();
			PauseTransition camera = (PauseTransition) get(f.session, "cameraSettleTimer");
			PauseTransition feature = (PauseTransition) get(f.session, "edgeRebuildTimer");
			f.session.setPhysicsActive(true);
			assertEquals(javafx.animation.Animation.Status.STOPPED, camera.getStatus());
			assertEquals(javafx.animation.Animation.Status.STOPPED, feature.getStatus());
			camera.getOnFinished().handle(new ActionEvent());
			feature.getOnFinished().handle(new ActionEvent());
			assertTrue(f.tasks.isEmpty());
			ConfigurationDatabase.put("CaDoodle", "edges.enabled", "false");
			f.session.clearFeatureEdges();
			assertSame(f.line, f.holder.edges.getChildren().get(0));
			f.session.setPhysicsActive(false);
			assertTrue(f.holder.edges.getChildren().isEmpty());
			assertSame(f.pose, f.holder.edges.getTransforms().get(0));
		});
	}

	@Test
	void runningWidthBuildAbortsWhenPhysicsStartsDuringCameraRead() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			VirtualCameraMobileBase camera = f.engine.getVirtualcam();
			when(camera.getCamerFrame()).thenAnswer(invocation -> {
				f.session.setPhysicsActive(true);
				return new TransformNR();
			});
			f.requestWidth();
			f.tasks.remove(0).run();
			assertTrue(f.session.isPhysicsActive());
			assertSame(f.line, f.holder.edges.getChildren().get(0));
			assertSame(f.pose, f.holder.edges.getTransforms().get(0));
		});
	}

	private static class Fixture {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final CSG part = new Cube(1).toCSG();
		final SelectionSession.MeshHolder holder = session.new MeshHolder(new MeshView(), null, part.getBounds());
		final Node line = new MeshView();
		final Affine pose = new Affine();
		final List<Runnable> tasks = new ArrayList<>();

		Fixture() throws Exception {
			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(project.get()).thenReturn(file);
			when(file.isInitialized()).thenReturn(true);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(engine.getVirtualcam()).thenReturn(camera);
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(camera.getZoomDepth()).thenReturn(-500.0);
			set(session, "ap", project);
			set(session, "engine", engine);
			set(session, "selected", new LinkedHashSet<CSG>());
			set(session, "meshes", new HashMap<CSG, SelectionSession.MeshHolder>());
			set(session, "editingControlsVisibility", new EditingControlsVisibility());
			set(session, "physicsObjectVisibility", new PhysicsObjectVisibility());
			set(session, "physicsModeListeners", new ArrayList<Runnable>());
			set(session, "bezierHandleControllers", new BezierHandleControllers());
			holder.visibleEdges = Collections.singletonList(new Edge(new Vector3d(0, 0, 0), new Vector3d(10, 0, 0)));
			holder.edges.getChildren().add(line);
			holder.setPhysicsTransform(pose);
			session.getMeshes().put(part, holder);
			doAnswer(invocation -> {
				tasks.add((Runnable) invocation.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
		}

		void requestWidth() throws Exception {
			Method method = SelectionSession.class.getDeclaredMethod("requestEdgeWidthRebuild", CSG.class,
					SelectionSession.MeshHolder.class);
			method.setAccessible(true);
			method.invoke(session, part, holder);
		}
	}

	private static void invoke(SelectionSession session, String name) throws Exception {
		Method method = SelectionSession.class.getDeclaredMethod(name);
		method.setAccessible(true);
		method.invoke(session);
	}

	private static Object get(Object target, String name) throws Exception {
		Field field = SelectionSession.class.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}

	private static void set(Object target, String name, Object value) throws Exception {
		Field field = SelectionSession.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			Object enabled = ConfigurationDatabase.get("CaDoodle", "edges.enabled", "true");
			try {
				ConfigurationDatabase.put("CaDoodle", "edges.enabled", "true");
				action.run();
			} finally {
				ConfigurationDatabase.put("CaDoodle", "edges.enabled", enabled);
			}
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
}
