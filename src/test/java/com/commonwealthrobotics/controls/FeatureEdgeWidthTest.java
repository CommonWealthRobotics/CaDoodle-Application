package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.FeatureEdgeExtractor.Edge;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Rotate;

class FeatureEdgeWidthTest {
	@ParameterizedTest
	@ValueSource(strings = {"screen", "world"})
	void manipulatedLinesMatchLinesBakedIntoWorldCoordinates(String mode) throws Exception {
		Object previousMode = ConfigurationDatabase.get("CaDoodle", "edges.widthMode", "screen");
		Object previousEnabled = ConfigurationDatabase.get("CaDoodle", "edges.enabled", "true");
		try {
			ConfigurationDatabase.put("CaDoodle", "edges.widthMode", mode);
			ConfigurationDatabase.put("CaDoodle", "edges.enabled", "true");
			SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(engine.getVirtualcam()).thenReturn(camera);
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(camera.getZoomDepth()).thenReturn(-500.0);
			when(engine.screenToSceneMMscale(any(Point3D.class))).thenAnswer(invocation -> {
				Point3D point = (Point3D) invocation.getArguments()[0];
				return Math.max(0.1, point.getZ() + 500) / 1000.0;
			});
			Field field = SelectionSession.class.getDeclaredField("engine");
			field.setAccessible(true);
			field.set(session, engine);
			CSG part = new Cube(10).toCSG();
			CSG baked = new Cube(10).toCSG();
			Affine manipulator = new Affine();
			part.setManipulator(manipulator);
			List<Edge> local = Arrays.asList(new Edge(new Vector3d(0, 0, 0), new Vector3d(40, 0, 0)),
					new Edge(new Vector3d(0, 20, 80), new Vector3d(30, 40, 120)));
			for (double offset : new double[]{0, 300, -200, 0}) {
				manipulator.setToIdentity();
				manipulator.appendTranslation(offset / 2, 0, offset);
				manipulator.appendRotation(offset / 5, Point3D.ZERO, Rotate.Y_AXIS);
				List<Edge> world = Arrays.asList(transform(local.get(0), manipulator),
						transform(local.get(1), manipulator));
				MeshView actual = build(session, part, local);
				MeshView expected = build(session, baked, world);
				TriangleMesh actualMesh = (TriangleMesh) actual.getMesh();
				TriangleMesh expectedMesh = (TriangleMesh) expected.getMesh();
				assertEquals(expectedMesh.getPoints().size(), actualMesh.getPoints().size());
				for (int i = 0; i < actualMesh.getPoints().size(); i += 3) {
					Point3D actualPoint = actual.localToParent(point(actualMesh, i));
					Point3D expectedPoint = point(expectedMesh, i);
					assertEquals(0, actualPoint.distance(expectedPoint), 0.0001,
							"offset=" + offset + ", vertex=" + i / 3);
				}
			}
		} finally {
			ConfigurationDatabase.put("CaDoodle", "edges.widthMode", previousMode);
			ConfigurationDatabase.put("CaDoodle", "edges.enabled", previousEnabled);
		}
	}

	private static Point3D point(TriangleMesh mesh, int i) {
		return new Point3D(mesh.getPoints().get(i), mesh.getPoints().get(i + 1), mesh.getPoints().get(i + 2));
	}

	private static Edge transform(Edge edge, Affine transform) {
		Point3D a = transform.transform(edge.a.x, edge.a.y, edge.a.z);
		Point3D b = transform.transform(edge.b.x, edge.b.y, edge.b.z);
		return new Edge(new Vector3d(a.getX(), a.getY(), a.getZ()), new Vector3d(b.getX(), b.getY(), b.getZ()));
	}

	private static MeshView build(SelectionSession session, CSG part, List<Edge> edges) throws Exception {
		Method method = SelectionSession.class.getDeclaredMethod("buildFeatureEdgeGroup", CSG.class, List.class,
				boolean.class, long.class);
		method.setAccessible(true);
		Group group = (Group) method.invoke(session, part, edges, false, 0L);
		return (MeshView) group.getChildren().get(0);
	}
}
