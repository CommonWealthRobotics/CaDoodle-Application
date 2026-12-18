package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftTransform;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.manifold3d.CSGManifold3d;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;

class BezierLoftDisplayTransformTest {
	@TempDir
	Path directory;

	@Test
	void generatedSolidAndHoleTrackIndependentMovesAndPreviewFrames() throws Throwable {
		new javafx.embed.swing.JFXPanel();
		CSG profile;
		CSGManifold3d backend = new CSGManifold3d();
		try {
			profile = backend.difference(new Cube(12, 8, 2).toCSG(), new Cube(2, 2, 4).toCSG());
		} finally {
			backend.close();
		}
		List<CSG> input = Arrays.asList(profile.setName("first"), profile.movez(30).setName("second"));
		BezierLoftOperation operation = new BezierLoftOperation().setFirst("first", new TransformNR(0, 0, 1))
				.setSecond("second", TransformFactory.csgToNR(new Transform().translateZ(29).rotX(180)))
				.setSectionCount(3);
		operation.setCaDoodleFile(new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile()));
		List<CSG> generated = operation.process(input);
		assertEquals(4, generated.size());
		Map<String, Transform> transforms = new HashMap<>();
		Map<Boolean, Transform> framesByHole = new HashMap<>();
		for (CSG output : generated.subList(2, 4)) {
			Transform applied = output.isHole()
					? new Transform().translate(-30, 15, 8).rotX(25)
					: new Transform().translate(40, -20, 11).rotZ(70);
			CaDoodleFile file = new CaDoodleFile() {
				@Override
				public List<CSG> getCurrentState() {
					return generated;
				}
			};
			MoveCenter move = new MoveCenter().setNames(Collections.singletonList(output.getName()), file)
					.setLocation(TransformFactory.csgToNR(applied));
			move.setCaDoodleFile(file);
			CSG moved = move.process(Collections.singletonList(output)).get(0);
			Transform actual = BezierLoftTransform.get(moved);
			assertArrayEquals(output.transformed(actual).getVertices(), moved.getVertices(), 1e-8);
			assertArrayEquals(output.transformed(applied).getVertices(), moved.getVertices(), 1e-8);
			transforms.put(output.getName(), actual);
			framesByHole.put(output.isHole(), applied);
		}
		assertEquals(2, framesByHole.size());
		BezierEditor editor = operation.getEditor().get();
		byte[] saved = Files.readAllBytes(operation.getFile().toPath());
		List<CSG> original = operation.previewControlPoints(editor.getControlOne(), editor.getControlTwo());
		List<CSG> displayed = operation.previewControlPoints(editor.getControlOne(), editor.getControlTwo(),
				transforms);
		assertEquals(6, original.size());
		assertEquals(original.size(), displayed.size());
		for (int i = 0; i < original.size(); i++) {
			CSG slice = original.get(i);
			assertEquals(slice.isHole(), displayed.get(i).isHole());
			assertArrayEquals(slice.transformed(framesByHole.get(slice.isHole())).getVertices(),
					displayed.get(i).getVertices(), 1e-8);
		}
		assertArrayEquals(saved, Files.readAllBytes(operation.getFile().toPath()));
	}
}
