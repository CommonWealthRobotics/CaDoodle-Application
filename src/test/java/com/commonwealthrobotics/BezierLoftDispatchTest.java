package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.controls.BezierLoftPicking;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.event.Event;
import javafx.geometry.Point3D;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;

class BezierLoftDispatchTest {
	@Test
	void twoDispatchedSurfaceClicksCaptureDifferentObjectsAndSubmitOnce() throws Exception {
		checkTwoContacts(false);
	}

	@Test
	void meshListenerRefreshCannotReuseFirstPressForSecondContact() throws Exception {
		checkTwoContacts(true);
	}

	private void checkTwoContacts(boolean refreshedListener) throws Exception {
		new javafx.embed.swing.JFXPanel();
		FutureTask<Void> task = new FutureTask<>(() -> {
			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			SelectionSession session = mock(SelectionSession.class);
			HashMap<CSG, MeshHolder> meshes = new HashMap<>();
			when(session.getMeshes()).thenReturn(meshes);
			MeshView first = surface("first", meshes), second = surface("second", meshes);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			when(engine.getWorkplaneGroup()).thenReturn(mock(GridHolder.class));
			when(engine.createTexturedWorkplane(anyDouble(), anyDouble())).thenReturn(mock(GridHolder.class));
			WorkplaneManager workplane = spy(new WorkplaneManager(project, engine, session));
			doAnswer(call -> {
				Point3D point = ((MouseEvent) call.getArguments()[0]).getPickResult().getIntersectedPoint();
				return new TransformNR(point.getX(), point.getY(), point.getZ());
			}).when(workplane).pickInteractionToPose(any());
			List<Runnable> queued = new ArrayList<>();
			doAnswer(call -> {
				queued.add((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any());
			when(session.addOp(any())).thenReturn(new Thread());
			BezierLoftPicking picking = new BezierLoftPicking();
			picking.start(project, session, workplane);
			if (refreshedListener) {
				first.addEventFilter(MouseEvent.ANY, event -> {
				});
				second.addEventFilter(MouseEvent.ANY, event -> {
				});
			}
			Event.fireEvent(first, press(first, new Point3D(1, 2, 3)));
			assertTrue(workplane.isActive(), "First click must leave the second picker active");
			assertTrue(queued.isEmpty(), "First click must only capture the first contact");
			Event.fireEvent(second, press(second, new Point3D(4, 5, 6)));
			assertFalse(workplane.isActive());
			assertEquals(1, queued.size());
			queued.get(0).run();
			ArgumentCaptor<BezierLoftOperation> captured = ArgumentCaptor.forClass(BezierLoftOperation.class);
			verify(session).addOp(captured.capture());
			assertEquals("first", captured.getValue().getObject1());
			assertEquals("second", captured.getValue().getObject2());
			assertEquals(1, captured.getValue().getContact1().getX());
			assertEquals(6, captured.getValue().getContact2().getZ());
			return null;
		});
		javafx.application.Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static MeshView surface(String name, HashMap<CSG, MeshHolder> meshes) {
		CSG csg = mock(CSG.class);
		when(csg.getName()).thenReturn(name);
		MeshView display = new MeshView();
		MeshHolder holder = mock(MeshHolder.class);
		when(holder.getDisplay()).thenReturn(display);
		meshes.put(csg, holder);
		return display;
	}

	private static MouseEvent press(MeshView mesh, Point3D point) {
		return new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false, false, false, false,
				true, false, false, false, false, false, new PickResult(mesh, point, 1, 0, null));
	}
}
