package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RobotScriptFilesTest {
	@TempDir
	Path directory;

	@Test
	void groupsActualSharedFilesAcrossTypesOwnersAndCanonicalAndRelativeAliases() throws Exception {
		Path file = Files.createFile(directory.resolve("shared.groovy"));
		Path child = Files.createDirectory(directory.resolve("child"));
		File relative = Paths.get("").toAbsolutePath().relativize(file.toAbsolutePath()).toFile();
		List<RobotScriptCatalog.Script> scripts = Arrays.asList(script("controller", "robot", file.toFile()),
				script("cad", "body", child.resolve("../shared.groovy").toFile()), script("ik", "left", relative),
				script("ik", "right", file.toFile()));
		List<RobotScriptCatalog.ScriptFile> grouped = RobotScriptCatalog.resolveAndGroup(scripts,
				failure -> fail(failure));
		assertEquals(1, grouped.size());
		assertEquals(scripts, grouped.get(0).scripts);
		assertEquals(file.toFile().getCanonicalFile(), grouped.get(0).resolve());
	}

	@Test
	void groupsSymbolicLinks() throws Exception {
		Path file = Files.createFile(directory.resolve("shared.groovy"));
		Path alias = directory.resolve("symlink.groovy");
		try {
			Files.createSymbolicLink(alias, file);
		} catch (IOException | UnsupportedOperationException | SecurityException failure) {
			assumeTrue(false, "Symbolic links unavailable: " + failure);
		}
		assertAliasesGrouped(file, alias);
	}

	@Test
	void groupsHardLinks() throws Exception {
		Path file = Files.createFile(directory.resolve("shared.groovy"));
		Path alias = directory.resolve("hardlink.groovy");
		try {
			Files.createLink(alias, file);
		} catch (IOException | UnsupportedOperationException | SecurityException failure) {
			assumeTrue(false, "Hard links unavailable: " + failure);
		}
		assertAliasesGrouped(file, alias);
	}

	@Test
	void identicalContentsAndBasenamesInDifferentFilesRemainDistinct() throws Exception {
		Path first = Files.createFile(Files.createDirectory(directory.resolve("first")).resolve("solver.groovy"));
		Path second = Files.createFile(Files.createDirectory(directory.resolve("second")).resolve("solver.groovy"));
		List<RobotScriptCatalog.ScriptFile> grouped = RobotScriptCatalog.resolveAndGroup(
				Arrays.asList(script("ik", "left", first.toFile()), script("ik", "right", second.toFile())),
				failure -> fail(failure));
		assertEquals(2, grouped.size());
		assertEquals(first.toFile().getCanonicalFile(), grouped.get(0).resolve());
		assertEquals(second.toFile().getCanonicalFile(), grouped.get(1).resolve());
	}

	@Test
	void isolatesFailuresKeepsUnavailableReferencesAndAllowsRetry() throws Exception {
		File file = Files.createFile(directory.resolve("available.groovy")).toFile();
		AtomicBoolean failing = new AtomicBoolean(true);
		RobotScriptCatalog.Script retry = new RobotScriptCatalog.Script("cad", "body", Optional.of("remote.groovy"),
				Optional.of(() -> {
					if (failing.get())
						throw new IOException("Repository unavailable");
					return file;
				}));
		RobotScriptCatalog.Script missing = script("walking", "body", directory.resolve("missing.groovy").toFile());
		RobotScriptCatalog.Script nullFile = new RobotScriptCatalog.Script("ik", "arm", Optional.of("null.groovy"),
				Optional.of(() -> null));
		RobotScriptCatalog.Script unavailable = RobotScriptCatalog.git("ik", "other", null);
		List<Exception> errors = new ArrayList<>();
		List<RobotScriptCatalog.Script> scripts = Arrays.asList(retry, missing, nullFile, unavailable,
				script("controller", "robot", file));
		List<RobotScriptCatalog.ScriptFile> grouped = RobotScriptCatalog.resolveAndGroup(scripts, errors::add);
		assertEquals(5, grouped.size());
		assertEquals(3, errors.size());
		assertFalse(grouped.get(0).file.isPresent());
		assertTrue(grouped.get(0).canOpen());
		assertFalse(grouped.get(3).canOpen());
		assertEquals(file.getCanonicalFile(), grouped.get(4).resolve());
		failing.set(false);
		assertEquals(file, grouped.get(0).resolve());
		assertEquals(4, RobotScriptCatalog.resolveAndGroup(scripts, errors::add).size());
	}

	private static void assertAliasesGrouped(Path file, Path alias) {
		List<RobotScriptCatalog.ScriptFile> grouped = RobotScriptCatalog.resolveAndGroup(
				Arrays.asList(script("cad", "body", file.toFile()), script("walking", "robot", alias.toFile())),
				failure -> fail(failure));
		assertEquals(1, grouped.size());
		assertEquals(2, grouped.get(0).scripts.size());
	}

	private static RobotScriptCatalog.Script script(String type, String owner, File file) {
		return new RobotScriptCatalog.Script(type, owner, Optional.of(file.getPath()), Optional.of(() -> file));
	}
}
