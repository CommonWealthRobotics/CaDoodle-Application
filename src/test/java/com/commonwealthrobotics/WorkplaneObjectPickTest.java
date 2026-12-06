package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import eu.mihosoft.vrl.v3d.CSG;
import javafx.geometry.Point3D;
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

}
