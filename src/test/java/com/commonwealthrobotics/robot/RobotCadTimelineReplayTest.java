package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICadoodleSaveStatusUpdate;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class RobotCadTimelineReplayTest extends JavaFxTest {
	@TempDir
	Path directory;

	@Test
	void scriptSaveRebuildsLimbAndDownstreamGeometryWithoutReplayingEarlierStepsOrMovingCursor() throws Exception {
		File script = directory.resolve("cad.groovy").toFile();
		Files.write(script.toPath(), "return 2\n".getBytes(StandardCharsets.UTF_8));
		CSGDatabaseInstance db = new CSGDatabaseInstance(directory.resolve("parameters.json").toFile());
		CaDoodleFile file = new CaDoodleFile() {
			@Override
			public File getSelf() {
				// No persisted project; skip unrelated thumbnail rendering
				return null;
			}

			@Override
			public CSGDatabaseInstance getCsgDBinstance() {
				return db;
			}

			@Override
			public File getTimelineImageFile(CaDoodleOperation op) {
				return directory.resolve("timeline-" + opToIndex(op) + ".png").toFile();
			}
		};
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<Throwable>());
		file.setSaveUpdate(new ICadoodleSaveStatusUpdate() {
			@Override
			public void renderSplashFrame(int percent, String message) {
			}

			@Override
			public void onFailure(Throwable failure) {
				failures.add(failure);
			}
		});
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		Prefix prefix = new Prefix();
		AddRobotLimb limb = new AddRobotLimb() {
			@Override
			public MobileBaseBuilder getMobilBaseBuilder() {
				return builder;
			}

			@Override
			public List<CSG> process(List<CSG> incoming) {
				try {
					double width = ((Number) ScriptingEngine.inlineFileScriptRun(db, script, null)).doubleValue();
					List<CSG> result = new ArrayList<>(incoming);
					result.add(new Cube(width, 1, 1).toCSG().setName("watched-limb"));
					return result;
				} catch (Exception failure) {
					throw new IllegalStateException(failure);
				}
			}
		};
		Downstream downstream = new Downstream();
		for (CaDoodleOperation operation : Arrays.asList(prefix, limb, downstream)) {
			file.getOperations().add(operation);
			operation.setCaDoodleFile(file);
		}
		file.setCurrentIndex(3);
		Thread initial = file.regenerateFrom(prefix);
		initial.join(10000);
		assertFalse(initial.isAlive());
		assertTrue(failures.isEmpty(), failures.toString());
		assertEquals(2, width(file.getStateAtOperation(downstream)), 1e-9);
		file.setCurrentIndex(2);

		ActiveProject active = mock(ActiveProject.class);
		when(active.isOpen()).thenReturn(true);
		when(active.get()).thenReturn(file);
		when(active.regenerateFrom(file, limb)).thenAnswer(call -> {
			verify(builder).clear(limb);
			return file.regenerateFrom(limb);
		});
		Deque<Runnable> tasks = new ArrayDeque<>();
		AtomicReference<Runnable> saved = new AtomicReference<>();
		try (RobotCadScriptSession session = new RobotCadScriptSession(active, tasks::add, (path, changed) -> {
			saved.set(changed);
			return () -> {
			};
		})) {
			session.register(file, limb, script);
			Files.write(script.toPath(), "return 6\n".getBytes(StandardCharsets.UTF_8));
			saved.get().run();
			assertEquals(1, tasks.size());
			tasks.removeFirst().run();
			assertTrue(failures.isEmpty(), failures.toString());
			assertEquals(6, width(file.getStateAtOperation(limb)), 1e-9);
			assertEquals(6, width(file.getStateAtOperation(downstream)), 1e-9);
			CSG moved = watched(file.getStateAtOperation(downstream));
			assertEquals(10, (moved.getMaxZ() + moved.getMinZ()) / 2, 1e-9);
			assertEquals(1, prefix.runs);
			assertEquals(2, downstream.runs);
			assertEquals(2, file.getCurrentIndex());
			verify(active).regenerateFrom(file, limb);
		}
		file.close();
	}

	private static CSG watched(List<CSG> shapes) {
		return shapes.stream().filter(c -> c.getName().equals("watched-limb")).findFirst().get();
	}

	private static double width(List<CSG> shapes) {
		CSG c = watched(shapes);
		return c.getMaxX() - c.getMinX();
	}

	private static final class Prefix extends CaDoodleOperation {
		int runs;
		@Override
		public String getType() {
			return "Prefix";
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			runs++;
			return Collections.singletonList(new Cube(1).toCSG().setName("prefix"));
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Collections.singletonList("prefix");
		}
	}

	private static final class Downstream extends CaDoodleOperation {
		int runs;
		@Override
		public String getType() {
			return "Downstream";
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			runs++;
			List<CSG> result = new ArrayList<>();
			for (CSG c : incoming)
				result.add(c.getName().equals("watched-limb") ? c.movez(10) : c);
			return result;
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Collections.emptyList();
		}
	}
}
