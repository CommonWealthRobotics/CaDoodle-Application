package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Optional;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import eu.mihosoft.vrl.v3d.CSG;
import javafx.geometry.Point3D;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;

class WorkplaneObjectPickTest {
	@Test
	void onlyDisplayedObjectFacesResolveToNames() throws Exception {
		WorkplaneManager workplane = mock(WorkplaneManager.class);
		SelectionSession session = mock(SelectionSession.class);
		Field field = WorkplaneManager.class.getDeclaredField("session");
		field.setAccessible(true);
		field.set(workplane, session);
		HashMap<CSG, MeshHolder> meshes = new HashMap<>();
		when(session.getMeshes()).thenReturn(meshes);
		CSG object = mock(CSG.class);
		when(object.getName()).thenReturn("shape");
		MeshView display = new MeshView();
		MeshHolder holder = mock(MeshHolder.class);
		when(holder.getDisplay()).thenReturn(display);
		meshes.put(object, holder);
		when(workplane.objectNameAt(any())).thenCallRealMethod();
		assertEquals(Optional.of("shape"), workplane.objectNameAt(new PickResult(display, Point3D.ZERO, 1, 0, null)));
		assertFalse(workplane.objectNameAt(new PickResult(display, Point3D.ZERO, 1, -1, null)).isPresent());
		assertFalse(workplane.objectNameAt(new PickResult(new MeshView(), Point3D.ZERO, 1, 0, null)).isPresent());
		assertFalse(workplane.objectNameAt(new PickResult(null, Point3D.ZERO, 1, 0, null)).isPresent());
	}

	@Test
	void invalidContactDoesNotCompletePickerAndValidClickUsesClickPose() throws Exception {
		WorkplaneManager workplane = mock(WorkplaneManager.class);
		BiConsumer<String, TransformNR> callback = mock(BiConsumer.class);
		Field field = WorkplaneManager.class.getDeclaredField("objectPick");
		field.setAccessible(true);
		field.set(workplane, Optional.of(callback));
		doCallRealMethod().when(workplane).doClickEvent(any());
		MouseEvent event = new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false, false,
				false, false, true, false, false, false, false, false, null);
		when(workplane.objectNameAt(any())).thenReturn(Optional.empty());
		workplane.doClickEvent(event);
		verify(workplane, never()).cancel();
		verify(workplane, never()).pickInteractionToPose(any());
		when(workplane.objectNameAt(any())).thenReturn(Optional.of("shape"));
		TransformNR contact = new TransformNR(11, 22, 33);
		when(workplane.pickInteractionToPose(event)).thenReturn(contact);
		workplane.doClickEvent(event);
		contact.setX(99);
		Field selected = WorkplaneManager.class.getDeclaredField("onSelectEvent");
		selected.setAccessible(true);
		((Runnable) selected.get(workplane)).run();
		org.mockito.ArgumentCaptor<TransformNR> pose = org.mockito.ArgumentCaptor.forClass(TransformNR.class);
		verify(callback).accept(eq("shape"), pose.capture());
		assertEquals(11, pose.getValue().getX());
		verify(workplane).cancel();
		assertTrue(event.isConsumed());
	}

	@Test
	void teardownCompletesBeforeSecondPickerReactivatesAndCancelDropsItsCallback() throws Exception {
		new javafx.embed.swing.JFXPanel();
		java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<>(() -> {
			ActiveProject project = mock(ActiveProject.class);
			SelectionSession session = mock(SelectionSession.class);
			when(session.getMeshes()).thenReturn(new HashMap<>());
			com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine engine = mock(
					com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.class);
			com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder ground = mock(
					com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder.class);
			com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder indicator = mock(
					com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder.class);
			when(engine.getWorkplaneGroup()).thenReturn(ground);
			when(engine.createTexturedWorkplane(anyDouble(), anyDouble())).thenReturn(indicator);
			WorkplaneManager workplane = spy(new WorkplaneManager(project, engine, session));
			doReturn(Optional.of("shape")).when(workplane).objectNameAt(any());
			doReturn(new TransformNR(1, 2, 3)).when(workplane).pickInteractionToPose(any());
			BiConsumer<String, TransformNR> second = mock(BiConsumer.class);
			Runnable cancelled = mock(Runnable.class);
			workplane.pickObjectContact(javafx.scene.paint.Color.TURQUOISE,
					(name, pose) -> workplane.pickObjectContact(javafx.scene.paint.Color.DARKORANGE, second, cancelled),
					() -> fail("Successful contact was cancelled"));
			MouseEvent event = new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false,
					false, false, false, true, false, false, false, false, false, null);
			workplane.doClickEvent(event);
			assertTrue(workplane.isActive());
			Field meshes = WorkplaneManager.class.getDeclaredField("indicatorMeshs");
			meshes.setAccessible(true);
			for (MeshView mesh : (java.util.List<MeshView>) meshes.get(workplane))
				assertTrue(mesh.isVisible());
			workplane.cancel();
			assertFalse(workplane.isActive());
			verify(cancelled).run();
			verify(second, never()).accept(any(), any());
			return null;
		});
		javafx.application.Platform.runLater(task);
		task.get(30, java.util.concurrent.TimeUnit.SECONDS);
	}

}
