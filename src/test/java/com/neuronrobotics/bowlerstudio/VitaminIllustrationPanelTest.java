package com.neuronrobotics.bowlerstudio;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.VitaminDocumentation.View;
import com.neuronrobotics.bowlerstudio.VitaminIllustrationLoader.Documentation;
import com.neuronrobotics.bowlerstudio.VitaminIllustrationLoader.Illustration;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;

class VitaminIllustrationPanelTest extends JavaFxTest {
	@Test
	void missingViewDoesNotHideOtherViewsAndRepeatedTypeReusesImages() throws Exception {
		onFx(() -> {
			List<Runnable> requests = new ArrayList<>();
			AtomicInteger loads = new AtomicInteger();
			Image image = new WritableImage(200, 160);
			VitaminIllustrationPanel panel = new VitaminIllustrationPanel(type -> {
				loads.incrementAndGet();
				return documentation("sample", image);
			}, requests::add, Runnable::run);
			panel.showType("part");
			assertEquals(1, requests.size());
			assertNull(panel.thumbnail(View.TOP).getImage());
			requests.remove(0).run();
			assertSame(image, panel.thumbnail(View.TOP).getImage());
			assertSame(image, panel.thumbnail(View.FRONT).getImage());
			assertSame(image, panel.thumbnail(View.ISOMETRIC).getImage());
			assertNull(panel.thumbnail(View.LEFT).getImage());
			assertFalse(panel.status(View.LEFT).isEmpty());
			assertTrue(panel.caption().contains("sample"));
			panel.showType("part");
			assertEquals(1, loads.get());
			assertTrue(requests.isEmpty());
		});
	}

	@Test
	void staleSuccessAndFailureCannotOverwriteNewType() throws Exception {
		onFx(() -> {
			List<Runnable> requests = new ArrayList<>();
			Image oldImage = new WritableImage(10, 10);
			Image newImage = new WritableImage(20, 20);
			VitaminIllustrationPanel panel = new VitaminIllustrationPanel(type -> {
				if (type.equals("broken"))
					throw new IllegalStateException("fixture failure");
				return documentation(type, type.equals("old") ? oldImage : newImage);
			}, requests::add, Runnable::run);
			panel.showType("old");
			panel.showType("broken");
			panel.showType("new");
			requests.get(2).run();
			requests.get(0).run();
			requests.get(1).run();
			assertSame(newImage, panel.thumbnail(View.TOP).getImage());
			assertTrue(panel.caption().contains("new"));
		});
	}

	@Test
	void hoverUsesLargerViewAndClosesOnTypeChangeAndWindowHide() throws Exception {
		onFx(() -> {
			Image image = new WritableImage(200, 200);
			VitaminIllustrationPanel panel = new VitaminIllustrationPanel(type -> documentation(type, image),
					Runnable::run, Runnable::run);
			Stage stage = new Stage();
			try {
				stage.setScene(new Scene(panel, 300, 450));
				stage.show();
				panel.showType("first");
				panel.showEnlarged(View.TOP);
				assertTrue(panel.isPreviewShowing());
				assertSame(image, panel.enlargedImage().getImage());
				assertTrue(panel.enlargedImage().getFitWidth() > panel.thumbnail(View.TOP).getFitWidth());
				panel.showType("second");
				assertFalse(panel.isPreviewShowing());
				panel.showEnlarged(View.LEFT);
				assertFalse(panel.isPreviewShowing());
				panel.showEnlarged(View.FRONT);
				assertTrue(panel.isPreviewShowing());
				stage.hide();
				assertFalse(panel.isPreviewShowing());
			} finally {
				stage.close();
			}
		});
	}

	@Test
	void cancellingPendingRequestPreventsItsResultFromAppearing() throws Exception {
		onFx(() -> {
			List<Runnable> requests = new ArrayList<>();
			VitaminIllustrationPanel panel = new VitaminIllustrationPanel(
					type -> documentation(type, new WritableImage(10, 10)), requests::add, Runnable::run);
			panel.showType("part");
			panel.cancel();
			requests.get(0).run();
			assertNull(panel.thumbnail(View.TOP).getImage());
		});
	}

	private static Documentation documentation(String size, Image image) {
		Map<String, Object> metadata = new HashMap<>();
		metadata.put("illustrationSize", size);
		Map<View, Illustration> images = new EnumMap<>(View.class);
		for (View view : View.values())
			images.put(view,
					view == View.LEFT ? Illustration.unavailable("Image unavailable") : Illustration.available(image));
		return new Documentation(metadata, images);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
