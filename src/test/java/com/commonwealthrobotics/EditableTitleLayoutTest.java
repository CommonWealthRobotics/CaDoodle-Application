package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.BowlerStudio;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

class EditableTitleLayoutTest {
	private static final String LONG_NAME = "LongPartNameThatMustTruncate";

	@BeforeAll
	static void startFx() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
		assertTrue(started.await(15, TimeUnit.SECONDS));
	}

	@Test
	void hiddenTitleControlsStopParticipatingInLayout() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				assertFalse(f.editor.isVisible());
				assertFalse(f.editor.isManaged());
				assertTrue(f.label.isManaged());
				assertTrue(f.rename.isManaged());
				for (Node node : Arrays.asList(f.editor, f.label, f.rename)) {
					node.setVisible(false);
					assertFalse(node.isManaged());
					node.setVisible(true);
					assertTrue(node.isManaged());
				}
			}
		});
	}

	@Test
	void computedTitleWidthDoesNotGrowWithNameOrEditorText() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				f.graphic.setPrefWidth(Region.USE_COMPUTED_SIZE);
				f.layout();
				double preferred = f.graphic.prefWidth(-1);
				f.label.setText(LONG_NAME);
				f.layout();
				assertEquals(preferred, f.graphic.prefWidth(-1), 1e-6);
				f.rename.fire();
				f.layout();
				assertEquals(preferred, f.graphic.prefWidth(-1), 1e-6);
				assertEquals(LONG_NAME, f.editor.getText());
			}
		});
	}

	@Test
	void longNameFitsAvailableSpaceWithoutShrinkingRenameButton() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				f.label.setText(LONG_NAME);
				f.layout();
				assertTrue(f.pane.getWidth() <= f.root.getWidth());
				assertTrue(f.label.getWidth() < f.label.prefWidth(-1));
				assertEquals(OverrunStyle.ELLIPSIS, f.label.getTextOverrun());
				assertTrue(f.rename.getWidth() >= f.rename.prefWidth(-1));
				assertEquals(LONG_NAME, f.label.getText());
				assertNotNull(f.label.getTooltip());
				assertEquals(LONG_NAME, f.label.getTooltip().getText());
				double withButton = f.label.getWidth();
				f.rename.setVisible(false);
				f.layout();
				assertTrue(f.label.getWidth() > withButton);
				f.label.setText("UpdatedName");
				assertEquals("UpdatedName", f.label.getTooltip().getText());
			}
		});
	}

	@Test
	void tightTitleLayoutsOnlyCompressTheNameOrEditor() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				f.label.setText(LONG_NAME);
				for (boolean editing : new boolean[]{false, true}) {
					if (editing)
						f.rename.fire();
					f.root.applyCss();
					double buttonWidth = f.rename.prefWidth(-1);
					f.graphic.resize(Math.ceil(buttonWidth) + f.graphic.getHgap() + 8, f.graphic.prefHeight(-1));
					f.graphic.layout();
					assertTrue(f.rename.getWidth() >= buttonWidth,
							"The Rename button must never shrink below its preferred width");
					Node name = editing ? f.editor : f.label;
					assertTrue(name.getLayoutBounds().getWidth() <= 8,
							"Only the name or editor should absorb the width shortage");
					assertTrue(name.localToScene(name.getBoundsInLocal()).getMaxX() <= f.rename
							.localToScene(f.rename.getBoundsInLocal()).getMinX());
				}
			}
		});
	}

	@Test
	void editingAndCommittingPreserveTheFullName() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture()) {
				f.label.setText(LONG_NAME);
				f.rename.fire();
				assertFalse(f.label.isManaged());
				assertTrue(f.editor.isManaged());
				assertTrue(f.rename.isDisabled());
				assertEquals(LONG_NAME, f.editor.getText());
				f.editor.setText("RenamedShape");
				f.editor.fireEvent(new ActionEvent());
				assertEquals("RenamedShape", f.label.getText());
				verify(f.session).setUserDefinedName("RenamedShape");
				assertTrue(f.label.isManaged());
				assertFalse(f.editor.isManaged());
				assertFalse(f.rename.isDisabled());
			}
		});
	}

	private static final class Fixture implements AutoCloseable {
		final MainController controller = mock(MainController.class, CALLS_REAL_METHODS);
		final SelectionSession session = mock(SelectionSession.class);
		final Label label = new Label("Shape");
		final Button rename = new Button("Rename");
		final TitledPane pane = new TitledPane();
		final StackPane root = new StackPane(pane);
		final GridPane graphic;
		final TextField editor;
		final Field labelField;
		final Object previousLabel;

		Fixture() throws Exception {
			labelField = field("label");
			previousLabel = labelField.get(null);
			labelField.set(null, label);
			field("renameBtn").set(controller, rename);
			field("session").set(controller, session);
			when(session.getCurrentStateSelected()).thenReturn(Collections.singletonList(mock(CSG.class)));
			controller.makeEditableTitle(pane);
			graphic = (GridPane) pane.getGraphic();
			editor = (TextField) graphic.lookup(".text-field");
			assertNotNull(editor);
			root.setStyle("-fx-font-size: 14pt");
			new Scene(root, 235, 200);
			root.resize(235, 200);
			layout();
		}

		void layout() {
			root.applyCss();
			root.layout();
		}

		@Override
		public void close() throws Exception {
			labelField.set(null, previousLabel);
		}
	}

	private static Field field(String name) throws Exception {
		Field field = MainController.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void onFx(CheckedRunnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private interface CheckedRunnable {
		void run() throws Exception;
	}
}
