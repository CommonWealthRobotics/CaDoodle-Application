package com.commonwealthrobotics.mcp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class McpProjectFilesTest {
	@TempDir
	Path directory;

	@Test
	void acceptsNativeFormatsAndExplicitFlags() {
		Map<String, Object> args = options();
		args.put("formats", Arrays.asList("stl", "obj", "svg", "3mf", "step", "stl"));
		args.put("source", true);
		args.put("notes", true);
		args.put("manifold", true);
		McpProjectFiles.ExportOptions parsed = McpProjectFiles.ExportOptions.parse(args);
		assertEquals(5, parsed.formats.size());
		assertTrue(parsed.source && parsed.notes && parsed.manifold);
	}

	@Test
	void pluginFormatsRequireExistingInstallations() {
		Map<String, Object> args = options();
		args.put("formats", Arrays.asList("blend", "freecad"));
		McpProjectFiles.ExportOptions parsed = McpProjectFiles.ExportOptions.parse(args);
		assertThrows(IllegalStateException.class, () -> parsed.checkPlugins(plugin -> false));
		assertThrows(IllegalStateException.class, () -> parsed.checkPlugins(plugin -> plugin.equals("blender")));
		java.util.List<String> checked = new java.util.ArrayList<>();
		parsed.checkPlugins(plugin -> {
			checked.add(plugin);
			return true;
		});
		assertEquals(Arrays.asList("blender", "freecad"), checked);
	}

	@Test
	void rejectsAmbiguousOrUnsupportedOptions() {
		Map<String, Object> args = options();
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
		args.put("formats", Arrays.asList("unknown"));
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
		args.put("formats", Arrays.asList("STL"));
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
		args.put("formats", "stl");
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
		args.put("formats", Arrays.asList("obj"));
		args.put("manifold", true);
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
		args.remove("manifold");
		args.put("source", "true");
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
		args.put("source", true);
		args.put("overwrite", true);
		assertThrows(IllegalArgumentException.class, () -> McpProjectFiles.ExportOptions.parse(args));
	}

	@Test
	void sourceZipPreservesAssetsAndUsesCollisionSuffix() throws Exception {
		Path source = Files.createDirectory(directory.resolve("source"));
		Files.write(source.resolve("test.doodle"), new byte[]{1});
		Files.write(source.resolve("cached.csg"), new byte[]{2});
		Files.write(source.resolve("preview.png"), new byte[]{3});
		Files.createDirectory(source.resolve("scripts"));
		Files.write(source.resolve("scripts/model.groovy"), new byte[]{4});
		Path zip = directory.resolve("test-source.zip");
		McpProjectFiles.zipSource(source, zip);
		Path workspace = directory.resolve("workspace");
		Path first = McpProjectFiles.importZip(zip, workspace);
		Path second = McpProjectFiles.importZip(zip, workspace);
		assertNotEquals(first.getParent(), second.getParent());
		assertArrayEquals(new byte[]{1}, Files.readAllBytes(first));
		assertArrayEquals(new byte[]{4}, Files.readAllBytes(first.getParent().resolve("scripts/model.groovy")));
		assertArrayEquals(new byte[]{2}, Files.readAllBytes(first.getParent().resolve("cached.csg")));
		assertArrayEquals(new byte[]{3}, Files.readAllBytes(first.getParent().resolve("preview.png")));
	}

	@Test
	void rejectsNestedAmbiguousAndEscapingZipEntries() throws Exception {
		assertThrows(IOException.class,
				() -> McpProjectFiles.importZip(zip("nested.zip", "folder/test.doodle"), directory.resolve("w1")));
		assertThrows(IOException.class, () -> McpProjectFiles
				.importZip(zip("ambiguous.zip", "one.doodle", "two.doodle"), directory.resolve("w2")));
		assertThrows(IOException.class,
				() -> McpProjectFiles.importZip(zip("escape.zip", "../escape.doodle"), directory.resolve("w3")));
		assertFalse(Files.exists(directory.resolve("w3/escape.doodle")));
	}

	@Test
	void lifecycleClearsBeforeSwitchAndInitializesBeforeReturning() throws Exception {
		java.util.List<String> events = new java.util.ArrayList<>();
		com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile project = new com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile() {
			@Override
			public void initialize() {
				events.add("initialize");
			}

			@Override
			public boolean isInitialized() {
				return true;
			}
		};
		Path file = Files.createFile(directory.resolve("test.doodle"));
		project.setSelf(file.toFile());
		McpProjectFiles files = new McpProjectFiles(new McpProjectFiles.ProjectAccess() {
			public com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile current() {
				return project;
			}

			public java.util.List<com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile> projects() {
				return Arrays.asList(project);
			}

			public java.io.File create() {
				events.add("create");
				return file.toFile();
			}

			public com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile open(java.io.File requested) {
				assertEquals(file.toFile(), requested);
				events.add("open");
				return project;
			}

			public Path workspace() {
				return directory;
			}

			public java.util.List<eu.mihosoft.vrl.v3d.CSG> visible() {
				return java.util.Collections.emptyList();
			}
		}, () -> events.add("clear"));
		assertEquals(file.toString(), files.list().get(0).get("path"));
		assertTrue(events.isEmpty());
		assertEquals(true, files.open(file.toString()).get("success"));
		assertEquals(Arrays.asList("clear", "open", "initialize"), events);
		events.clear();
		assertEquals(true, files.create().get("success"));
		assertEquals(Arrays.asList("clear", "create", "initialize"), events);
		events.clear();
		assertThrows(IllegalArgumentException.class,
				() -> files.open(Files.createFile(directory.resolve("shape.stl")).toString()));
		assertTrue(events.isEmpty());
	}

	private Path zip(String name, String... entries) throws IOException {
		Path path = directory.resolve(name);
		try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(path))) {
			for (String entry : entries) {
				output.putNextEntry(new ZipEntry(entry));
				output.write(1);
				output.closeEntry();
			}
		}
		return path;
	}

	private Map<String, Object> options() {
		Map<String, Object> result = new HashMap<>();
		result.put("directory", directory.resolve("export").toString());
		return result;
	}
}
