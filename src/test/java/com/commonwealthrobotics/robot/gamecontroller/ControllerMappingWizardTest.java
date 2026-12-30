package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;

import com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.List;
import java.util.stream.Collectors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javafx.animation.Animation;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Circle;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@Disabled("Opens a UI window")
class ControllerMappingWizardTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static <T> T field(ControllerMappingWizard wizard, String name, Class<T> type) {
		try {
			Field field = ControllerMappingWizard.class.getDeclaredField(name);
			field.setAccessible(true);
			return type.cast(field.get(wizard));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void writePreview(Stage stage) {
		javafx.scene.image.WritableImage image = stage.getScene().snapshot(null);
		java.awt.image.BufferedImage png = new java.awt.image.BufferedImage((int) image.getWidth(),
				(int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < png.getHeight(); y++) {
			for (int x = 0; x < png.getWidth(); x++) {
				png.setRGB(x, y, image.getPixelReader().getArgb(x, y));
			}
		}
		try {
			java.nio.file.Path output = java.nio.file.Paths.get("build", "controller-wizard-preview.png");
			java.nio.file.Files.createDirectories(output.getParent());
			assertTrue(javax.imageio.ImageIO.write(png, "png", output.toFile()));
		} catch (java.io.IOException failure) {
			throw new java.io.UncheckedIOException(failure);
		}
	}

	private static Button resetButton(Stage stage) {
		HBox buttons = (HBox) ((BorderPane) stage.getScene().getRoot()).getBottom();
		return (Button) buttons.getChildren().get(0);
	}

	@Test
	void mappingAnnotationsStayAbovePreviewWithoutTakingInput() throws Exception {
		onFx(() -> {
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				Stage stage = field(wizard, "stage", Stage.class);
				Pane host = (Pane) stage.getScene().lookup("#controllerHost");
				Pane leaders = (Pane) stage.getScene().lookup("#mappingLeaders");
				assertTrue(leaders.isMouseTransparent());
				assertTrue(host.getChildren().indexOf(leaders) > host.getChildren()
						.indexOf(stage.getScene().lookup("#previewHost")));
				for (String id : new String[]{"selectButton", "startButton", "yButton", "xButton", "leftBumper"}) {
					TextField input = (TextField) stage.getScene().lookup("#" + id);
					javafx.scene.layout.VBox group = (javafx.scene.layout.VBox) input.getParent();
					javafx.scene.control.Label label = (javafx.scene.control.Label) group.getChildren().get(0);
					assertSame(input, label.getLabelFor());
					assertTrue(label.getBoundsInParent().getMaxY() <= input.getBoundsInParent().getMinY());
					assertTrue(host.getChildren().indexOf(group) > host.getChildren().indexOf(leaders));
				}
				TextField vertical = (TextField) stage.getScene().lookup("#directionVertical");
				TextField horizontal = (TextField) stage.getScene().lookup("#directionHorizontal");
				assertTrue(horizontal.getParent().getLayoutX() < vertical.getParent().getLayoutX());
			} finally {
				wizard.close();
			}
		});
	}

	@Test
	void startupIndicatesOnlyTheActiveMappingAndPreviewButtonsCannotTakeFocus() throws Exception {
		onFx(() -> {
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				FxmlJogWidget preview = field(wizard, "preview", FxmlJogWidget.class);
				Stage stage = field(wizard, "stage", Stage.class);
				String active = field(wizard, "capture", ControllerMappingCapture.class).currentControl().get();
				List<TextField> highlighted = stage.getScene().getRoot().lookupAll(".text-field").stream()
						.filter(node -> PersistantControllerMap.getDefaultMaps().contains(node.getAccessibleText()))
						.map(node -> (TextField) node).filter(input -> !input.getStyle().isEmpty())
						.collect(Collectors.toList());
				assertEquals(1, highlighted.size());
				assertEquals(active, highlighted.get(0).getAccessibleText());
				for (javafx.scene.Node node : preview.getControllerBody().lookupAll(".button")) {
					assertFalse(node.isFocusTraversable(), node.getId());
					assertFalse(node.isFocused(), node.getId());
					assertEquals(1, node.getOpacity(), node.getId());
				}
				field(wizard, "animation", Timeline.class).jumpTo(Duration.millis(850));
				Circle left = (Circle) ((Pane) preview.getNode().lookup("#leftStick")).getChildren().get(1);
				Circle right = (Circle) ((Pane) preview.getNode().lookup("#rightStick")).getChildren().get(1);
				assertEquals(0, left.getTranslateX());
				assertTrue(left.getTranslateY() > 0);
				assertEquals(0, right.getTranslateX());
				assertEquals(0, right.getTranslateY());
				writePreview(stage);
			} finally {
				wizard.close();
			}
		});
	}

