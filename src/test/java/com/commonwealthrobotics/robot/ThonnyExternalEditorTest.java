package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.PluginType;
import com.neuronrobotics.bowlerstudio.scripting.IExternalEditor;
import com.neuronrobotics.bowlerstudio.scripting.JythonHelper;
import com.neuronrobotics.bowlerstudio.scripting.external.ThonnyExternalEditor;

class ThonnyExternalEditorTest {
	@TempDir
	Path directory;

	@Test
	void pluginSupportsPythonAndOpensIndividualScriptsWithoutShellParsing() throws Exception {
		ThonnyExternalEditor editor = new ThonnyExternalEditor();
		assertEquals(PluginType.THONNY, PluginType.fromString("Jython").get());
		assertEquals(PluginType.THONNY, PluginType.fromString("thonny").get());
		assertEquals("thonny", PluginType.THONNY.getKey());
		assertEquals(Collections.singletonList(JythonHelper.class), editor.getSupportedLangauge());
		File script = Files.createFile(directory.resolve("script ' & space.py")).toFile();
		ProcessBuilder command = ThonnyExternalEditor.prepareCommand("/tools/Thonny IDE/thonny", script,
				directory.resolve("profile"));
		assertEquals(Arrays.asList("/tools/Thonny IDE/thonny", script.getCanonicalPath()), command.command());
		assertEquals(directory.toFile().getCanonicalFile(), command.directory());
	}

	@Test
	void workingDirectoryIsTheLiteralFolderPathThonnyReadsFromItsIniFile() throws Exception {
		for (String name : Arrays.asList("firmware", "firmware ' quoted & 100% # ; =", "firmware Ω")) {
			File folder = Files.createDirectory(directory.resolve(name)).toFile();
			Path profile = Files.createTempDirectory(directory, "profile-");
			ThonnyExternalEditor.prepareCommand("thonny", folder, profile);
			java.util.List<String> settings = Files.readAllLines(profile.resolve("configuration.ini"),
					StandardCharsets.UTF_8);
			String prefix = "working_directory = ";
			java.util.List<String> paths = settings.stream().filter(line -> line.startsWith(prefix))
					.map(line -> line.substring(prefix.length())).collect(java.util.stream.Collectors.toList());
			assertEquals(Collections.singletonList(folder.getCanonicalPath()), paths);
		}
	}

	@Test
	void lineBreaksInFolderNamesAreRejectedBeforeWritingAnInvalidProfile() throws Exception {
		org.junit.jupiter.api.Assumptions.assumeFalse(System.getProperty("os.name").startsWith("Windows"));
		for (String name : Arrays.asList("firmware\nfolder", "firmware\rfolder")) {
			File folder = Files.createDirectory(directory.resolve(name)).toFile();
			Path profile = directory.resolve("unused-profile");
			assertThrows(java.io.IOException.class,
					() -> ThonnyExternalEditor.prepareCommand("thonny", folder, profile));
			assertFalse(Files.exists(profile));
		}
	}

	@Test
	void folderLaunchUsesResolvedExecutableEnvironmentAndProcessRunner() throws Exception {
		File executable = Files.createFile(directory.resolve("thonny executable")).toFile();
		File folder = Files.createDirectory(directory.resolve("Firmware ' & space")).toFile();
		Thread lifecycle = new Thread();
		ThonnyExternalEditor.Runtime runtime = mock(ThonnyExternalEditor.Runtime.class);
		when(runtime.executable(any(IExternalEditor.class))).thenReturn(executable);
		when(runtime.environment()).thenReturn(Collections.singletonMap("THONNY_TEST_SETTING", "enabled"));
		when(runtime.run(anyMap(), any(IExternalEditor.class), any(File.class), anyList())).thenReturn(lifecycle);
		Optional<Path> profile = Optional.empty();
		try {
			ThonnyExternalEditor editor = new ThonnyExternalEditor(runtime);
			assertSame(lifecycle, editor.openFolder(folder));
			ArgumentCaptor<Map> environment = ArgumentCaptor.forClass(Map.class);
			verify(runtime).executable(editor);
			verify(runtime).run(environment.capture(), eq(editor), eq(folder.getCanonicalFile()),
					eq(Collections.singletonList(executable.getAbsolutePath())));
			assertEquals("enabled", environment.getValue().get("THONNY_TEST_SETTING"));
			assertEquals(2, environment.getValue().size());
			profile = Optional.of(java.nio.file.Paths.get((String) environment.getValue().get("THONNY_USER_DIR")));
			String configuration = new String(Files.readAllBytes(profile.get().resolve("configuration.ini")),
					StandardCharsets.UTF_8);
			assertTrue(configuration.contains("single_instance = False"));
			assertTrue(configuration.contains("FilesView.visible = True"));
		} finally {
			if (profile.isPresent()) {
				Files.deleteIfExists(profile.get().resolve("configuration.ini"));
				Files.deleteIfExists(profile.get());
			}
		}
	}

	@Test
	void missingFoldersAreRejectedBeforeResolvingDownloads() {
		ThonnyExternalEditor.Runtime runtime = mock(ThonnyExternalEditor.Runtime.class);
		ThonnyExternalEditor editor = new ThonnyExternalEditor(runtime);
		assertThrows(java.io.IOException.class, () -> editor.openFolder(directory.resolve("missing").toFile()));
		verifyZeroInteractions(runtime);
	}

	@Test
	void unavailableExecutableDoesNotStartAProcess() {
		ThonnyExternalEditor.Runtime runtime = mock(ThonnyExternalEditor.Runtime.class);
		when(runtime.executable(any(IExternalEditor.class))).thenReturn(directory.resolve("missing-thonny").toFile());
		ThonnyExternalEditor editor = new ThonnyExternalEditor(runtime);
		assertThrows(java.io.IOException.class, () -> editor.openFolder(directory.toFile()));
		verify(runtime, never()).run(anyMap(), any(IExternalEditor.class), any(File.class), anyList());
	}
}
