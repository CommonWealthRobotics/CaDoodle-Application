package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.HashMap;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.geometry.Point3D;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Scale;

class SelectionPlaneTest {
	@Test
	void placementPreservesExistingPlanesAndOnlyCreatesTemporaryPlanesOnFaces() throws Exception {
		for (boolean startedAtOrigin : new boolean[]{false, true}) {
			for (boolean onGround : new boolean[]{false, true}) {
				WorkplaneManager workplane = mock(WorkplaneManager.class, CALLS_REAL_METHODS);
				ActiveProject project = mock(ActiveProject.class);
				CaDoodleFile file = mock(CaDoodleFile.class);
				when(project.get()).thenReturn(file);
				setField(workplane, "ap", project);
				TransformNR pose = new TransformNR(100, -50, 30);
				doReturn(pose).when(workplane).getCurrentAbsolutePose();
				workplane.setClickOnGround(onGround);
				workplane.completeObjectPlacement(startedAtOrigin);
				if (startedAtOrigin && !onGround) {
					verify(file).setWorkplane(pose);
					assertTrue(workplane.isTemporaryPlane());
				} else {
					verify(file, never()).setWorkplane(any());
					assertFalse(workplane.isTemporaryPlane());
				}
			}
		}
	}

	@Test
	void placementUsesRenderedPlaneScaleBeforeSnapping() throws Exception {
		WorkplaneManager manager = mock(WorkplaneManager.class);
		SelectionSession session = mock(SelectionSession.class);
		when(session.getMeshes()).thenReturn(new HashMap<>());
		GridHolder workplane = mock(GridHolder.class);
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(project.get()).thenReturn(file);
		when(file.getWorkplane()).thenReturn(new TransformNR(100, 200, 30, RotationNR.getRotationZ(90)));
		setField(manager, "session", session);
		setField(manager, "wpPick", workplane);
		setField(manager, "ap", project);
		when(manager.pickInteractionToPose(any())).thenCallRealMethod();
		for (boolean onWorkplane : new boolean[]{false, true}) {
			for (double[] setting : new double[][]{{0.01, 1}, {0.1, 0.1}, {0.5, 0.5}, {1, 1}, {5, 5}, {10, 10},
					{5, 1}}) {
				double snap = setting[0];
				double scale = setting[1];
				MeshView plane = SelectionPlane.create();
				plane.getTransforms().add(new Scale(scale, scale, scale));
				when(workplane.getIntersectionNode()).thenReturn(onWorkplane ? plane : new MeshView());
				setField(manager, "snapGridValue", snap);
				MouseEvent event = new MouseEvent(MouseEvent.MOUSE_MOVED, 0, 0, 0, 0, MouseButton.NONE, 0, false, false,
						false, false, false, false, false, false, false, false,
						new PickResult(plane, new Point3D(12.3, -6.7, 0), 1, 0, null));
				TransformNR pose = manager.pickInteractionToPose(event);
				double x = snap * Math.round(12.3 * scale / snap);
				double y = snap * Math.round(-6.7 * scale / snap);
				assertEquals(onWorkplane ? 100 - y : x, pose.getX(), 1e-8);
				assertEquals(onWorkplane ? 200 + x : y, pose.getY(), 1e-8);
				assertEquals(onWorkplane ? 30 : 0, pose.getZ(), 1e-8);
			}
		}
	}

	private static void setField(WorkplaneManager manager, String name, Object value) throws Exception {
		Field field = WorkplaneManager.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(manager, value);
	}

	@Test
	void backgroundSurfaceRemainsUsableWithEitherGeometryBackend() {
		CSG.OptType previous = CSG.getDefaultOptionType();
		try {
			for (CSG.OptType backend : new CSG.OptType[]{CSG.OptType.CSG_BOUND, CSG.OptType.Manifold3d}) {
				CSG.setDefaultOptType(backend);
				assertEquals(backend, CSG.getDefaultOptionType());
				MeshView plane = SelectionPlane.create();
				TriangleMesh mesh = (TriangleMesh) plane.getMesh();
				assertFalse(plane.getBoundsInLocal().isEmpty(), backend.toString());
				assertEquals(20000, plane.getBoundsInLocal().getWidth(), 0.001);
				assertEquals(20000, plane.getBoundsInLocal().getHeight(), 0.001);
				assertTrue(mesh.getFaces().size() >= 12);
			}
		} finally {
			CSG.setDefaultOptType(previous);
		}
	}
}
