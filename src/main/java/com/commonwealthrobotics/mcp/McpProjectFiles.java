package com.commonwealthrobotics.mcp;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.ExportManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.CadFileExporter;
import com.neuronrobotics.bowlerstudio.scripting.DownloadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import eu.mihosoft.vrl.v3d.CSG;

/** Blocking project file operations; invoke off the FX thread and serialize with modeling operations. */
public final class McpProjectFiles {
	interface ProjectAccess {
		CaDoodleFile current();

		List<CaDoodleFile> projects() throws Exception;

		File create() throws Exception;

		CaDoodleFile open(File file) throws Exception;

		Path workspace();

		List<CSG> visible();
	}

	private final ProjectAccess access;
	private final Runnable beforeSwitch;

	/** beforeSwitch must clear UI meshes and both UI/protocol selections, dispatching UI work as needed. */
	public McpProjectFiles(final ActiveProject project, final SelectionSession session, Runnable beforeSwitch) {
		this(new ProjectAccess() {
			public CaDoodleFile current() {
				return project.isOpen() ? project.get() : null;
			}

			public List<CaDoodleFile> projects() throws Exception {
				return project.getProjects();
			}

			public File create() throws Exception {
				return project.newProject();
			}

			public CaDoodleFile open(File file) throws Exception {
				return project.setActiveProject(file);
			}

			public Path workspace() {
				return ActiveProject.getWorkingDir().toPath();
			}

			public List<CSG> visible() {
				return session.getAllVisible();
			}
		}, beforeSwitch);
	}

	McpProjectFiles(ProjectAccess access, Runnable beforeSwitch) {
		this.access = java.util.Objects.requireNonNull(access);
		this.beforeSwitch = java.util.Objects.requireNonNull(beforeSwitch);
	}

	public List<Map<String, Object>> list() throws Exception {
		List<Map<String, Object>> result = new ArrayList<>();
		for (CaDoodleFile file : access.projects())
			result.add(describe(file));
		return result;
	}

	public Map<String, Object> create() throws Exception {
		checkIdle();
		beforeSwitch.run();
		File expected = access.create();
		return initialize(expected, access.current());
	}

	public Map<String, Object> open(String path) throws Exception {
		checkIdle();
		Path input = requiredPath(path).toRealPath();
		if (!Files.isRegularFile(input))
			throw new IllegalArgumentException("Expected a project file");
		String name = input.getFileName().toString().toLowerCase(Locale.ROOT);
		if (name.endsWith(".zip"))
			input = importZip(input, access.workspace());
		else if (!name.endsWith(".doodle"))
			throw new IllegalArgumentException("Expected .doodle or project source .zip");
		beforeSwitch.run();
		return initialize(input.toFile(), access.open(input.toFile()));
	}

	private Map<String, Object> initialize(File expected, CaDoodleFile file) throws Exception {
		// ActiveProject catches load errors and may silently create a different project.
		if (file == null || !expected.getCanonicalFile().equals(file.getSelf().getCanonicalFile()))
			throw new IOException("ActiveProject did not load the requested project: " + expected);
		file.initialize();
		if (!file.isInitialized())
			throw new IOException("Project initialization failed: " + expected);
		Map<String, Object> result = describe(file);
		result.put("success", true);
		return result;
	}

	private void checkIdle() {
		CaDoodleFile file = access.current();
		if (file != null && (!file.isInitialized() || file.isOperationRunning() || file.isRegenerating()))
			throw new IllegalStateException("Project is busy or not initialized");
	}

	/** directory is the exact new output directory; formats, source, notes and manifold are explicit options. */
	public Map<String, Object> export(Map<String, Object> args) throws Exception {
		ExportOptions options = ExportOptions.parse(args);
		options.checkPlugins(DownloadManager::isDownloadedAlready);
		checkIdle();
		CaDoodleFile project = access.current();
		if (project == null)
			throw new IllegalStateException("No active project");
		Path source = project.getSelf().getParentFile().toPath().toRealPath();
		Path output = options.directory.toAbsolutePath().normalize();
		Path parent = output.getParent().toRealPath();
		output = parent.resolve(output.getFileName());
		if (output.startsWith(source))
			throw new IllegalArgumentException("Export directory must be outside the project");
		Files.createDirectory(output);
		List<File> exported = new ArrayList<>();
		if (!options.formats.isEmpty()) {
			List<CSG> parts = access.visible();
			Set<String> names = new HashSet<>();
			for (CSG part : parts) {
				part.clearExportFormats();
				for (String format : options.formats)
					part.addExportFormat(format);
				String base = ExportManager
						.toValidFilename(project.getMyProjectName() + "_" + part.getUserDefinedName());
				String name = base;
				int index = 0;
				while (!names.add(name))
					name = base + "_" + index++;
				part.setName(name);
			}
			synchronized (CSG.class) {
				boolean previous = CSG.isPreventNonManifoldTriangles();
				try {
					CSG.setPreventNonManifoldTriangles(options.manifold);
					exported.addAll(new CadFileExporter().generateManufacturingParts(parts, output.toFile()));
				} finally {
					CSG.setPreventNonManifoldTriangles(previous);
				}
			}
		}
		if (options.notes) {
			for (File note : Arrays.asList(project.getBomFile(), project.getBomCsv())) {
				Path copy = output.resolve(note.getName());
				Files.copy(note.toPath(), copy);
				exported.add(copy.toFile());
			}
		}
		if (options.source) {
			project.save();
			Path zip = output.resolve(ExportManager.toSlug(project.getMyProjectName()) + "-source.zip");
			zipSource(source, zip);
			exported.add(zip.toFile());
		}
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", true);
		result.put("directory", output.toString());
		result.put("files", exported.stream().map(File::getAbsolutePath).collect(Collectors.toList()));
		return result;
	}

