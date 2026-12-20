package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class ActiveProjectOpeningTest {
	@TempDir
	Path temporary;

	@Test
	void everyLoadRecordsOpenWithoutInitializingGeometry() throws Exception {
		File file = temporary.resolve("project.doodle").toFile();
		Files.write(file.toPath(), "{\"timeCreated\":123,\"timeLastOpened\":1}".getBytes(StandardCharsets.UTF_8));
		TestProject active = new TestProject(file);
		for (int i = 0; i < 2; i++) {
			long before = System.currentTimeMillis();
			CaDoodleFile loaded = active.loadActive();
			long after = System.currentTimeMillis();
			assertSame(loaded, active.get());
			assertTrue(loaded.getTimeLastOpened() >= before);
			assertTrue(loaded.getTimeLastOpened() <= after);
			assertEquals(loaded.getTimeLastOpened(), CaDoodleFile.fromFile(file, null, false).getTimeLastOpened());
			assertEquals(123, loaded.getTimeCreated());
			assertFalse(loaded.isInitialized());
			assertFalse(active.replacementCreated);
			// Reset to a distinct historical value; no clock sleeps needed
			loaded.recordOpened(1);
		}
		assertEquals(1, temporary.toFile().list().length);
	}

	@Test
	void timestampFailureKeepsLoadedProjectInsteadOfCreatingReplacement() throws Exception {
		Path path = temporary.resolve("project.doodle");
		Files.write(path, "{\"timeCreated\":123}".getBytes(StandardCharsets.UTF_8));
		// Reading uses the real file; the persistence target is deliberately a directory
		File file = new File(path.toString()) {
			@Override
			public File getAbsoluteFile() {
				return temporary.toFile();
			}
		};
		TestProject active = new TestProject(file);
		long before = System.currentTimeMillis();
		CaDoodleFile loaded = active.loadActive();
		assertSame(loaded, active.get());
		assertTrue(loaded.getTimeLastOpened() >= before);
		assertEquals(123, loaded.getTimeCreated());
		assertFalse(loaded.isInitialized());
		assertFalse(active.replacementCreated);
		assertEquals(-1, CaDoodleFile.fromFile(path.toFile(), null, false).getTimeLastOpened());
	}

	private static class TestProject extends ActiveProject {
		private final File file;
		private boolean replacementCreated;

		TestProject(File file) {
			this.file = file;
		}

		@Override
		public File getActiveProject() {
			return file;
		}

		@Override
		public File newProject() {
			replacementCreated = true;
			throw new AssertionError("Opening metadata must not create a replacement project");
		}
	}
}
