package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.scripting.MacPackageExtractor;
import com.neuronrobotics.bowlerstudio.scripting.PackageInstallerCommand;
import com.neuronrobotics.bowlerstudio.scripting.PythonWheelInstaller;

class EditorPackageInstallerTest {
	@TempDir
	Path directory;

	@Test
	void macPackageIsExpandedWithoutRunningAnInstallerOrCreatingItsDestination() throws Exception {
		Path archive = Files.createFile(directory.resolve("Thonny ' & space.pkg"));
		Path target = directory.resolve("new parent/Thonny IDE");
		List<List<String>> commands = new ArrayList<>();
		new MacPackageExtractor(command -> {
			commands.add(new ArrayList<>(command));
			assertTrue(Files.isDirectory(target.getParent()));
			assertFalse(Files.exists(target));
			return 0;
		}).extract(archive, target);
		assertEquals(Arrays.asList(Arrays.asList("pkgutil", "--expand-full", archive.toAbsolutePath().toString(),
				target.toAbsolutePath().toString())), commands);
	}

	@Test
	void wheelUsesSystemTkThenAnIsolatedEnvironmentWithLiteralPathArguments() throws Exception {
		Path wheel = Files.createFile(directory.resolve("Thonny ' & space.whl"));
		Path target = directory.resolve("new parent/Thonny IDE");
		List<List<String>> commands = new ArrayList<>();
		new PythonWheelInstaller(command -> {
			commands.add(new ArrayList<>(command));
			if (commands.size() == 2) {
				assertTrue(Files.isDirectory(target.getParent()));
				assertFalse(Files.exists(target));
			}
			return 0;
		}).install(wheel, target);
		assertEquals(Arrays.asList(Arrays.asList("python3", "-c", "import tkinter"),
				Arrays.asList("python3", "-m", "venv", target.toAbsolutePath().toString()),
				Arrays.asList(target.toAbsolutePath().resolve("bin/python").toString(), "-m", "pip", "install",
						wheel.toAbsolutePath().toString())),
				commands);
	}

	@Test
	void eachWheelFailureStopsTheRemainingStepsAndExplainsTheFailedPrerequisite() throws Exception {
		Path wheel = Files.createFile(directory.resolve("editor.whl"));
		String[] descriptions = {"tkinter", "venv and ensurepip", "wheel installation"};
		for (int step = 1; step <= 3; step++) {
			int failingStep = step;
			List<List<String>> commands = new ArrayList<>();
			PythonWheelInstaller installer = new PythonWheelInstaller(command -> {
				commands.add(command);
				return commands.size() == failingStep ? 17 : 0;
			});
			IOException failure = assertThrows(IOException.class,
					() -> installer.install(wheel, directory.resolve("venv")));
			assertEquals(step, commands.size());
			assertTrue(failure.getMessage().contains(descriptions[step - 1]));
			assertTrue(failure.getMessage().contains("exit code 17"));
		}
	}

	@Test
	void packageCommandFailureIsNotTreatedAsSuccessfulExtraction() throws Exception {
		Path archive = Files.createFile(directory.resolve("editor.pkg"));
		IOException failure = assertThrows(IOException.class,
				() -> new MacPackageExtractor(command -> 9).extract(archive, directory.resolve("expanded")));
		assertTrue(failure.getMessage().contains("pkgutil"));
		assertTrue(failure.getMessage().contains("exit code 9"));
	}

	@Test
	void missingProgramsKeepTheirCauseAndExplainRequiredTools() throws Exception {
		Path archive = Files.createFile(directory.resolve("editor.pkg"));
		Path wheel = Files.createFile(directory.resolve("editor.whl"));
		IOException missing = new IOException("program not found");
		PackageInstallerCommand runner = command -> {
			throw missing;
		};
		IOException macFailure = assertThrows(IOException.class,
				() -> new MacPackageExtractor(runner).extract(archive, directory.resolve("expanded")));
		IOException pythonFailure = assertThrows(IOException.class,
				() -> new PythonWheelInstaller(runner).install(wheel, directory.resolve("venv")));
		assertSame(missing, macFailure.getCause());
		assertSame(missing, pythonFailure.getCause());
		assertTrue(macFailure.getMessage().contains("pkgutil"));
		assertTrue(pythonFailure.getMessage().contains("python3 with Tk"));
	}

	@Test
	void invalidArchivesAndExistingDestinationsNeverStartProcesses() throws Exception {
		PackageInstallerCommand runner = command -> {
			fail("Invalid input must not launch a process");
			return 0;
		};
		MacPackageExtractor extractor = new MacPackageExtractor(runner);
		PythonWheelInstaller installer = new PythonWheelInstaller(runner);
		Path target = directory.resolve("destination");
		Path missing = directory.resolve("missing");
		assertThrows(IOException.class, () -> extractor.extract(missing, target));
		assertThrows(IOException.class, () -> installer.install(missing, target));
		assertThrows(IOException.class, () -> extractor.extract(directory, target));
		assertThrows(IOException.class, () -> installer.install(directory, target));
		Path archive = Files.createFile(directory.resolve("archive"));
		Files.createDirectory(target);
		assertThrows(IOException.class, () -> extractor.extract(archive, target));
		assertThrows(IOException.class, () -> installer.install(archive, target));
		Files.delete(target);
		Files.createFile(target);
		assertThrows(IOException.class, () -> extractor.extract(archive, target));
		assertThrows(IOException.class, () -> installer.install(archive, target));
	}

	@Test
	void interruptionPropagatesWithoutStartingFurtherWheelSteps() throws Exception {
		Path wheel = Files.createFile(directory.resolve("editor.whl"));
		for (int step = 1; step <= 3; step++) {
			int interruptedStep = step;
			List<List<String>> commands = new ArrayList<>();
			InterruptedException interrupted = new InterruptedException("cancelled");
			PythonWheelInstaller installer = new PythonWheelInstaller(command -> {
				commands.add(command);
				if (commands.size() == interruptedStep) {
					throw interrupted;
				}
				return 0;
			});
			assertSame(interrupted, assertThrows(InterruptedException.class,
					() -> installer.install(wheel, directory.resolve("venv"))));
			assertEquals(step, commands.size());
		}
	}

	@Test
	void packageInterruptionPropagatesToTheCaller() throws Exception {
		Path archive = Files.createFile(directory.resolve("editor.pkg"));
		InterruptedException interrupted = new InterruptedException("cancelled");
		MacPackageExtractor extractor = new MacPackageExtractor(command -> {
			throw interrupted;
		});
		assertSame(interrupted, assertThrows(InterruptedException.class,
				() -> extractor.extract(archive, directory.resolve("expanded"))));
	}
}
