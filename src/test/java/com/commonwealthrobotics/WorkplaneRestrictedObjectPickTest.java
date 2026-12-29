package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.scene.shape.MeshView;

class WorkplaneRestrictedObjectPickTest {
	@Test
	void snapshotsNamesAndRejectsOtherObjectsGroundAndDirectSelectionClicks() throws Exception {
		Fixture f = new Fixture();
		List<String> names = new ArrayList<>(Collections.singletonList("first"));
		fx(() -> {
			f.arm(names);
			names.clear();
			names.add("second");
			assertFalse(f.indicator.isVisible());
			for (Node node : Arrays.asList(f.second, f.ground, f.root)) {
				f.workplane.handle(event(node, MouseEvent.MOUSE_MOVED));
				f.workplane.handle(event(node, MouseEvent.MOUSE_DRAGGED));
				Event.fireEvent(node, event(node, MouseEvent.MOUSE_PRESSED));
				f.workplane.doClickEvent(event(node, MouseEvent.MOUSE_PRESSED));
			}
			f.workplane.handle(event(null, MouseEvent.MOUSE_MOVED));
			assertTrue(f.queued.isEmpty());
			assertTrue(f.workplane.isActive());
			assertFalse(f.indicator.isVisible());
			f.workplane.handle(event(f.first, MouseEvent.MOUSE_MOVED));
		});
		f.drain();
		fx(() -> {
			assertTrue(f.indicator.isVisible());
			assertEquals(11, f.workplane.getCurrentAbsolutePose().getX(), 0);
			f.workplane.handle(event(f.second, MouseEvent.MOUSE_DRAGGED));
			assertTrue(f.queued.isEmpty());
			Event.fireEvent(f.first, event(f.first, MouseEvent.MOUSE_PRESSED));
		});
		f.drain();
		fx(() -> {
			assertFalse(f.workplane.isActive());
			assertFalse(f.indicator.isVisible());
		});
		verify(f.selected).accept(eq("first"), any());
		verify(f.cancelled, never()).run();
		verify(f.file, never()).setWorkplane(any());
	}

	@Test
	void emptySourcesAndInvalidFacesNeverMoveOrComplete() throws Exception {
		Fixture f = new Fixture();
		fx(() -> {
			f.arm(Collections.emptyList());
			f.workplane.handle(event(f.first, MouseEvent.MOUSE_DRAGGED));
			Event.fireEvent(f.first, event(f.first, MouseEvent.MOUSE_PRESSED));
			assertTrue(f.queued.isEmpty());
			f.workplane.cancel();
			f.arm(Collections.singletonList("first"));
			MouseEvent invalid = new MouseEvent(MouseEvent.MOUSE_MOVED, 0, 0, 0, 0, MouseButton.NONE, 0, false, false,
					false, false, false, false, false, false, false, false,
					new PickResult(f.first, Point3D.ZERO, 1, -1, null));
			f.workplane.handle(invalid);
			assertTrue(f.queued.isEmpty());
			assertFalse(f.indicator.isVisible());
		});
	}

	@Test
	void cancelledWorkerAndQueuedFxHoverCannotMoveNextSession() throws Exception {
		for (boolean queueFx : new boolean[]{false, true}) {
			Fixture f = new Fixture();
			fx(() -> {
				f.arm(Collections.singletonList("first"));
				f.workplane.setCurrentAbsolutePose(new TransformNR(90, 0, 0));
				f.workplane.handle(event(f.first, MouseEvent.MOUSE_MOVED));
				if (queueFx) {
					Thread worker = new Thread(f.queued.remove());
					worker.start();
					try {
						worker.join();
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
						throw new AssertionError(e);
					}
				}
				f.workplane.cancel();
				f.arm(Collections.singletonList("second"));
			});
			if (!queueFx)
				f.drain();
			fx(() -> {
				assertEquals(90, f.workplane.getCurrentAbsolutePose().getX(), 0);
				assertEquals(90, f.workplane.getWorkplaneLocation().getTx(), 0);
				assertFalse(f.indicator.isVisible());
			});
			verify(f.cancelled).run();
		}
	}

	@Test
	void cancellationClearsRestrictionsAndOrdinaryActivationRestoresGroundPicking() throws Exception {
		Fixture f = new Fixture();
		fx(() -> {
			reset(f.engine, f.grid);
			when(f.engine.getRoot()).thenReturn(f.root);
			when(f.engine.getWorkplaneGroup()).thenReturn(f.grid);
			f.arm(Collections.singletonList("first"));
			verify(f.engine, never()).groundToPicking();
			verify(f.grid).setMouseTransparent(true);
			f.workplane.setClickOnGround(true);
			assertFalse(f.workplane.isClickOnGround());
			f.workplane.cancel();
			f.workplane.activate();
			verify(f.engine).groundToPicking();
			verify(f.grid).setMouseTransparent(false);
			f.workplane.setClickOnGround(true);
			assertTrue(f.workplane.isClickOnGround());
			f.workplane.handle(event(f.ground, MouseEvent.MOUSE_MOVED));
			assertEquals(1, f.queued.size());
			f.workplane.cancel();
			f.queued.clear();
			f.workplane.pickObjectContact(Color.BLUE, f.selected, f.cancelled);
			Event.fireEvent(f.second, event(f.second, MouseEvent.MOUSE_PRESSED));
		});
		f.drain();
		verify(f.selected).accept(eq("second"), any());
	}

