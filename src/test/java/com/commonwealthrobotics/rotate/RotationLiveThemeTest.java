package com.commonwealthrobotics.rotate;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.BowlerStudio;

import javafx.animation.AnimationTimer;
import javafx.beans.binding.Bindings;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.SubScene;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.PhongMaterial;
import javafx.stage.Stage;

@Disabled("Opens a UI window")
class RotationLiveThemeTest extends JavaFxTest {
	@TempDir
	Path directory;

	@Test
	void themeSwitchRefreshesVisibleAndHiddenCircleOnPulses() throws Exception {
		String first = theme("first", 0xffff8000);
		String second = theme("second", 0xff00ffff);
		CompletableFuture<Void> completed = new CompletableFuture<>();
		FutureTask<Void> start = new FutureTask<>(() -> {
			RotationImageMesh visible = circle();
			RotationImageMesh hidden = circle();
			hidden.setVisible(false);
			Group root = new Group(new Group(visible, hidden));
			StackPane application = new StackPane(new SubScene(root, 100, 100));
			Bindings.bindContent(root.getStylesheets(), application.getStylesheets());
			application.getStylesheets().setAll(first);
			Stage stage = new Stage();
			stage.setScene(new Scene(application, 200, 200));
			stage.show();
			new AnimationTimer() {
				private int pulse;
				@Override
				public void handle(long now) {
					try {
						if (++pulse == 3) {
							assertColor(visible, 0x00ff8000);
							application.getStylesheets().setAll(second);
						} else if (pulse == 6) {
							assertColor(visible, 0x0000ffff);
							hidden.setVisible(true);
						} else if (pulse == 9) {
							assertColor(hidden, 0x0000ffff);
							stop();
							stage.close();
							completed.complete(null);
						}
					} catch (Throwable failure) {
						stop();
						stage.close();
						completed.completeExceptionally(failure);
					}
				}
			}.start();
		}, null);
		BowlerStudio.runLater(start);
		start.get(15, TimeUnit.SECONDS);
		completed.get(15, TimeUnit.SECONDS);
	}

	private RotationImageMesh circle() {
		RotationImageMesh result = new RotationImageMesh(0.5);
		result.getStyleClass().add("rotation-circle");
		return result;
	}

	private String theme(String name, int argb) throws Exception {
		Path folder = Files.createDirectory(directory.resolve(name));
		BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 2; y++)
			for (int x = 0; x < 2; x++)
				image.setRGB(x, y, argb);
		ImageIO.write(image, "png", folder.resolve("fullCircle.png").toFile());
		Path css = folder.resolve("theme.css");
		Files.write(css, ".rotation-circle { -fx-image: url('fullCircle.png'); }".getBytes(StandardCharsets.UTF_8));
		return css.toUri().toString();
	}

	private void assertColor(RotationImageMesh circle, int rgb) {
		assertNotNull(circle.getImage());
		assertEquals(rgb, circle.getImage().getPixelReader().getArgb(0, 0) & 0x00ffffff);
		PhongMaterial material = (PhongMaterial) circle.getSurface().getMaterial();
		assertEquals(rgb, material.getDiffuseMap().getPixelReader().getArgb(0, 0) & 0x00ffffff);
	}
}
