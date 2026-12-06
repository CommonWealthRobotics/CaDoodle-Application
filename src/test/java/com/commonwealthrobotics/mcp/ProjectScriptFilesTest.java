package com.commonwealthrobotics.mcp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;

class ProjectScriptFilesTest {
	@TempDir
	Path directory;
	private CaDoodleFile project;
	private ProjectScriptFiles files;
	private AddFromFile regenerated;
	private boolean busy;
	private boolean regenerationAllowed;

	@BeforeEach
	void setup() throws IOException {
		project = new CaDoodleFile() {
			@Override
			public boolean isInitialized() {
				return true;
			}

			@Override
			public boolean isOperationRunning() {
				return busy;
			}
		};
		project.setSelf(Files.createFile(directory.resolve("project.doodle")).toFile());
		regenerationAllowed = true;
		files = new ProjectScriptFiles(new ProjectScriptFiles.ProjectAccess() {
			public CaDoodleFile current() {
				return project;
			}

			public Thread add(AddFromFile operation) {
				Thread worker = new Thread(() -> project.getOperations().add(operation));
				worker.start();
				return worker;
			}

			public void checkRegenerationAllowed() {
				if (!regenerationAllowed) {
					throw new IllegalStateException("Disabled");
				}
			}

			public Thread regenerate(AddFromFile operation) {
				Thread worker = new Thread(() -> regenerated = operation);
				worker.start();
				return worker;
			}
		});
	}

	@Test
	void submitsActualKernelOperationAndReadsUtf8FromItsResolvedFile() throws Exception {
		Map<String, Object> submitted = files.submit("part.groovy", "// café 日本語\nreturn []\n");
		AddFromFile operation = (AddFromFile) project.getOperations().get(0);
		Path stored = Paths.get((String) submitted.get("path"));
		assertEquals(directory.toRealPath(), stored.getParent());
		assertEquals(stored.toFile(), operation.getFile());
		assertEquals("// café 日本語\nreturn []\n", files.read(0).get("contents"));
		assertEquals(0, submitted.get("operationIndex"));
		assertEquals(1, files.list().size());
	}

	@Test
	void repeatedFilenamesNeverOverwriteEarlierSources() throws Exception {
		Path existing = directory.resolve("part.groovy");
		Files.write(existing, "unrelated".getBytes(StandardCharsets.UTF_8));
		files.submit("part.groovy", "first");
		files.submit("part.groovy", "second");
		assertEquals("first", files.read(0).get("contents"));
		assertEquals("second", files.read(1).get("contents"));
		assertEquals("unrelated", new String(Files.readAllBytes(existing), StandardCharsets.UTF_8));
	}

	@Test
	void filenameCannotHijackAnExistingOperationsSourceLookup() throws Exception {
		files.submit("part.groovy", "original");
		String existingName = ((AddFromFile) project.getOperations().get(0)).getName();
		assertThrows(IllegalArgumentException.class, () -> files.submit(existingName + ".groovy", "bad"));
		assertEquals("original", files.read(0).get("contents"));
		assertEquals(1, project.getOperations().size());
	}

	@Test
	void editingUsesTimelineIndexAndRegeneratesThatOperationAfterWriting() throws Exception {
		project.getOperations().add(new MoveCenter());
		files.submit("part.groovy", "old");
		files.update(1, "new λ");
		assertSame(project.getOperations().get(1), regenerated);
		assertEquals("new λ", files.read(1).get("contents"));
		assertEquals(1, files.list().get(0).get("operationIndex"));
		assertThrows(IllegalArgumentException.class, () -> files.read(0));
		assertThrows(IllegalArgumentException.class, () -> files.read(-1));
		assertThrows(IllegalArgumentException.class, () -> files.update(2, "bad"));
	}

	@Test
	void rejectsPathsAndUnsupportedSourcesWithoutAddingOperations() {
		for (String filename : new String[]{"../escape.groovy", "/escape.groovy", "folder/part.groovy",
				"folder\\part.groovy", "C:part.groovy", "", ".", "..", "part.unsupported", "part.doodle"}) {
			assertThrows(IllegalArgumentException.class, () -> files.submit(filename, "return []"), filename);
		}
		assertTrue(project.getOperations().isEmpty());
	}

	@Test
	void readsAndEditsUiImportedKernelFiles() throws Exception {
		Path sourceDirectory = Files.createDirectory(directory.resolve("incoming"));
		Path source = sourceDirectory.resolve("external.groovy");
		Files.write(source, "original".getBytes(StandardCharsets.UTF_8));
		AddFromFile imported = new AddFromFile().set(source.toFile(), project);
		project.getOperations().add(imported);
		files.update(0, "edited");
		assertEquals("edited", files.read(0).get("contents"));
		assertEquals("original", new String(Files.readAllBytes(source), StandardCharsets.UTF_8));
		assertSame(imported, regenerated);
	}

	@Test
	void refusesSymlinkSourcesWithoutChangingTheirTargets() throws Exception {
		files.submit("part.groovy", "initial");
		Path stored = ((AddFromFile) project.getOperations().get(0)).getFile().toPath();
		Path target = directory.resolve("outside.txt");
		Files.write(target, "protected".getBytes(StandardCharsets.UTF_8));
		Files.delete(stored);
		Files.createSymbolicLink(stored, target);
		assertThrows(IOException.class, () -> files.read(0));
		assertThrows(IOException.class, () -> files.update(0, "bad"));
		assertEquals("protected", new String(Files.readAllBytes(target), StandardCharsets.UTF_8));
	}

	@Test
	void rejectsBusyProjectsAndDisabledRegenerationBeforeWriting() throws Exception {
		files.submit("part.groovy", "original");
		busy = true;
		assertThrows(IllegalStateException.class, () -> files.submit("other.groovy", "bad"));
		assertThrows(IllegalStateException.class, () -> files.update(0, "bad"));
		busy = false;
		regenerationAllowed = false;
		assertThrows(IllegalStateException.class, () -> files.update(0, "bad"));
		assertEquals("original", files.read(0).get("contents"));
	}

	@Test
	void invalidUtf8IsNotSilentlyReplaced() throws Exception {
		files.submit("part.groovy", "original");
		Path stored = ((AddFromFile) project.getOperations().get(0)).getFile().toPath();
		Files.write(stored, new byte[]{(byte) 0xc3, (byte) 0x28});
		assertThrows(IOException.class, () -> files.read(0));
		assertThrows(IOException.class, () -> files.update(0, "bad"));
		assertArrayEquals(new byte[]{(byte) 0xc3, (byte) 0x28}, Files.readAllBytes(stored));
	}
}
