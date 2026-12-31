package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerkernel.Bezier3d.BezierContactFrames;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;

import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.embed.swing.JFXPanel;

class BezierEditorBatchUpdateTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void toolkit() {
		new JFXPanel();
	}

	@Test
	void restoringAllCurvePointsPublishesOneCoherentPreviewUpdate() throws Exception {
		File source = directory.resolve("curve.bez").toFile();
		CountingEditor editor = new CountingEditor(source);
		editor.samples = 0;
		Vector3d start = new Vector3d(0, 0, 0), first = new Vector3d(10, 20, 0);
		Vector3d second = new Vector3d(30, 25, 40), end = new Vector3d(50, 0, 50);
		editor.commitCurve(start, first, second, end,
				Optional.of(BezierContactFrames.from(new Transform(), new Transform().rotZ(45))));
		editor.awaitSaves();
		assertEquals(1, editor.samples, "A history pose restore must not resample after each coordinate assignment");
		BezierEditor loaded = new BezierEditor(source, 5);
		assertEquals(0, loaded.getStartPoint().minus(start).magnitude(), 1e-8);
		assertEquals(0, loaded.getControlOne().minus(first).magnitude(), 1e-8);
		assertEquals(0, loaded.getControlTwo().minus(second).magnitude(), 1e-8);
		assertEquals(0, loaded.getEndPoint().minus(end).magnitude(), 1e-8);
		assertTrue(loaded.getContactFrames().isPresent());
	}

	private static final class CountingEditor extends BezierEditor {
		int samples;
		CountingEditor(File file) {
			super(file, 5);
		}

		@Override
		public synchronized ArrayList<Transform> transforms() {
			samples++;
			return super.transforms();
		}
	}
}
