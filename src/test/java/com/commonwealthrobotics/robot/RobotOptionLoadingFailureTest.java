package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class RobotOptionLoadingFailureTest {
	@TempDir
	Path temporaryDirectory;
	private File previousWorkspace;
	private Path catalogDirectory;

	@BeforeEach
	void createOfflineCatalogRepository() throws Exception {
		previousWorkspace = ScriptingEngine.getWorkspace();
		ScriptingEngine.setWorkspace(temporaryDirectory.toFile());
		catalogDirectory = ScriptingEngine.getRepositoryCloneDirectory(ControllerOption.URL_OF_OPTIONS).toPath();
		Files.createDirectories(catalogDirectory);
		try (Git git = Git.init().setDirectory(catalogDirectory.toFile()).call()) {
			assertTrue(git.getRepository().getDirectory().isDirectory());
		}
	}

	@AfterEach
	void restoreWorkspace() {
		ScriptingEngine.setWorkspace(previousWorkspace);
	}

	enum Catalog {
		LIMBS("limbOptions.json", "[{\"name\":\"Recovered limb\"}]") {
			@Override
			List<?> load() throws Exception {
				return LimbOption.getOptions();
			}
		},
		CONTROLLERS("controllerOptions.json", "[{\"type\":\"Recovered controller\"}]") {
			@Override
			List<?> load() throws Exception {
				return ControllerOption.getOptions();
			}
		};

		final String fileName;
		final String validContent;

		Catalog(String fileName, String validContent) {
			this.fileName = fileName;
			this.validContent = validContent;
		}

		abstract List<?> load() throws Exception;
	}

	@ParameterizedTest
	@EnumSource(Catalog.class)
	void missingMetadataFileCanBeRetried(Catalog catalog) throws Exception {
		assertThrows(IOException.class, catalog::load);
		writeCatalog(catalog, catalog.validContent);
		assertRecovered(catalog);
	}

	@ParameterizedTest
	@EnumSource(Catalog.class)
	void malformedMetadataIsPropagatedAndCanBeRetried(Catalog catalog) throws Exception {
		writeCatalog(catalog, "[{\"name\":");
		assertThrows(JsonParseException.class, catalog::load);
		writeCatalog(catalog, catalog.validContent);
		assertRecovered(catalog);
	}

	@ParameterizedTest
	@EnumSource(Catalog.class)
	void nullCatalogIsRejectedAndCanBeRetried(Catalog catalog) throws Exception {
		writeCatalog(catalog, "null");
		assertThrows(IOException.class, catalog::load);
		writeCatalog(catalog, catalog.validContent);
		assertRecovered(catalog);
	}

	@ParameterizedTest
	@EnumSource(Catalog.class)
	void emptyFileIsRejected(Catalog catalog) throws Exception {
		writeCatalog(catalog, "");
		assertThrows(IOException.class, catalog::load);
	}

	@ParameterizedTest
	@EnumSource(Catalog.class)
	void emptyCatalogIsValid(Catalog catalog) throws Exception {
		writeCatalog(catalog, "[]");
		assertTrue(catalog.load().isEmpty());
	}

	@Test
	void controllerBuildRetriesFailedResourceLoad() {
		FailingImageController option = new FailingImageController();
		CaDoodleFile project = new CaDoodleFile();
		assertThrows(IllegalStateException.class, () -> option.build(project));
		assertThrows(IllegalStateException.class, () -> option.build(project));
		assertEquals(2, option.imageAttempts);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void failedPreviewRestoresProjectRobotRegistry(boolean existingTemporaryName) {
		CaDoodleFile project = new CaDoodleFile();
		MobileBaseBuilder existing = mock(MobileBaseBuilder.class);
		if (existingTemporaryName)
			project.getRobots().put("tmp", existing);
		FailingPreviewLimb option = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()
				.fromJson("{\"name\":\"Failed preview\",\"type\":\"leg\"}", FailingPreviewLimb.class);
		IllegalStateException failure = assertThrows(IllegalStateException.class, () -> option.build(project));
		assertEquals("Preview load failed", failure.getMessage());
		assertEquals(existingTemporaryName, project.getRobots().containsKey("tmp"));
		if (existingTemporaryName)
			assertSame(existing, project.getRobots().get("tmp"));
		assertEquals(existingTemporaryName ? 1 : 0, project.getRobots().size());
	}

	private static class FailingPreviewLimb extends LimbOption {
		@Override
		public ControllerFeatures getConsumes() {
			throw new IllegalStateException("Preview load failed");
		}
	}

	private static class FailingImageController extends ControllerOption {
		private int imageAttempts;

		@Override
		public File getImageFile() {
			imageAttempts++;
			throw new IllegalStateException("Image temporarily unavailable");
		}
	}

	private void writeCatalog(Catalog catalog, String content) throws IOException {
		Files.write(catalogDirectory.resolve(catalog.fileName), content.getBytes(StandardCharsets.UTF_8));
	}

	private void assertRecovered(Catalog catalog) throws Exception {
		List<?> options = catalog.load();
		assertEquals(1, options.size());
		if (catalog == Catalog.LIMBS)
			assertEquals("Recovered limb", ((LimbOption) options.get(0)).getName());
		else
			assertEquals("Recovered controller", ((ControllerOption) options.get(0)).getType());
	}
}