	static Path importZip(Path zip, Path workspace) throws IOException {
		String name = zip.getFileName().toString();
		name = name.substring(0, name.length() - 4);
		Files.createDirectories(workspace);
		Path target;
		int index = 0;
		do {
			target = workspace.resolve(name + "_" + index++);
		} while (Files.exists(target));
		ActiveProject.unzip(zip.toString(), target.toAbsolutePath().toString());
		List<Path> projects;
		try (Stream<Path> children = Files.list(target)) {
			projects = children.filter(Files::isRegularFile)
					.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".doodle"))
					.collect(Collectors.toList());
		}
		if (projects.size() != 1)
			throw new IOException("Source ZIP must contain exactly one top-level .doodle file");
		return projects.get(0);
	}

	static void zipSource(Path source, Path destination) throws IOException {
		try (Stream<Path> walk = Files.walk(source);
				ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(destination))) {
			for (Path path : walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
				String name = source.relativize(path).toString().replace(File.separatorChar, '/');
				zip.putNextEntry(new ZipEntry(name));
				Files.copy(path, zip);
				zip.closeEntry();
			}
		}
	}

	private static Map<String, Object> describe(CaDoodleFile file) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("name", file.getMyProjectName());
		result.put("path", file.getSelf().getAbsolutePath());
		result.put("timeCreated", file.getTimeCreated());
		return result;
	}

	private static Path requiredPath(Object value) {
		if (!(value instanceof String) || ((String) value).trim().isEmpty())
			throw new IllegalArgumentException("Expected a nonempty path string");
		return java.nio.file.Paths.get((String) value);
	}

	static final class ExportOptions {
		Path directory;
		List<String> formats = new ArrayList<>();
		boolean source;
		boolean notes;
		boolean manifold;

		static ExportOptions parse(Map<String, Object> args) {
			if (args == null)
				throw new IllegalArgumentException("Export options are required");
			for (String key : args.keySet()) {
				if (!Arrays.asList("directory", "formats", "source", "notes", "manifold").contains(key))
					throw new IllegalArgumentException("Unknown export option: " + key);
			}
			ExportOptions options = new ExportOptions();
			options.directory = requiredPath(args.get("directory"));
			if (args.containsKey("formats")) {
				if (!(args.get("formats") instanceof List))
					throw new IllegalArgumentException("formats must be a list");
				for (Object format : (List<?>) args.get("formats")) {
					if (!Arrays.asList("stl", "obj", "svg", "3mf", "step", "blend", "freecad").contains(format))
						throw new IllegalArgumentException("Unsupported dialog-free format: " + format);
					if (!options.formats.contains(format))
						options.formats.add((String) format);
				}
			}
			options.source = bool(args, "source");
			options.notes = bool(args, "notes");
			options.manifold = bool(args, "manifold");
			if (options.manifold && !options.formats.contains("stl"))
				throw new IllegalArgumentException("manifold requires stl");
			if (options.formats.isEmpty() && !options.source && !options.notes)
				throw new IllegalArgumentException("Select formats, source or notes");
			return options;
		}

		void checkPlugins(java.util.function.Predicate<String> installed) {
			for (String format : formats) {
				String plugin;
				if (format.equals("blend"))
					plugin = "blender";
				else if (format.equals("freecad"))
					plugin = "freecad";
				else
					continue;
				if (!installed.test(plugin))
					throw new IllegalStateException(
							"Install the " + plugin + " plugin in the UI before exporting " + format);
			}
		}

		private static boolean bool(Map<String, Object> args, String key) {
			if (!args.containsKey(key))
				return false;
			if (!(args.get(key) instanceof Boolean))
				throw new IllegalArgumentException(key + " must be boolean");
			return (Boolean) args.get(key);
		}
	}
}
