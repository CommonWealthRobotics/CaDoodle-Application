package com.commonwealthrobotics.rotate;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.BowlerStudio;

import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.SubScene;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.PhongMaterial;

class RotationImageMeshCssTest extends JavaFxTest {
	@TempDir
	Path directory;

	@Test
	void cssLoadsHighlightsRestoresAndChangesThemes() throws Exception {
		Path theme = directory.resolve("theme.css");
		for (String name : new String[]{"rotate.png", "rotateSelected.png", "fullCircle.png"}) {
			try (java.io.InputStream source = getClass().getResourceAsStream("/com/commonwealthrobotics/" + name)) {
				assertNotNull(source);
				Files.copy(source, directory.resolve(name));
			}
		}
		Files.write(theme,
				(".rotation-handle { -fx-image: url('fullCircle.png'); }\n"
						+ ".rotation-handle:highlighted { -fx-image: url('rotate.png'); }\n"
						+ ".rotation-circle { -fx-image: url('rotateSelected.png'); }\n")
						.getBytes(StandardCharsets.UTF_8));
		FutureTask<Void> task = new FutureTask<>(() -> {
			RotationImageMesh handle = new RotationImageMesh();
			RotationImageMesh circle = new RotationImageMesh(0.5);
			handle.getStyleClass().add("rotation-handle");
			circle.getStyleClass().add("rotation-circle");
			Group root = new Group(handle, circle);
			StackPane application = new StackPane(new SubScene(root, 100, 100));
			new Scene(application);
			Bindings.bindContent(root.getStylesheets(), application.getStylesheets());
			String defaults = getClass().getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm();
			application.getStylesheets().add(defaults);
			root.applyCss();
			assertImage(handle, "rotate.png");
			assertImage(circle, "fullCircle.png");
			PseudoClass highlighted = PseudoClass.getPseudoClass("highlighted");
			handle.pseudoClassStateChanged(highlighted, true);
			root.applyCss();
			assertImage(handle, "rotateSelected.png");
			handle.pseudoClassStateChanged(highlighted, false);
			root.applyCss();
			assertImage(handle, "rotate.png");

			application.getStylesheets().setAll(theme.toUri().toString());
			root.applyCss();
			assertImage(handle, "fullCircle.png");
			assertImage(circle, "rotateSelected.png");
			handle.pseudoClassStateChanged(highlighted, true);
			root.applyCss();
			assertImage(handle, "rotate.png");
			handle.pseudoClassStateChanged(highlighted, false);
			root.applyCss();
			assertImage(handle, "fullCircle.png");
			application.getStylesheets().setAll(defaults);
			root.applyCss();
			assertImage(handle, "rotate.png");
			assertImage(circle, "fullCircle.png");
		}, null);
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static void assertImage(RotationImageMesh mesh, String name) {
		Image image = mesh.getImage();
		assertNotNull(image);
		assertFalse(image.isError());
		assertTrue(image.getUrl().endsWith("/" + name), image.getUrl());
		assertTrue(image.getWidth() > 0);
		assertNotNull(image.getPixelReader());
		PhongMaterial material = (PhongMaterial) mesh.getSurface().getMaterial();
		assertNotNull(material.getDiffuseMap());
		assertSame(material.getDiffuseMap(), material.getSelfIlluminationMap());
		assertEquals(image.getWidth(), material.getDiffuseMap().getWidth());
	}
}
