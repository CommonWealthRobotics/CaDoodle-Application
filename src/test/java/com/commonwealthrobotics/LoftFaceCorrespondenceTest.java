package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine.GridHolder;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Affine;

class LoftFaceCorrespondenceTest {
	@TempDir
	Path directory;

	@Test
	void everyLoftFaceRetainsItsIndexedSourceAcrossThumbnailSaves() throws Exception {
		new javafx.embed.swing.JFXPanel();
		CSG source = curvedLoft();
		FutureTask<Void> check = new FutureTask<>(() -> {
			MeshView display = source.newMesh();
			checkFaces(source, display);
			CSG.OptType previous = CSG.getDefaultOptionType();
			try {
				CSG.setDefaultOptType(CSG.OptType.Manifold3d);
				for (int save = 0; save < 2; save++) {
					CSG.toThreeMF(Collections.singletonList(source), false, directory.resolve("thumbnail.3mf"));
					checkFaces(source, display);
				}
			} catch (Throwable failure) {
				throw new AssertionError(failure);
			} finally {
				CSG.setDefaultOptType(previous);
			}
			return null;
		});
		Platform.runLater(check);
		check.get(30, TimeUnit.SECONDS);
	}

	@Test
	void thinLoftFaceUsesExactIndexedVerticesWhenFloatVerticesCollapse() throws Exception {
		new javafx.embed.swing.JFXPanel();
		FutureTask<Void> check = new FutureTask<>(() -> {
			// A minimized triangle from a loft; two distinct source vertices coincide after float conversion.
			CSG source = new CSG(
					new double[]{41.60134921719896, -22.540019475805074, 25.45577792053743, 41.60134921725313,
							-22.540019420055234, 25.45577791861733, 42.20247097753361, -21.75800421635011, 9.999999},
					new long[]{0, 1, 2}, Color.GRAY);
			MeshView display = source.newMesh();
			TriangleMesh mesh = (TriangleMesh) display.getMesh();
			for (int coordinate = 0; coordinate < 3; coordinate++)
				assertEquals(mesh.getPoints().get(coordinate), mesh.getPoints().get(coordinate + 3), 0);
			checkFaces(source, display);
			return null;
		});
		Platform.runLater(check);
		check.get(30, TimeUnit.SECONDS);
	}

	@Test
	void indexedLoftContactAppliesDisplayManipulatorExactlyOnce() throws Exception {
		new javafx.embed.swing.JFXPanel();
		CSG source = curvedLoft();
		FutureTask<Void> check = new FutureTask<>(() -> {
			Affine manipulator = new Affine();
			TransformFactory.nrToAffine(
					TransformFactory.csgToNR(new Transform().translate(31, -14, 27).rotZ(35).rotX(20)), manipulator);
			source.setManipulator(manipulator);
			checkFaces(source, source.newMesh());
			return null;
		});
		Platform.runLater(check);
		check.get(30, TimeUnit.SECONDS);
	}

	private CSG curvedLoft() throws Exception {
		BezierLoftOperation operation = new BezierLoftOperation().setFirst("first", new TransformNR(0, 0, 1))
				.setSecond("second", TransformFactory.csgToNR(new Transform().translateZ(29).rotX(180)))
				.setSectionCount(12);
		operation.setCaDoodleFile(new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile()));
		List<CSG> input = Arrays.asList(new Cube(2).toCSG().setName("first"),
				new Cube(2).toCSG().movez(30).setName("second"));
		operation.process(input);
		operation.commitControlPoints(new Vector3d(3, -2, 9), new Vector3d(-2, 3, 21));
		List<CSG> output = operation.process(input);
		return output.get(output.size() - 1);
	}

	private static void checkFaces(CSG source, MeshView display) throws Exception {
		TriangleMesh mesh = (TriangleMesh) display.getMesh();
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
		workplane.setIncrement(1e-9);
		assertEquals(source.getTriangles().length / 3, mesh.getFaces().size() / mesh.getFaceElementSize());
		for (int face = 0; face < source.getTriangles().length / 3; face++) {
			Point3D rendered = Point3D.ZERO;
			Point3D exact = Point3D.ZERO;
			for (int corner = 0; corner < 3; corner++) {
				int point = mesh.getFaces().get(face * 6 + corner * 2) * 3;
				Point3D vertex = new Point3D(mesh.getPoints().get(point), mesh.getPoints().get(point + 1),
						mesh.getPoints().get(point + 2));
				int sourceIndex = Math.toIntExact(source.getTriangles()[face * 3 + corner]);
				Point3D sourceVertex = new Point3D(source.getVertex_X(sourceIndex), source.getVertex_Y(sourceIndex),
						source.getVertex_Z(sourceIndex));
				assertEquals((float) sourceVertex.getX(), vertex.getX(), 0, "face " + face);
				assertEquals((float) sourceVertex.getY(), vertex.getY(), 0, "face " + face);
				assertEquals((float) sourceVertex.getZ(), vertex.getZ(), 0, "face " + face);
				rendered = rendered.add(vertex);
				exact = exact.add(sourceVertex);
			}
			rendered = rendered.multiply(1.0 / 3);
			exact = exact.multiply(1.0 / 3);
			if (source.hasManipulator())
				exact = source.getManipulator().transform(exact);
			MouseEvent hover = new MouseEvent(MouseEvent.MOUSE_MOVED, 0, 0, 0, 0, MouseButton.NONE, 0, false, false,
					false, false, false, false, false, false, false, false,
					new PickResult(display, rendered, 1, face, null));
			TransformNR pose = workplane.pickInteractionToPose(hover);
			assertEquals(exact.getX(), pose.getX(), 1e-5, "face " + face + " x");
			assertEquals(exact.getY(), pose.getY(), 1e-5, "face " + face + " y");
			assertEquals(exact.getZ(), pose.getZ(), 1e-5, "face " + face + " z");
		}
	}
}