	@Test
	void unrelatedHostStylesDoNotReplaceControllerStyles() throws Exception {
		java.nio.file.Path custom = java.nio.file.Files.createTempFile("controller-host-", ".css");
		java.nio.file.Files.write(custom, java.util.Collections.singletonList(".root { -fx-font-size: 14px; }"));
		try {
			onFx(() -> {
				Stage owner = new Stage();
				owner.setScene(new javafx.scene.Scene(new Pane()));
				String customUrl = custom.toUri().toString();
				owner.getScene().getStylesheets().add(customUrl);
				owner.show();
				ControllerMappingWizard wizard = ControllerMappingWizard.show(owner, "Test controller", mapping -> {
				}, () -> {
				});
				try {
					List<String> styles = field(wizard, "stage", Stage.class).getScene().getStylesheets();
					assertTrue(styles.contains(
							getClass().getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm()));
					assertTrue(styles.contains(customUrl));
				} finally {
					wizard.close();
					owner.close();
				}
			});
		} finally {
			java.nio.file.Files.deleteIfExists(custom);
		}
	}

	@Test
	void popupInheritsStylesAttachedToApplicationRoot() throws Exception {
		onFx(() -> {
			Stage owner = new Stage();
			Pane applicationRoot = new Pane();
			String stylesheet = getClass().getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm();
			applicationRoot.getStylesheets().add(stylesheet);
			owner.setScene(new javafx.scene.Scene(applicationRoot));
			owner.show();
			ControllerMappingWizard wizard = ControllerMappingWizard.show(owner, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				assertTrue(field(wizard, "stage", Stage.class).getScene().getStylesheets().contains(stylesheet));
			} finally {
				wizard.close();
				owner.close();
			}
		});
	}

