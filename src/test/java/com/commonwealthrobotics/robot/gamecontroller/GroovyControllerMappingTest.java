package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class GroovyControllerMappingTest {
	@TempDir
	Path directory;

	private final CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);

	@Test
	void editsAtTheSamePathLoadFreshClassesAndMappingsAreIsolatedPerBase() throws Exception {
		MobileBase first = mock(MobileBase.class);
		MobileBase second = mock(MobileBase.class);
		File file = script(profile(2));
		try (ControllerMapping old = GroovyControllerMapping.load(file, first, database)) {
			Files.write(file.toPath(), profile(7).getBytes(StandardCharsets.UTF_8));
			try (ControllerMapping fresh = GroovyControllerMapping.load(file, second, database)) {
				old.onEvent("custom", 1);
				assertTrue(old.isMoving());
				assertFalse(fresh.isMoving());
				fresh.onEvent("custom", 3);
				old.run();
				fresh.run();
				ArgumentCaptor<TransformNR> command = ArgumentCaptor.forClass(TransformNR.class);
				verify(first).DriveArc(command.capture(), eq(.01));
				assertEquals(2, command.getValue().getX(), 1e-8);
				verify(second).DriveArc(command.capture(), eq(.01));
				assertEquals(21, command.getValue().getX(), 1e-8);
				old.reset();
				assertFalse(old.isMoving());
				assertTrue(fresh.isMoving());
			}
		}
		verify(first).stopDrive();
		verify(second).stopDrive();
	}

	@Test
	void repeatedLoadsOfSameFileAndBaseDoNotShareHeldInput() throws Exception {
		MobileBase base = mock(MobileBase.class);
		File file = script(profile(1));
		try (ControllerMapping first = GroovyControllerMapping.load(file, base, database);
				ControllerMapping second = GroovyControllerMapping.load(file, base, database)) {
			first.onEvent("custom", 1);
			assertTrue(first.isMoving());
			assertFalse(second.isMoving());
		}
		verify(base, times(2)).stopDrive();
	}

	@Test
	void missingFactoryDoesNotExecuteStandaloneBody() throws Exception {
		MobileBase base = mock(MobileBase.class);
		File file = script("args[0].connect(); throw new AssertionError('standalone body ran')");
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> GroovyControllerMapping.load(file, base, database));
		assertTrue(error.getMessage().contains("createControllerMapping"));
		verifyZeroInteractions(base);
	}

	@Test
	void factoryReceivesBaseArgsAndDatabaseWithoutRunningBody() throws Exception {
		MobileBase base = mock(MobileBase.class);
		String source = profile(1).replace("return new Profile(base: base)",
				"assert args[0].is(base); assert csgdb != null; return new Profile(base: base)");
		try (ControllerMapping mapping = GroovyControllerMapping.load(script(source), base, database)) {
			assertFalse(mapping.isMoving());
			verify(base, never()).connect();
		}
	}

	@Test
	void invalidCoreContractClosesFactoryCandidate() throws Exception {
		MobileBase base = mock(MobileBase.class);
		File file = script("class Invalid implements AutoCloseable { def base; void close() { base.stopDrive() } }\n"
				+ "def createControllerMapping(base) { new Invalid(base: base) }\n");
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> GroovyControllerMapping.load(file, base, database));
		assertTrue(error.getMessage().contains("IGameControlEvent"));
		verify(base).stopDrive();
	}

	@Test
	void missingResetAndInvalidMovingResultCloseFactoryCandidates() throws Exception {
		for (String source : new String[]{profile(1).replace("void reset() { value = 0 }", "void other() {}"),
				profile(1).replace("boolean isMoving() { value != 0 }", "def isMoving() { 'invalid' }")}) {
			MobileBase base = mock(MobileBase.class);
			File file = script(source);
			assertThrows(IllegalArgumentException.class, () -> GroovyControllerMapping.load(file, base, database));
			verify(base).stopDrive();
		}
	}

	@Test
	void factoryFailureIsReportedWithoutRunningBody() throws Exception {
		MobileBase base = mock(MobileBase.class);
		File file = script("def createControllerMapping(base) { throw new IllegalStateException('factory failed') }\n"
				+ "args[0].connect()\n");
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> GroovyControllerMapping.load(file, base, database));
		assertTrue(error.getMessage().contains("createControllerMapping"));
		verifyZeroInteractions(base);
	}

	@Test
	void factoryAssertionsAreReportedWithoutRunningTheStandaloneBody() throws Exception {
		MobileBase base = mock(MobileBase.class);
		File file = script(
				"def createControllerMapping(base) { assert false: 'factory assertion' }\n" + "args[0].connect()\n");
		assertThrows(IllegalArgumentException.class, () -> GroovyControllerMapping.load(file, base, database));
		verifyZeroInteractions(base);
	}

	@Test
	void closeIsIdempotentAndClosedMappingCannotDeliverInputOrTicks() throws Exception {
		MobileBase base = mock(MobileBase.class);
		ControllerMapping mapping = GroovyControllerMapping.load(script(profile(1)), base, database);
		mapping.onEvent("custom", 1);
		mapping.close();
		mapping.close();
		mapping.onEvent("custom", 2);
		mapping.run();
		mapping.reset();
		assertFalse(mapping.isMoving());
		verify(base).stopDrive();
		verifyNoMoreInteractions(base);
	}

	@Test
	void failingCandidateCleanupStillReportsContractFailure() throws Exception {
		MobileBase base = mock(MobileBase.class);
		doThrow(new IllegalStateException("stop failed")).when(base).stopDrive();
		File file = script(profile(1).replace("void reset() { value = 0 }", "void other() {}"));
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> GroovyControllerMapping.load(file, base, database));
		assertEquals(1, error.getSuppressed().length);
		verify(base).stopDrive();
	}

	private File script(String source) throws IOException {
		Path path = directory.resolve("launch.groovy");
		Files.write(path, source.getBytes(StandardCharsets.UTF_8));
		return path.toFile();
	}

	private String profile(int scale) {
		return "import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent\n"
				+ "import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR\n"
				+ "class Profile implements IGameControlEvent, Runnable, AutoCloseable {\n"
				+ "  def base; float value = 0\n" + "  void onEvent(String name, float input) { value = input }\n"
				+ "  void run() { base.DriveArc(new TransformNR(value * " + scale + ", 0, 0), 0.01d) }\n"
				+ "  void reset() { value = 0 }\n" + "  boolean isMoving() { value != 0 }\n"
				+ "  void close() { base.stopDrive() }\n" + "}\n"
				+ "def createControllerMapping(base) { return new Profile(base: base) }\n"
				+ "args[0].connect(); throw new AssertionError('standalone body ran')\n";
	}
}
