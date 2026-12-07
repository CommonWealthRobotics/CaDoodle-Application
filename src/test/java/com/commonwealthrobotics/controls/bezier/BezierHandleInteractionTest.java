package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.DepthTest;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.AnchorPane;
import javafx.scene.shape.MeshView;
import javafx.util.Duration;

class BezierHandleInteractionTest {
	@Test
	void planarMouseDragShowsSlicesThenCommitsOnceOnRelease() throws Exception {
		interaction("plane");
	}

	@Test
	void xMouseDragShowsSlicesThenCommitsOnceOnRelease() throws Exception {
		interaction("x");
	}

	@Test
	void yMouseDragShowsSlicesThenCommitsOnceOnRelease() throws Exception {
		interaction("y");
	}

	@Test
	void verticalMouseDragShowsSlicesThenCommitsOnceOnRelease() throws Exception {
		interaction("z");
	}

	private void interaction(String surface) throws Exception {
		new javafx.embed.swing.JFXPanel();
		AtomicReference<Fixture> reference = new AtomicReference<>();
		fx(() -> reference.set(new Fixture()));
		Fixture fixture = reference.get();
		CompletableFuture<Void> dragged = new CompletableFuture<>();
		fx(() -> {
			fixture.controller.setSelected(true);
			assertEquals(10, fixture.nodes.size());
			assertTrue(fixture.nodes.stream().allMatch(Node::isVisible));
			// Everything that draws the control skips the depth test, so the model
			// can never hide it; the same treatment the guide lines already used.
			assertTrue(fixture.nodes.stream().allMatch(node -> node.getDepthTest() == DepthTest.DISABLE));
			fixture.fire(surface, MouseEvent.MOUSE_PRESSED);
			// Manipulation deliberately ignores the first 200 ms of a press.
			PauseTransition threshold = new PauseTransition(Duration.millis(250));
			threshold.setOnFinished(event -> {
				try {
					fixture.fire(surface, MouseEvent.MOUSE_DRAGGED);
					assertTrue(fixture.controller.isDragging());
					assertEquals(11, fixture.nodes.size());
					verify(fixture.operation, never()).commitControlPoints(any(), any());
					assertFalse(fixture.commit.get().isPresent());
					fixture.fire(surface, MouseEvent.MOUSE_RELEASED);
					assertFalse(fixture.controller.isDragging());
					assertEquals(10, fixture.nodes.size());
					assertTrue(fixture.commit.get().isPresent());
					fixture.fire(surface, MouseEvent.MOUSE_RELEASED);
					dragged.complete(null);
				} catch (Throwable failure) {
					dragged.completeExceptionally(failure);
				}
			});
			threshold.play();
		});
		try {
			dragged.get(15, TimeUnit.SECONDS);
			fixture.commit.get().get().run();
			verify(fixture.operation, times(1)).commitControlPoints(any(), any());
			fx(() -> {
				fixture.controller.setSelected(false);
				assertTrue(fixture.nodes.stream().noneMatch(Node::isVisible));
			});
		} finally {
			fx(() -> fixture.controller.dispose());
			assertTrue(fixture.nodes.isEmpty());
		}
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static final class Fixture {
		final BezierLoftOperation operation = mock(BezierLoftOperation.class);
		final List<Node> nodes = new ArrayList<>();
		final AtomicReference<Optional<Runnable>> commit = new AtomicReference<>(Optional.empty());
		final BezierHandleController controller;

		Fixture() {
			BezierEditor editor = mock(BezierEditor.class);
			when(editor.getStartPoint()).thenReturn(new Vector3d(0, 0, 0));
			when(editor.getEndPoint()).thenReturn(new Vector3d(100, 0, 0));
			when(editor.getControlOne()).thenReturn(new Vector3d(10, 20, 30));
			when(editor.getControlTwo()).thenReturn(new Vector3d(80, 20, 30));
			when(operation.getEditor()).thenReturn(Optional.of(editor));
			when(operation.previewControlPoints(any(), any()))
					.thenReturn(Collections.singletonList(new Cube(1).toCSG()));
			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(project.get()).thenReturn(file);
			when(file.getWorkplane()).thenReturn(new TransformNR());
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(engine.getOverlayPane()).thenReturn(new AnchorPane());
			when(engine.screenToSceneMMscale(any())).thenReturn(1.0);
			// First call anchors the drag at the press point, later calls track the pointer.
			AtomicInteger projection = new AtomicInteger();
			when(engine.sceneToWorldFixedZ_WP(any(), anyDouble())).thenAnswer(invocation -> {
				int step = projection.getAndIncrement() * 10;
				return new Point3D(14 + step, 25 + step, 30 + step);
			});
			when(engine.sceneToWorldFixedXY_WP(any(), anyDouble(), anyDouble()))
					.thenAnswer(invocation -> 60.0 + projection.getAndIncrement() * 10);
			doAnswer(invocation -> {
				nodes.add((Node) invocation.getArguments()[0]);
				return null;
			}).when(engine).addUserNode(any());
			doAnswer(invocation -> {
				nodes.remove(invocation.getArguments()[0]);
				return null;
			}).when(engine).removeUserNode(any());
			controller = new BezierHandleController(operation, mock(SelectionSession.class), project, engine,
					mock(WorkplaneManager.class), action -> {
						assertFalse(commit.get().isPresent());
						commit.set(Optional.of(action));
					});
		}

		void fire(String surface, EventType<MouseEvent> type) {
			// Node order per handle is disc, X, Y, Z.
			MeshView mesh = (MeshView) nodes.get(index(surface));
			Event.fireEvent(mesh,
					new MouseEvent(type, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false, false, false, false,
							type != MouseEvent.MOUSE_RELEASED, false, false, false, false, false,
							new PickResult(mesh, Point3D.ZERO, 1)));
		}

		private static int index(String surface) {
			switch (surface) {
				case "plane" :
					return 0;
				case "x" :
					return 1;
				case "y" :
					return 2;
				case "z" :
					return 3;
				default :
					throw new IllegalArgumentException(surface);
			}
		}
	}
}