	@Test
	void fxmlLoadsAllFieldsAndClosingWindowStopsAnimationAndCancelsOnce() throws Exception {
		onFx(() -> {
			AtomicInteger cancelled = new AtomicInteger();
			AtomicInteger saved = new AtomicInteger();
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller",
					mapping -> saved.incrementAndGet(), cancelled::incrementAndGet);
			Stage stage = field(wizard, "stage", Stage.class);
			Timeline animation = field(wizard, "animation", Timeline.class);
			try {
				assertTrue(stage.isShowing());
				List<TextField> mappingFields = stage.getScene().getRoot().lookupAll(".text-field").stream()
						.filter(node -> PersistantControllerMap.getDefaultMaps().contains(node.getAccessibleText()))
						.map(node -> (TextField) node).collect(Collectors.toList());
				assertEquals(PersistantControllerMap.getDefaultMaps().size(), mappingFields.size());
				mappingFields.forEach(input -> {
					assertFalse(input.isEditable());
					assertTrue(input.isMouseTransparent());
				});
				Button save = (Button) stage.getScene().lookup("#save");
				assertTrue(save.isDisabled());
				save.fire();
				assertEquals(0, saved.get());
				assertEquals(Animation.Status.RUNNING, animation.getStatus());
				assertEquals(Animation.INDEFINITE, animation.getCycleCount());
				stage.close();
				assertEquals(Animation.Status.STOPPED, animation.getStatus());
				assertTrue(animation.getKeyFrames().isEmpty());
				assertEquals(1, cancelled.get());
				wizard.close();
				wizard.accept("late", 1);
				assertEquals(1, cancelled.get());
				assertEquals(0, saved.get());
				assertTrue(field(wizard, "capture", ControllerMappingCapture.class).mappings().isEmpty());
			} finally {
				wizard.close();
			}
		});
	}

	@Test
	void seededInputAdvancesAnimationOnlyAfterReleaseAndResetRestartsFirstStep() throws Exception {
		onFx(() -> {
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				Timeline animation = field(wizard, "animation", Timeline.class);
				ControllerMappingCapture capture = field(wizard, "capture", ControllerMappingCapture.class);
				FxmlJogWidget preview = field(wizard, "preview", FxmlJogWidget.class);
				Pane stick = (Pane) preview.getNode().lookup("#leftStick");
				Circle knob = (Circle) stick.getChildren().get(1);
				wizard.seedBaseline("trigger", -1);
				wizard.accept("trigger", -1);
				assertTrue(capture.mappings().isEmpty());
				wizard.accept("trigger", 1);
				assertEquals("l-joy-up-down", capture.currentControl().get());
				wizard.accept("trigger", 0);
				assertEquals("l-joy-up-down", capture.currentControl().get());
				wizard.accept("trigger", -1);
				assertEquals("l-joy-left-right", capture.currentControl().get());
				animation.jumpTo(Duration.millis(850));
				assertEquals(0, knob.getTranslateY(), 0.001);
				assertTrue(knob.getTranslateX() > 0);
				resetButton(field(wizard, "stage", Stage.class)).fire();
				assertTrue(capture.mappings().isEmpty());
				assertEquals("l-joy-up-down", capture.currentControl().get());
				assertEquals(Animation.Status.RUNNING, animation.getStatus());
				animation.jumpTo(Duration.millis(850));
				assertEquals(0, knob.getTranslateX(), 0.001);
				assertTrue(knob.getTranslateY() > 0);
				wizard.close();
				assertEquals(0, knob.getTranslateX(), 0.001);
				assertEquals(0, knob.getTranslateY(), 0.001);
			} finally {
				wizard.close();
			}
		});
	}

	@Test
	void completeMappingStopsAnimationAndSavesExactlyOnce() throws Exception {
		AtomicReference<ControllerMappingWizard> reference = new AtomicReference<>();
		AtomicReference<Map<String, String>> saved = new AtomicReference<>();
		AtomicInteger saveCalls = new AtomicInteger();
		AtomicInteger cancelled = new AtomicInteger();
		onFx(() -> reference.set(ControllerMappingWizard.show(null, "Test controller", mapping -> {
			saved.set(mapping);
			saveCalls.incrementAndGet();
		}, cancelled::incrementAndGet)));
		ControllerMappingWizard wizard = reference.get();
		try {
			for (int i = 0; i < PersistantControllerMap.getDefaultMaps().size(); i++) {
				final String raw = "raw-" + i;
				final String canonical = PersistantControllerMap.getDefaultMaps().get(i);
				onFx(() -> {
					if ("analog-trig".equals(canonical)) {
						FxmlJogWidget preview = field(wizard, "preview", FxmlJogWidget.class);
						Timeline animation = field(wizard, "animation", Timeline.class);
						for (int millis : new int[]{225, 450, 675}) {
							animation.jumpTo(Duration.millis(millis));
							assertTrue(preview.getNode().lookup("#rt").getOpacity() < 1,
									"RT must flash during trigger mapping");
							for (javafx.scene.Node button : preview.getControllerBody().lookupAll(".button")) {
								if (!"rt".equals(button.getId()))
									assertEquals(1, button.getOpacity(), 0.001, button.getId() + " must stay neutral");
							}
						}
						animation.jumpTo(Duration.millis(900));
						assertEquals(1, preview.getNode().lookup("#rt").getOpacity(), 0.001);
					}
					wizard.accept(raw, 1);
					wizard.accept(raw, 0);
				});
				// Wait outside JavaFX for the model's 100 ms release-settle interval.
				Thread.sleep(120);
			}
			onFx(() -> {
				Stage stage = field(wizard, "stage", Stage.class);
				Timeline animation = field(wizard, "animation", Timeline.class);
				assertEquals(Animation.Status.STOPPED, animation.getStatus());
				assertTrue(animation.getKeyFrames().isEmpty());
				FxmlJogWidget preview = field(wizard, "preview", FxmlJogWidget.class);
				for (String id : new String[]{"lt", "rt", "lb", "rb", "x", "y", "a", "b", "start", "select"})
					assertEquals(1, preview.getNode().lookup("#" + id).getOpacity(), 0.001);
				Button save = (Button) stage.getScene().lookup("#save");
				assertFalse(save.isDisabled());
				save.fire();
				save.fire();
				assertFalse(stage.isShowing());
				assertEquals(1, saveCalls.get());
				assertEquals(0, cancelled.get());
				assertEquals(PersistantControllerMap.getDefaultMaps().size(), saved.get().size());
			});
		} finally {
			wizard.close();
			onFx(() -> assertEquals(Animation.Status.STOPPED, field(wizard, "animation", Timeline.class).getStatus()));
		}
	}

	@Test
	void offThreadEventsAndCloseAreSerializedOnJavaFx() throws Exception {
		AtomicReference<ControllerMappingWizard> reference = new AtomicReference<>();
		AtomicInteger cancelled = new AtomicInteger();
		onFx(() -> reference.set(ControllerMappingWizard.show(null, "Test controller", mapping -> {
		}, () -> {
			assertTrue(Platform.isFxApplicationThread());
			cancelled.incrementAndGet();
		})));
		ControllerMappingWizard wizard = reference.get();
		wizard.seedBaseline("trigger", 1);
		wizard.accept("trigger", 1);
		wizard.accept("trigger", -1);
		wizard.accept("trigger", 1);
		wizard.close();
		wizard.close();
		onFx(() -> {
			assertEquals(1, cancelled.get());
			assertEquals("trigger",
					field(wizard, "capture", ControllerMappingCapture.class).mappings().get("l-joy-up-down"));
			assertFalse(field(wizard, "stage", Stage.class).isShowing());
		});
	}
}
