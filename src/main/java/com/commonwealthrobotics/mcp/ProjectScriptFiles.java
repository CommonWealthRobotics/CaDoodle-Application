package com.commonwealthrobotics.mcp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;

/** Project-owned UTF-8 sources; call from a worker thread, not the JavaFX thread. */
public final class ProjectScriptFiles {
	interface ProjectAccess {
		CaDoodleFile current();

		Thread add(AddFromFile operation);

		Thread regenerate(AddFromFile operation) throws Exception;

		default void checkRegenerationAllowed() {
		}
	}

	private final ProjectAccess access;

	public ProjectScriptFiles(ActiveProject project, SelectionSession session) {
		Objects.requireNonNull(project, "project");
		Objects.requireNonNull(session, "session");
		access = new ProjectAccess() {
			public CaDoodleFile current() {
				return project.get();
			}

			public Thread add(AddFromFile operation) {
				return session.addOp(operation);
			}

			public void checkRegenerationAllowed() {
				if (project.isDisableRegenerate()) {
					throw new IllegalStateException("Project regeneration is disabled");
				}
			}

			public Thread regenerate(AddFromFile operation) throws Exception {
				return project.regenerateFrom(operation);
			}
		};
	}

	ProjectScriptFiles(ProjectAccess access) {
		this.access = Objects.requireNonNull(access, "access");
	}

	/** Stores a new source alongside the doodle; the kernel requires the operation name in its filename. */
	public synchronized Map<String, Object> submit(String filename, String contents) throws Exception {
		validateFilename(filename);
		Objects.requireNonNull(contents, "contents");
		CaDoodleFile project = writableProject();
		Path root = projectRoot(project);
		AddFromFile operation = new AddFromFile();
		String storedName = operation.getName() + "-" + filename;
		validateFilename(storedName);
		Path target = root.resolve(storedName);
		for (CaDoodleOperation existing : project.getOperations()) {
			if (existing instanceof AddFromFile && storedName.contains(((AddFromFile) existing).getName())) {
				throw new IllegalArgumentException("Filename conflicts with an existing operation's source lookup");
			}
		}
		// getFile uses substring matching; refuse pre-existing ambiguous candidates.
		try (java.nio.file.DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
			for (Path entry : entries) {
				if (entry.getFileName().toString().contains(operation.getName())) {
					throw new IOException("An operation file already exists: " + entry.getFileName());
				}
			}
		}
		Files.write(target, contents.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW,
				StandardOpenOption.WRITE);
		operation.set(target.toFile(), project);
		if (!resolve(project, operation).equals(target)) {
			throw new IOException("Kernel resolved a different source file");
		}
		await(access.add(operation));
		int index = project.getOperations().indexOf(operation);
		if (index < 0) {
			throw new IllegalStateException("AddFromFile was not added to the timeline; source remains at " + target);
		}
		return describe(project, operation, index);
	}

	/** Lists direct AddFromFile operations, including UI imports; indexes are zero-based timeline indexes. */
	public synchronized List<Map<String, Object>> list() throws IOException {
		CaDoodleFile project = currentProject();
		List<Map<String, Object>> result = new ArrayList<>();
		List<CaDoodleOperation> operations = project.getOperations();
		for (int index = 0; index < operations.size(); index++) {
			CaDoodleOperation operation = operations.get(index);
			if (operation.getClass() == AddFromFile.class) {
				result.add(describe(project, (AddFromFile) operation, index));
			}
		}
		return result;
	}

	public synchronized Map<String, Object> read(int operationIndex) throws IOException {
		CaDoodleFile project = currentProject();
		AddFromFile operation = operationAt(project, operationIndex);
		Map<String, Object> result = describe(project, operation, operationIndex);
		result.put("contents", decode(Files.readAllBytes(resolve(project, operation))));
		return result;
	}

