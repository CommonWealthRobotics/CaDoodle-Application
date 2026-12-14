package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FormatScriptTest {

	@TempDir
	Path directory;

	@Test
	void updatesLocksBeforeFormatting() throws Exception {
		assertEquals(0, runScript(0, 0));
		assertEquals(Arrays.asList("--write-locks lockClasspath", "spotlessApply"),
				Files.readAllLines(directory.resolve("commands.log"), StandardCharsets.UTF_8));
	}

	@Test
	void lockFailureStopsFormattingAndPropagatesExitCode() throws Exception {
		assertEquals(23, runScript(23, 0));
		assertEquals(Collections.singletonList("--write-locks lockClasspath"),
				Files.readAllLines(directory.resolve("commands.log"), StandardCharsets.UTF_8));
	}

	@Test
	void formatterFailurePropagatesExitCode() throws Exception {
		assertEquals(42, runScript(0, 42));
		assertEquals(Arrays.asList("--write-locks lockClasspath", "spotlessApply"),
				Files.readAllLines(directory.resolve("commands.log"), StandardCharsets.UTF_8));
	}

	private int runScript(int lockExitCode, int formatterExitCode) throws Exception {
		Files.copy(Paths.get("format.sh"), directory.resolve("format.sh"));
		Path wrapper = directory.resolve("gradlew");
		String mock = "#!/bin/sh\n" + "printf '%s\\n' \"$*\" >> commands.log\n" + "case \"$*\" in\n"
				+ "  '--write-locks lockClasspath') exit " + lockExitCode + ";;\n" + "  'spotlessApply') exit "
				+ formatterExitCode + ";;\n" + "  *) exit 99;;\n" + "esac\n";
		Files.write(wrapper, mock.getBytes(StandardCharsets.UTF_8));
		assertTrue(wrapper.toFile().setExecutable(true), "Mock Gradle wrapper must be executable");
		Process process = new ProcessBuilder("sh", "format.sh").directory(directory.toFile()).inheritIO().start();
		return process.waitFor();
	}
}
