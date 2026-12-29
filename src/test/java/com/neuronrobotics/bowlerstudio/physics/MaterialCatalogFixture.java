package com.neuronrobotics.bowlerstudio.physics;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.jgit.api.Git;

import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;

public final class MaterialCatalogFixture {
	private MaterialCatalogFixture() {
	}

	public static void install() throws Exception {
		Path catalog = ScriptingEngine
				.getRepositoryCloneDirectory("https://github.com/madhephaestus/CaDoodle-Example-Objects.git").toPath();
		Files.createDirectories(catalog);
		try (Git git = Git.init().setDirectory(catalog.toFile()).call()) {
			Files.write(catalog.resolve("materials_density.json"),
					("{\"FDM\":{\"PLA\":{\"density_g_cm3\":1.24}," + "\"20\":{\"effective_density_multiplier\":0.35}}}")
							.getBytes(StandardCharsets.UTF_8));
		}
	}
}