	/** Writes the existing operation source and waits for downstream regeneration; the timeline cursor is preserved. */
	public synchronized Map<String, Object> update(int operationIndex, String contents) throws Exception {
		Objects.requireNonNull(contents, "contents");
		CaDoodleFile project = writableProject();
		AddFromFile operation = operationAt(project, operationIndex);
		Path file = resolve(project, operation);
		access.checkRegenerationAllowed();
		validateFilename(file.getFileName().toString());
		// Reject binary imports rather than silently replacing them with text.
		decode(Files.readAllBytes(file));
		Files.write(file, contents.getBytes(StandardCharsets.UTF_8), StandardOpenOption.WRITE,
				StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS);
		await(access.regenerate(operation));
		return describe(project, operation, operationIndex);
	}

	private CaDoodleFile currentProject() {
		CaDoodleFile project = access.current();
		if (project == null) {
			throw new IllegalStateException("No active project");
		}
		return project;
	}

	private CaDoodleFile writableProject() {
		CaDoodleFile project = currentProject();
		if (!project.isInitialized() || project.isOperationRunning() || project.isRegenerating()) {
			throw new IllegalStateException("Project must be initialized and idle");
		}
		return project;
	}

	private static AddFromFile operationAt(CaDoodleFile project, int index) {
		if (index < 0 || index >= project.getOperations().size()) {
			throw new IllegalArgumentException("Operation index is out of range: " + index);
		}
		CaDoodleOperation operation = project.getOperations().get(index);
		if (operation.getClass() != AddFromFile.class) {
			throw new IllegalArgumentException("Operation is not an AddFromFile: " + index);
		}
		return (AddFromFile) operation;
	}

	private static Map<String, Object> describe(CaDoodleFile project, AddFromFile operation, int index)
			throws IOException {
		Path file = resolve(project, operation);
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", true);
		result.put("operationIndex", index);
		result.put("operationType", operation.getType());
		result.put("operationName", operation.getName());
		result.put("filename", projectRoot(project).relativize(file).toString());
		result.put("path", file.toString());
		return result;
	}

	private static Path projectRoot(CaDoodleFile project) throws IOException {
		return project.getSelf().toPath().toAbsolutePath().getParent().toRealPath();
	}

	private static Path resolve(CaDoodleFile project, AddFromFile operation) throws IOException {
		Path root = projectRoot(project);
		Path file = operation.getFile().toPath().toAbsolutePath().normalize();
		if (!file.startsWith(root) || file.equals(root)) {
			throw new IOException("Source is outside the project directory");
		}
		Path cursor = root;
		for (Path part : root.relativize(file)) {
			cursor = cursor.resolve(part);
			if (Files.isSymbolicLink(cursor)) {
				throw new IOException("Symbolic links are not project-owned sources: " + cursor);
			}
		}
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !file.toRealPath().startsWith(root)) {
			throw new IOException("Source is not a regular project-owned file");
		}
		return file;
	}

	private static void validateFilename(String filename) {
		Objects.requireNonNull(filename, "filename");
		if (filename.trim().isEmpty() || filename.equals(".") || filename.equals("..") || filename.indexOf('/') >= 0
				|| filename.indexOf('\\') >= 0 || filename.indexOf(':') >= 0 || Paths.get(filename).isAbsolute()) {
			throw new IllegalArgumentException("Expected a filename, not a path");
		}
		String lower = filename.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".doodle")) {
			throw new IllegalArgumentException("Submit a script, not a nested doodle project");
		}
		for (String extension : ScriptingEngine.getAllExtensions()) {
			String suffix = extension.startsWith(".") ? extension : "." + extension;
			if (lower.endsWith(suffix.toLowerCase(Locale.ROOT))) {
				return;
			}
		}
		throw new IllegalArgumentException("Unsupported script filename: " + filename);
	}

	private static String decode(byte[] bytes) throws CharacterCodingException {
		return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
	}

	private static void await(Thread thread) throws InterruptedException {
		if (thread == null) {
			throw new IllegalStateException("Project did not start the requested operation");
		}
		try {
			thread.join();
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw exception;
		}
	}
}
