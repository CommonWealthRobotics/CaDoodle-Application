package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.manifold3d.CSGManifold3d;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Slice;
import javafx.geometry.Point3D;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;

class BezierContactPoseTest {
	@Test
	void cameraAndBezierShareExactSourceFaceAndSliceInside() throws Exception {
		new javafx.embed.swing.JFXPanel();
		FutureTask<Void> task = new FutureTask<>(() -> {
			CSG source = new Cube(2, 2, 10).toCSG().movez(5 - 1e-6);
			MeshView display = source.newMesh();
			SelectionSession session = mock(SelectionSession.class);
			HashMap<CSG, MeshHolder> meshes = new HashMap<>();
			MeshHolder holder = mock(MeshHolder.class);
			when(holder.getDisplay()).thenReturn(display);
			meshes.put(source, holder);
			when(session.getMeshes()).thenReturn(meshes);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			when(engine.getWorkplaneGroup()).thenReturn(mock(GridHolder.class));
			when(engine.createTexturedWorkplane(anyDouble(), anyDouble())).thenReturn(mock(GridHolder.class));
			WorkplaneManager workplane = new WorkplaneManager(mock(ActiveProject.class), engine, session);
			int face = topFace(source);
			double exactZ = source.getMaxZ();
			double displayZ = (float) exactZ;
			assertTrue(displayZ - exactZ > Plane.getEPSILON());
			MouseEvent click = new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false,
					false, false, false, true, false, false, false, false, false,
					new PickResult(display, new Point3D(0, 0, displayZ), 1, face, null));
			session.workplane = workplane;
			when(session.poseFromMeshClick(any())).thenCallRealMethod();
			TransformNR contact = session.poseFromMeshClick(click);
			assertEquals(workplane.pickInteractionToPose(click).getZ(), contact.getZ(), 0);
			assertEquals(exactZ, contact.getZ(), 1e-12);
			CSG local = source.transformed(TransformFactory.nrToCSG(contact).inverse());
			CSGManifold3d backend = new CSGManifold3d();
			try {
				assertFalse(Slice.atHeight(local, -2 * Plane.getEPSILON(), backend).isEmpty());
			} catch (Throwable failure) {
				throw new AssertionError(failure);
			} finally {
				backend.close();
			}
			return null;
		});
		javafx.application.Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static int topFace(CSG source) {
		long[] triangles = source.getTriangles();
		for (int i = 0; i < triangles.length; i += 3)
			if (source.getVertex_Z(Math.toIntExact(triangles[i])) == source.getMaxZ()
					&& source.getVertex_Z(Math.toIntExact(triangles[i + 1])) == source.getMaxZ()
					&& source.getVertex_Z(Math.toIntExact(triangles[i + 2])) == source.getMaxZ())
				return i / 3;
		throw new AssertionError("Missing top face");
	}
}
