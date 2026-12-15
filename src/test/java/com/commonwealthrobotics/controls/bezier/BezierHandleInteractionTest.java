package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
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

	@Test
	void previewWorkCoalescesToTheLatestSnapshotForEitherHandle() throws Exception {
		for (int handle = 0; handle < 2; handle++) {
			final int index = handle;
			Fixture fixture = selectedFixture();
			try {
				beginDrag(fixture, index);
				fx(() -> {
					for (int move = 0; move < 8; move++)
						fixture.fire(index, "plane", MouseEvent.MOUSE_DRAGGED);
					assertEquals(1, fixture.work.size());
				});
				verify(fixture.operation, never()).previewControlPoints(any(), any());
				fixture.runNext();
				fx(() -> {
					// A completed slice remains useful while the latest snapshot is queued;
					assertEquals(11, fixture.nodes.size());
					assertEquals(1, fixture.work.size());
				});
				fixture.runNext();
				assertTrue(fixture.work.isEmpty());
				org.mockito.ArgumentCaptor<Vector3d> first = org.mockito.ArgumentCaptor.forClass(Vector3d.class);
				org.mockito.ArgumentCaptor<Vector3d> second = org.mockito.ArgumentCaptor.forClass(Vector3d.class);
				verify(fixture.operation, times(2)).previewControlPoints(first.capture(), second.capture());
				List<Vector3d> moved = index == 0 ? first.getAllValues() : second.getAllValues();
				List<Vector3d> unchanged = index == 0 ? second.getAllValues() : first.getAllValues();
				assertTrue(moved.get(1).x > moved.get(0).x);
				assertTrue(moved.get(1).y > moved.get(0).y);
				for (Vector3d point : unchanged)
					assertPoint(index == 0 ? new Vector3d(80, 20, 30) : new Vector3d(10, 20, 30), point);
				fx(() -> {
					assertEquals(11, fixture.nodes.size());
					fixture.fire(index, "plane", MouseEvent.MOUSE_RELEASED);
				});
				fixture.commit.get().get().run();
				org.mockito.ArgumentCaptor<Vector3d> committedFirst = org.mockito.ArgumentCaptor
						.forClass(Vector3d.class);
				org.mockito.ArgumentCaptor<Vector3d> committedSecond = org.mockito.ArgumentCaptor
						.forClass(Vector3d.class);
				verify(fixture.operation).commitControlPoints(committedFirst.capture(), committedSecond.capture());
				assertPoint(first.getValue(), committedFirst.getValue());
				assertPoint(second.getValue(), committedSecond.getValue());
			} finally {
				fx(() -> fixture.controller.dispose());
			}
		}
	}

	@Test
	void previewCompletionAfterReleaseCannotRestoreSlicesOrQueueMoreWork() throws Exception {
		for (int handle = 0; handle < 2; handle++) {
			final int index = handle;
			Fixture fixture = selectedFixture();
			try {
				beginDrag(fixture, index);
				fx(() -> {
					fixture.fire(index, "plane", MouseEvent.MOUSE_DRAGGED);
					fixture.fire(index, "plane", MouseEvent.MOUSE_RELEASED);
					assertFalse(fixture.controller.isDragging());
					assertEquals(10, fixture.nodes.size());
					fixture.assertVisibility(false, false, false);
				});
				fixture.runNext();
				assertTrue(fixture.work.isEmpty());
				fx(() -> {
					assertEquals(10, fixture.nodes.size());
					fixture.assertVisibility(false, false, false);
				});
				fixture.commit.get().get().run();
				verify(fixture.operation).commitControlPoints(any(), any());
				fx(() -> {
					fixture.controller.refresh();
					fixture.assertVisibility(true, true, true);
				});
			} finally {
				fx(() -> fixture.controller.dispose());
			}
		}
	}

	@Test
	void returningToOriginRestoresOutputsWithoutCommittingEitherHandle() throws Exception {
		for (int handle = 0; handle < 2; handle++) {
			final int index = handle;
			Fixture fixture = selectedFixture();
			try {
				beginDrag(fixture, index);
				fx(() -> {
					fixture.projection.set(0);
					fixture.fire(index, "plane", MouseEvent.MOUSE_DRAGGED);
					fixture.fire(index, "plane", MouseEvent.MOUSE_RELEASED);
					assertFalse(fixture.controller.isDragging());
					fixture.assertVisibility(true, true, true);
				});
				fixture.runNext();
				assertTrue(fixture.work.isEmpty());
				fx(() -> {
					assertEquals(10, fixture.nodes.size());
					fixture.assertVisibility(true, true, true);
				});
				assertFalse(fixture.commit.get().isPresent());
				verify(fixture.operation, never()).commitControlPoints(any(), any());
			} finally {
				fx(() -> fixture.controller.dispose());
			}
		}
	}

	@Test
	void cancellationRestoresOutputVisibilityAndIgnoresPendingPreview() throws Exception {
		cancelPreview(false);
	}

	@Test
	void deselectionRestoresOutputVisibilityAndIgnoresPendingPreview() throws Exception {
		cancelPreview(true);
	}

	private void cancelPreview(boolean deselect) throws Exception {
		for (int handle = 0; handle < 2; handle++) {
			final int index = handle;
			Fixture fixture = selectedFixture();
			try {
				// Preserve a pre-hidden halo as well as visible output nodes;
				fx(() -> fixture.outputHalo.setVisible(false));
				beginDrag(fixture, index);
				fixture.runNext();
				fx(() -> {
					assertEquals(11, fixture.nodes.size());
					fixture.fire(index, "plane", MouseEvent.MOUSE_DRAGGED);
					fixture.fire(index, "plane", MouseEvent.MOUSE_DRAGGED);
					fixture.assertVisibility(false, false, false);
					if (deselect)
						fixture.controller.setSelected(false);
					else
						fixture.controller.cancelDrag();
					assertFalse(fixture.controller.isDragging());
					assertEquals(10, fixture.nodes.size());
					fixture.assertVisibility(true, false, true);
				});
				fixture.runNext();
				assertTrue(fixture.work.isEmpty());
				fx(() -> {
					assertEquals(10, fixture.nodes.size());
					fixture.assertVisibility(true, false, true);
					if (deselect)
						assertTrue(fixture.nodes.stream().noneMatch(Node::isVisible));
					fixture.fire(index, "plane", MouseEvent.MOUSE_RELEASED);
				});
				assertFalse(fixture.commit.get().isPresent());
				verify(fixture.operation, never()).commitControlPoints(any(), any());
			} finally {
				fx(() -> fixture.controller.dispose());
			}
		}
	}

	private static void assertPoint(Vector3d expected, Vector3d actual) {
		assertEquals(expected.x, actual.x, 1e-9);
		assertEquals(expected.y, actual.y, 1e-9);
		assertEquals(expected.z, actual.z, 1e-9);
	}

	private static Fixture selectedFixture() throws Exception {
		new javafx.embed.swing.JFXPanel();
		AtomicReference<Fixture> reference = new AtomicReference<>();
		fx(() -> {
			Fixture fixture = new Fixture();
			fixture.controller.setSelected(true);
			reference.set(fixture);
		});
		Fixture fixture = reference.get();
		// Finish scale-dependent arrow rebuilds before observing preview work;
		fixture.drain();
		return fixture;
	}

	private static void beginDrag(Fixture fixture, int handle) throws Exception {
		CompletableFuture<Void> dragged = new CompletableFuture<>();
		fx(() -> {
			fixture.fire(handle, "plane", MouseEvent.MOUSE_PRESSED);
			PauseTransition threshold = new PauseTransition(Duration.millis(250));
			threshold.setOnFinished(event -> {
				try {
					fixture.fire(handle, "plane", MouseEvent.MOUSE_DRAGGED);
					assertTrue(fixture.controller.isDragging());
					fixture.assertVisibility(false, false, false);
					dragged.complete(null);
				} catch (Throwable failure) {
					dragged.completeExceptionally(failure);
				}
			});
			threshold.play();
		});
		dragged.get(15, TimeUnit.SECONDS);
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
					assertEquals(10, fixture.nodes.size());
					assertFalse(fixture.output.isVisible());
					assertTrue(fixture.input.isVisible());
					verify(fixture.operation, never()).previewControlPoints(any(), any());
					verify(fixture.operation, never()).commitControlPoints(any(), any());
					assertFalse(fixture.commit.get().isPresent());
					dragged.complete(null);
				} catch (Throwable failure) {
					dragged.completeExceptionally(failure);
				}
			});
			threshold.play();
		});
		try {
			dragged.get(15, TimeUnit.SECONDS);
			fixture.drain();
			fx(() -> {
				assertEquals(11, fixture.nodes.size());
				fixture.fire(surface, MouseEvent.MOUSE_RELEASED);
				assertFalse(fixture.controller.isDragging());
				assertEquals(10, fixture.nodes.size());
				assertFalse(fixture.output.isVisible());
				assertTrue(fixture.commit.get().isPresent());
				fixture.fire(surface, MouseEvent.MOUSE_RELEASED);
			});
			fixture.commit.get().get().run();
			verify(fixture.operation, times(1)).commitControlPoints(any(), any());
			fx(() -> {
				fixture.controller.refresh();
				assertTrue(fixture.output.isVisible());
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
		final ConcurrentLinkedQueue<Runnable> work = new ConcurrentLinkedQueue<>();
		final AtomicInteger projection = new AtomicInteger();
		final MeshView output = new MeshView();
		final MeshView input = new MeshView();
		final MeshView outputHalo = new MeshView();
		final MeshView inputHalo = new MeshView();
		final javafx.scene.Group outputEdges;
		final javafx.scene.Group inputEdges;

		void assertVisibility(boolean display, boolean halo, boolean edges) {
			assertEquals(display, output.isVisible());
			assertEquals(halo, outputHalo.isVisible());
			assertEquals(edges, outputEdges.isVisible());
			assertTrue(input.isVisible());
			assertTrue(inputHalo.isVisible());
			assertTrue(inputEdges.isVisible());
		}

		void runNext() throws Exception {
			assertFalse(Platform.isFxApplicationThread());
			Runnable job = work.poll();
			assertNotNull(job);
			job.run();
			fx(() -> {
			});
		}

		void drain() throws Exception {
			Runnable job;
			while ((job = work.poll()) != null) {
				job.run();
				fx(() -> {
				});
			}
		}

		Fixture() {
			BezierEditor editor = mock(BezierEditor.class);
			when(editor.getStartPoint()).thenReturn(new Vector3d(0, 0, 0));
			when(editor.getEndPoint()).thenReturn(new Vector3d(100, 0, 0));
			when(editor.getControlOne()).thenReturn(new Vector3d(10, 20, 30));
			when(editor.getControlTwo()).thenReturn(new Vector3d(80, 20, 30));
			when(operation.getEditor()).thenReturn(Optional.of(editor));
			when(operation.previewControlPoints(any(), any())).thenAnswer(invocation -> {
				assertFalse(Platform.isFxApplicationThread());
				return Collections.singletonList(new Cube(1).toCSG());
			});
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
			when(engine.sceneToWorldFixedZ_WP(any(), anyDouble())).thenAnswer(invocation -> {
				int step = projection.getAndIncrement() * 10;
				return new Point3D(14 + step, 25 + step, 30 + step);
			});
			when(engine.sceneToWorldFixedXY_WP(any(), anyDouble(), anyDouble()))
					.thenAnswer(invocation -> 60.0 + projection.getAndIncrement() * 10);
			doAnswer(invocation -> {
				assertTrue(Platform.isFxApplicationThread());
				Node node = (Node) invocation.getArguments()[0];
				if (node instanceof MeshView)
					((MeshView) node).meshProperty()
							.addListener((observable, before, after) -> assertTrue(Platform.isFxApplicationThread()));
				nodes.add(node);
				return null;
			}).when(engine).addUserNode(any());
			doAnswer(invocation -> {
				assertTrue(Platform.isFxApplicationThread());
				nodes.remove(invocation.getArguments()[0]);
				return null;
			}).when(engine).removeUserNode(any());
			SelectionSession session = mock(SelectionSession.class);
			doAnswer(invocation -> {
				work.add((Runnable) invocation.getArguments()[0]);
				return null;
			}).when(session).submit(any());
			HashMap<CSG, MeshHolder> meshes = new HashMap<>();
			MeshHolder outputHolder = session.new MeshHolder(output, outputHalo, new Cube(1).toCSG().getBounds());
			MeshHolder inputHolder = session.new MeshHolder(input, inputHalo, new Cube(1).toCSG().getBounds());
			outputEdges = outputHolder.edges;
			inputEdges = inputHolder.edges;
			meshes.put(new Cube(1).toCSG().setName("loft-output"), outputHolder);
			meshes.put(new Cube(1).toCSG().setName("input"), inputHolder);
			when(session.getMeshes()).thenReturn(meshes);
			when(operation.getNamesAddedInThisOperation())
					.thenReturn(new ArrayList<>(Collections.singletonList("loft-output")));
			controller = new BezierHandleController(operation, session, project, engine, mock(WorkplaneManager.class),
					action -> {
						assertFalse(commit.get().isPresent());
						commit.set(Optional.of(action));
					});
		}

		void fire(String surface, EventType<MouseEvent> type) {
			fire(0, surface, type);
		}

		void fire(int handle, String surface, EventType<MouseEvent> type) {
			// Node order per handle is disc, X, Y, Z;
			MeshView mesh = (MeshView) nodes.get(handle * 4 + index(surface));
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