	@Test
	void physicsCancelsRestrictedPickerWithoutRestoringItsMarkerOrPendingHover() throws Exception {
		Fixture f = new Fixture();
		org.mockito.ArgumentCaptor<Runnable> listener = org.mockito.ArgumentCaptor.forClass(Runnable.class);
		verify(f.session).addPhysicsModeListener(listener.capture());
		fx(() -> {
			f.arm(Collections.singletonList("first"));
			f.workplane.handle(event(f.first, MouseEvent.MOUSE_MOVED));
		});
		f.drain();
		fx(() -> {
			assertTrue(f.indicator.isVisible());
			f.workplane.handle(event(f.first, MouseEvent.MOUSE_MOVED));
			when(f.session.isPhysicsActive()).thenReturn(true);
			listener.getValue().run();
			f.workplane.cancel();
			assertFalse(f.workplane.isActive());
			when(f.session.isPhysicsActive()).thenReturn(false);
			listener.getValue().run();
			assertFalse(f.indicator.isVisible());
		});
		f.drain();
		verify(f.cancelled).run();
		verify(f.selected, never()).accept(any(), any());
		fx(() -> assertFalse(f.indicator.isVisible()));
	}

	private static final class Fixture {
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final SelectionSession session = mock(SelectionSession.class);
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final GridHolder grid = mock(GridHolder.class);
		final Group root = new Group();
		final MeshView first = new MeshView(), second = new MeshView(), ground = new MeshView();
		final MeshView indicator = new MeshView();
		final CSG indicatorShape = mock(CSG.class);
		final Queue<Runnable> queued = new ConcurrentLinkedQueue<>();
		final BiConsumer<String, TransformNR> selected = mock(BiConsumer.class);
		final Runnable cancelled = mock(Runnable.class);
		final WorkplaneManager workplane;

		Fixture() throws Exception {
			new javafx.embed.swing.JFXPanel();
			HashMap<CSG, MeshHolder> meshes = new HashMap<>();
			surface("first", first, meshes);
			surface("second", second, meshes);
			when(session.getMeshes()).thenReturn(meshes);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			when(file.getWorkplane()).thenReturn(new TransformNR(4, 5, 6));
			when(engine.getRoot()).thenReturn(root);
			when(engine.getWorkplaneGroup()).thenReturn(grid);
			when(engine.createTexturedWorkplane(anyDouble(), anyDouble())).thenReturn(mock(GridHolder.class));
			when(indicatorShape.newMesh()).thenReturn(indicator);
			when(indicatorShape.getColor()).thenReturn(Color.BLUE);
			workplane = new WorkplaneManager(project, engine, session);
			when(session.poseFromMeshClick(any())).thenReturn(new TransformNR(11, 12, 13));
			doAnswer(call -> {
				queued.add((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any());
			fx(() -> root.getChildren().addAll(first, second, ground));
		}

		void arm(List<String> names) {
			workplane.pickObjectContact(names, Collections.singletonList(indicatorShape), selected, cancelled);
		}

		void drain() throws Exception {
			assertFalse(queued.isEmpty());
			queued.remove().run();
			fx(() -> {
			});
		}
	}

	private static void surface(String name, MeshView display, HashMap<CSG, MeshHolder> meshes) throws Exception {
		CSG shape = mock(CSG.class);
		when(shape.getName()).thenReturn(name);
		when(shape.getTriangles()).thenReturn(new long[]{0, 1, 2});
		when(shape.getVertex_X(1)).thenReturn(100.0);
		when(shape.getVertex_Y(2)).thenReturn(100.0);
		when(shape.getVertex_Z(anyInt())).thenReturn(13.0);
		when(shape.getManipulator()).thenReturn(new javafx.scene.transform.Affine());
		display.setMesh(new javafx.scene.shape.TriangleMesh());
		MeshHolder holder = mock(MeshHolder.class);
		when(holder.getDisplay()).thenReturn(display);
		meshes.put(shape, holder);
	}

	private static MouseEvent event(Node node, EventType<MouseEvent> type) {
		return new MouseEvent(type, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false, false, false, false, true, false, false,
				false, false, false, new PickResult(node, new Point3D(11, 12, 13), 1, 0, null));
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
}
