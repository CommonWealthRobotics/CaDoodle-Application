package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.controls.bezier.BezierLoftPicking;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.scene.shape.MeshView;

class BezierLoftDispatchTest {
	@Test
	void rootCapturePreventsDragAndEachQueuedContactNeedsItsOwnPress() throws Exception {
		Fixture f = new Fixture();
		fx(() -> {
			f.picking.start(f.project, f.session, f.workplane);
			f.fire(f.first, MouseButton.SECONDARY);
			f.fire(new MeshView(), MouseButton.PRIMARY);
			assertTrue(f.queued.isEmpty());
			f.leafPresses.set(0);
			f.fire(f.first, MouseButton.PRIMARY);
			f.fire(f.second, MouseButton.PRIMARY);
			assertEquals(1, f.queued.size());
			assertEquals(0, f.leafPresses.get());
			verify(f.session, never()).poseFromMeshClick(any());
		});
		f.drainOne();
		fx(() -> {
			assertTrue(f.workplane.isActive());
			Event.fireEvent(f.first, event(f.first, MouseButton.PRIMARY, MouseEvent.MOUSE_RELEASED));
			Event.fireEvent(f.first, event(f.first, MouseButton.PRIMARY, MouseEvent.MOUSE_CLICKED));
			assertTrue(f.queued.isEmpty());
			verify(f.session, never()).addOp(any());
			f.fire(f.second, MouseButton.PRIMARY);
			assertEquals(0, f.leafPresses.get());
		});
		f.drainOne();
		fx(() -> {
			assertFalse(f.workplane.isActive());
			assertEquals(1, f.queued.size());
			f.fire(f.first, MouseButton.PRIMARY);
			assertEquals(1, f.leafPresses.get());
			Event.fireEvent(f.first, event(f.first, MouseButton.PRIMARY, MouseEvent.MOUSE_DRAGGED));
			assertEquals(1, f.leafDrags.get());
		});
		f.drainOne();
		ArgumentCaptor<BezierLoftOperation> captured = ArgumentCaptor.forClass(BezierLoftOperation.class);
		verify(f.session).addOp(captured.capture());
		assertEquals("first", captured.getValue().getObject1());
		assertEquals("second", captured.getValue().getObject2());
		assertEquals(1, captured.getValue().getContact1().getX());
		assertEquals(6, captured.getValue().getContact2().getZ());
	}

	@Test
	void cancelAndRearmRejectStaleCompletionWithoutUnlockingNewPendingPress() throws Exception {
		Fixture f = new Fixture();
		BiConsumer<String, TransformNR> old = mock(BiConsumer.class), current = mock(BiConsumer.class);
		Runnable cancelled = mock(Runnable.class);
		fx(() -> {
			f.workplane.pickObjectContact(Color.BLUE, old, cancelled);
			f.fire(f.first, MouseButton.PRIMARY);
			f.workplane.cancel();
			f.fire(f.first, MouseButton.PRIMARY);
			assertEquals(1, f.leafPresses.get());
			f.workplane.pickObjectContact(Color.RED, current, () -> {
			});
			f.fire(f.second, MouseButton.PRIMARY);
		});
		f.drainOne();
		fx(() -> {
			f.fire(f.first, MouseButton.PRIMARY);
			assertEquals(1, f.queued.size());
			assertTrue(f.workplane.isActive());
		});
		f.drainOne();
		verify(old, never()).accept(any(), any());
		verify(cancelled).run();
		verify(current).accept(eq("second"), any());
	}

	@Test
	void failedBackgroundCalculationReleasesPendingPress() throws Exception {
		Fixture f = new Fixture();
		BiConsumer<String, TransformNR> selected = mock(BiConsumer.class);
		doThrow(new IllegalStateException("test failure")).doReturn(new TransformNR(7, 8, 9)).when(f.session)
				.poseFromMeshClick(any());
		fx(() -> {
			f.workplane.pickObjectContact(Color.BLUE, selected, () -> {
			});
			f.fire(f.first, MouseButton.PRIMARY);
		});
		f.drainOne();
		fx(() -> f.fire(f.second, MouseButton.PRIMARY));
		f.drainOne();
		verify(selected).accept(eq("second"), any());
	}

	private static final class Fixture {
		final ActiveProject project = mock(ActiveProject.class);
		final SelectionSession session = mock(SelectionSession.class);
		final Queue<Runnable> queued = new ConcurrentLinkedQueue<>();
		final AtomicInteger leafPresses = new AtomicInteger(), leafDrags = new AtomicInteger();
		final BezierLoftPicking picking = new BezierLoftPicking();
		final Group root = new Group();
		final MeshView first, second;
		final WorkplaneManager workplane;

		Fixture() throws Exception {
			new javafx.embed.swing.JFXPanel();
			HashMap<CSG, MeshHolder> meshes = new HashMap<>();
			when(session.getMeshes()).thenReturn(meshes);
			first = surface("first", meshes);
			second = surface("second", meshes);
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			when(file.getWorkplane()).thenReturn(new TransformNR());
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			when(engine.getRoot()).thenReturn(root);
			when(engine.getWorkplaneGroup()).thenReturn(mock(GridHolder.class));
			when(engine.createTexturedWorkplane(anyDouble(), anyDouble())).thenReturn(mock(GridHolder.class));
			workplane = new WorkplaneManager(project, engine, session);
			when(session.poseFromMeshClick(any())).thenAnswer(call -> {
				assertFalse(Platform.isFxApplicationThread(), "Contact calculation belongs on session worker");
				Point3D p = ((MouseEvent) call.getArguments()[0]).getPickResult().getIntersectedPoint();
				return new TransformNR(p.getX(), p.getY(), p.getZ());
			});
			doAnswer(call -> {
				queued.add((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any());
			when(session.addOp(any())).thenReturn(new Thread());
			fx(() -> {
				root.getChildren().addAll(first, second);
				for (MeshView mesh : new MeshView[]{first, second}) {
					mesh.addEventFilter(MouseEvent.ANY, e -> {
						if (e.getEventType() == MouseEvent.MOUSE_PRESSED) {
							leafPresses.incrementAndGet();
							e.consume();
						}
						if (e.getEventType() == MouseEvent.MOUSE_DRAGGED)
							leafDrags.incrementAndGet();
					});
					mesh.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> fail("Consumed press reached leaf handler"));
				}
			});
		}

		void fire(MeshView mesh, MouseButton button) {
			if (mesh.getParent() == null)
				root.getChildren().add(mesh);
			Event.fireEvent(mesh, event(mesh, button, MouseEvent.MOUSE_PRESSED));
		}

		void drainOne() throws Exception {
			Runnable task = queued.poll();
			assertNotNull(task);
			task.run();
			fx(() -> {
			});
		}
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static MeshView surface(String name, HashMap<CSG, MeshHolder> meshes) {
		CSG csg = mock(CSG.class);
		when(csg.getName()).thenReturn(name);
		MeshView display = new MeshView();
		display.setId(name);
		MeshHolder holder = mock(MeshHolder.class);
		when(holder.getDisplay()).thenReturn(display);
		meshes.put(csg, holder);
		return display;
	}

	private static MouseEvent event(MeshView mesh, MouseButton button, javafx.event.EventType<MouseEvent> type) {
		Point3D point = "first".equals(mesh.getId()) ? new Point3D(1, 2, 3) : new Point3D(4, 5, 6);
		return new MouseEvent(type, 0, 0, 0, 0, button, 1, false, false, false, false, button == MouseButton.PRIMARY,
				false, false, false, false, false, new PickResult(mesh, point, 1, 0, null));
	}
}
