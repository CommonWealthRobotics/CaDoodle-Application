package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICaDoodleStateUpdate;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;

class TimelineNavigationTest extends JavaFxTest {
	@Test
	void modelUpdateRefreshesMarkerWithoutSelectionWorkAndPreservesBaseClasses() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.thumbnail(0);
			f.thumbnail(1);
			f.thumbnail(2);
			for (int index : new int[]{1, 3, 2, 1, 1, 0}) {
				f.current.set(index);
				f.listener.onUpdate(Collections.emptyList(), f.operations.get(0), f.file);
				f.assertMarker(index - 1);
			}
			verifyZeroInteractions(f.session);
			f.manager.updateSelected(new LinkedHashSet<>());
			f.assertMarker(-1);
		});
	}

	@Test
	void initializationReattachesTheTimelineAfterTheHostClearsPlaceholders() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			for (int i = 0; i < f.operations.size(); i++)
				f.thumbnail(i);
			GridPane original = f.grid();
			f.base.getChildren().clear();
			f.listener.onRegenerateDone();
			assertSame(original, f.grid());
			f.assertMarker(f.current.get() - 1);
		});
	}

	@Test
	void newEndStepsScrollIntoViewWithoutMovingTheViewportOnUndo() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.scroll.setHvalue(0.2);
			for (int i = 0; i < f.operations.size(); i++)
				f.thumbnail(i);
			assertEquals(1, f.scroll.getHvalue(), 1e-8);
			f.scroll.setHvalue(0.35);
			f.current.set(1);
			f.listener.onUpdate(Collections.emptyList(), f.operations.get(0), f.file);
			assertEquals(0.35, f.scroll.getHvalue(), 1e-8);
			f.operations.add(mock(MoveCenter.class));
			f.current.set(f.operations.size());
			f.thumbnail(f.operations.size() - 1);
			assertEquals(1, f.scroll.getHvalue(), 1e-8);
		});
	}

	@Test
	void internalReplayUpdatesDoNotMoveIndicatorUntilRegenerationCompletes() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			for (int i = 0; i < 3; i++)
				f.thumbnail(i);
			f.assertMarker(2);
			when(f.file.isRegenerating()).thenReturn(true);
			f.current.set(1);
			f.listener.onUpdate(Collections.emptyList(), f.operations.get(0), f.file);
			f.manager.updateSelected(new LinkedHashSet<>());
			f.assertMarker(2);
			f.current.set(2);
			when(f.file.isRegenerating()).thenReturn(false);
			f.listener.onRegenerateDone();
			f.assertMarker(1);
			when(f.file.isInitialized()).thenReturn(false);
			f.current.set(1);
			f.listener.onUpdate(Collections.emptyList(), f.operations.get(0), f.file);
			f.assertMarker(1);
		});
	}

	@Test
	void twoInsertionsRelabelRetainedStepsAndClicksUseTheirDisplayedIndex() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			for (int i = 0; i < 3; i++)
				f.thumbnail(i);
			ButtonWithOverlayImage retained = f.button(1);
			String operationLabel = retained.getText().substring(retained.getText().indexOf(":") + 1);
			f.operations.add(0, mock(MoveCenter.class));
			f.operations.add(1, mock(MoveCenter.class));
			f.thumbnail(0);
			f.thumbnail(1);
			f.listener.onRegenerateDone();
			assertSame(retained, f.button(3));
			f.click(3, true, MouseButton.PRIMARY);
			assertEquals(3, f.requested.get(0).intValue());
			assertEquals("4:" + operationLabel, retained.getText());
			for (int i = 0; i < f.operations.size(); i++) {
				assertEquals((i + 1) + ":" + operationLabel, f.button(i).getText());
				f.click(i, false, MouseButton.PRIMARY);
				assertEquals(i, f.requested.get(f.requested.size() - 1).intValue());
			}
		});
	}

	@Test
	void repeatedOperationOccurrencesKeepSeparateButtonsAndIndicesAfterInsertions() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.operations.set(2, f.operations.get(0));
			f.thumbnail(2);
			f.thumbnail(0);
			f.thumbnail(1);
			f.thumbnail(2);
			assertEquals(3, f.grid().getChildren().size());
			ButtonWithOverlayImage first = f.button(0);
			ButtonWithOverlayImage second = f.button(2);
			assertNotSame(first, second);
			for (int index : new int[]{2, 0}) {
				f.click(index, true, MouseButton.PRIMARY);
				assertEquals(index, f.requested.get(f.requested.size() - 1).intValue());
				f.assertMarker(index);
			}
			String label = first.getText().substring(first.getText().indexOf(":") + 1);
			f.operations.add(0, mock(MoveCenter.class));
			f.operations.add(2, mock(MoveCenter.class));
			f.thumbnail(2);
			f.thumbnail(0);
			f.listener.onRegenerateDone();
			assertEquals(5, f.grid().getChildren().size());
			assertSame(first, f.button(1));
			assertSame(second, f.button(4));
			assertEquals("2:" + label, first.getText());
			assertEquals("5:" + label, second.getText());
			for (int index : new int[]{4, 1}) {
				int before = f.requested.size();
				f.click(index, false, MouseButton.PRIMARY);
				assertEquals(before + 1, f.requested.size());
				assertEquals(index, f.requested.get(before).intValue());
				f.assertMarker(index);
			}
		});
	}

	@Test
	void queuedDuplicateThumbnailAndClickResolveOccurrenceAfterInsertion() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = new Fixture();
			fixture.set(f);
			f.operations.set(2, f.operations.get(0));
			f.thumbnail(0);
			Thread callback = new Thread(() -> f.thumbnail(2));
			callback.start();
			callback.join();
			f.operations.add(0, mock(MoveCenter.class));
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertEquals(2, f.grid().getChildren().size());
			assertNotSame(f.button(1), f.button(3));
			AtomicReference<Consumer<CaDoodleFile>> queued = new AtomicReference<>();
			doAnswer(invocation -> {
				queued.set((Consumer<CaDoodleFile>) invocation.getArguments()[0]);
				return null;
			}).when(f.project).navigateHistory(org.mockito.Matchers.<Consumer<CaDoodleFile>>any());
			f.click(3, true, MouseButton.PRIMARY);
			f.operations.add(0, mock(MoveCenter.class));
			queued.get().accept(f.file);
			verify(f.file).moveToOpIndex(4);
			verify(f.file, times(1)).moveToOpIndex(anyInt());
		});
	}

	@Test
	void delayedThumbnailKeepsItsProducingOperationAfterTwoInsertions() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			for (int i = 0; i < f.operations.size(); i++)
				f.thumbnail(i);
			CaDoodleOperation producing = f.operations.get(1);
			ButtonWithOverlayImage retained = f.button(1);
			f.operations.add(0, mock(MoveCenter.class));
			f.operations.add(1, mock(MoveCenter.class));
			WritableImage rendered = new WritableImage(5, 5);
			f.listener.onTimelineUpdate(1, rendered, producing, f.file);
			assertSame(retained, f.button(3));
			javafx.scene.image.ImageView image = (javafx.scene.image.ImageView) ((Parent) retained.getGraphic())
					.getChildrenUnmodifiable().get(0);
			assertSame(rendered, image.getImage());
			f.click(3, true, MouseButton.PRIMARY);
			assertEquals(3, f.requested.get(0).intValue());
		});
	}

	@Test
	void reusedButtonsPreviewFreshStateAndRemoveOnlyTheirOwnPreviewNodes() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.thumbnail(0);
			f.thumbnail(1);
			f.thumbnail(2);
			CSG original = new eu.mihosoft.vrl.v3d.Cube(1).toCSG();
			CSG regenerated = new eu.mihosoft.vrl.v3d.Cube(2).toCSG();
			CSG hidden = new eu.mihosoft.vrl.v3d.Cube(3).toCSG().setIsHide(true);
			List<Node> added = new ArrayList<>();
			doAnswer(call -> {
				added.add((Node) call.getArguments()[0]);
				return null;
			}).when(f.engine).addUserNode(org.mockito.Matchers.<Node>any());
			when(f.file.getStateAtOperation(f.operations.get(0))).thenReturn(Arrays.asList(original, hidden));
			f.hover(0, true);
			assertEquals(1, added.size());
			Node first = added.get(0);
			assertSame(original.getMesh().getMesh(), ((javafx.scene.shape.MeshView) first).getMesh());
			assertTrue(first.isMouseTransparent());
			f.hover(0, false);
			verify(f.engine).removeUserNode(first);
			ButtonWithOverlayImage retained = f.button(0);
			when(f.file.getStateAtOperation(f.operations.get(0))).thenReturn(Collections.singletonList(regenerated));
			f.listener.onRegenerateDone();
			assertSame(retained, f.button(0));
			f.hover(0, true);
			assertEquals(2, added.size());
			Node second = added.get(1);
			assertSame(regenerated.getMesh().getMesh(), ((javafx.scene.shape.MeshView) second).getMesh());
			f.click(0, false, MouseButton.PRIMARY);
			f.hover(0, false);
			verify(f.engine, times(1)).removeUserNode(second);
			f.current.set(3);
			f.hover(0, true);
			assertEquals(3, added.size());
			f.manager.clear();
			verify(f.engine).removeUserNode(added.get(2));
			verify(f.engine, never()).removeObject(org.mockito.Matchers.<CSG>any());
		});
	}

	@Test
	void hoverPreviewSharesMeshDataWithoutMutatingTheLiveNodeOrMaterial() throws Exception {
		onFx(() -> {
			CSG shape = new eu.mihosoft.vrl.v3d.Cube(4).toCSG().setColor(javafx.scene.paint.Color.ORANGE);
			javafx.scene.shape.MeshView original = shape.getMesh();
			original.setTranslateX(12);
			original.setRotate(35);
			javafx.scene.shape.MeshView preview = TimelinePreview.create(shape);
			javafx.geometry.Point3D point = new javafx.geometry.Point3D(1, 2, 3);
			assertSame(original.getMesh(), preview.getMesh());
			assertNotSame(original.getMaterial(), preview.getMaterial());
			assertEquals(original.localToParent(point), preview.localToParent(point));
			assertEquals(1, ((javafx.scene.paint.PhongMaterial) original.getMaterial()).getDiffuseColor().getOpacity(),
					1e-8);
			assertEquals(0.4, ((javafx.scene.paint.PhongMaterial) preview.getMaterial()).getDiffuseColor().getOpacity(),
					1e-8);
			assertTrue(preview.isMouseTransparent());
		});
	}

	@Test
	void callbacksAfterProjectCloseDoNotReadOrNavigateTheProject() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.thumbnail(0);
			when(f.project.isOpen()).thenReturn(false);
			when(f.project.get()).thenThrow(new IllegalStateException("closed"));
			f.listener.onUpdate(Collections.emptyList(), f.operations.get(0), f.file);
			f.listener.onRegenerateDone();
			f.thumbnail(1);
			f.hover(0, true);
			f.click(0, false, MouseButton.PRIMARY);
			verify(f.file, never()).moveToOpIndex(anyInt());
		});
	}

	@Test
	void queuedClickResolvesOperationIdentityAfterIndicesChange() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.thumbnail(1);
			AtomicReference<Consumer<CaDoodleFile>> queued = new AtomicReference<>();
			doAnswer(invocation -> {
				queued.set((Consumer<CaDoodleFile>) invocation.getArguments()[0]);
				return null;
			}).when(f.project).navigateHistory(org.mockito.Matchers.<Consumer<CaDoodleFile>>any());
			f.click(1, true, MouseButton.PRIMARY);
			f.operations.add(0, mock(MoveCenter.class));
			queued.get().accept(f.file);
			verify(f.file).moveToOpIndex(2);
			verify(f.file, times(1)).moveToOpIndex(anyInt());
		});
	}

	@Test
	void outOfOrderThumbnailsAndGraphicClicksNavigateAbsoluteTargetsExactlyOnce() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.thumbnail(2);
			f.thumbnail(0);
			f.thumbnail(1);
			f.thumbnail(2);
			assertEquals(3, f.grid().getChildren().size());
			for (boolean graphic : new boolean[]{false, true}) {
				for (int target : new int[]{0, 1, 2, 0, 0}) {
					int before = f.requested.size();
					f.click(target, graphic, MouseButton.PRIMARY);
					assertEquals(before + 1, f.requested.size());
					assertEquals(target, f.requested.get(before).intValue());
					assertEquals(target + 1, f.current.get());
					f.assertMarker(target);
				}
			}
			int before = f.requested.size();
			f.click(0, false, MouseButton.SECONDARY);
			assertEquals(before, f.requested.size());
		});
	}

	@Test
	void anOlderQueuedClearCannotEraseANewerBuild() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = new Fixture();
			fixture.set(f);
			f.thumbnail(0);
			Thread olderClear = new Thread(f.manager::clear);
			olderClear.start();
			olderClear.join();
			f.manager.clear();
			f.thumbnail(1);
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertEquals(1, f.grid().getChildren().size());
			f.click(1, true, MouseButton.PRIMARY);
			verify(f.file).moveToOpIndex(1);
		});
	}

	@Test
	void clearDiscardsAlreadyQueuedThumbnailCallbacks() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = new Fixture();
			fixture.set(f);
			f.thumbnail(0);
			Thread callback = new Thread(() -> f.thumbnail(2));
			callback.start();
			callback.join();
			f.manager.clear();
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertTrue(f.grid().getChildren().isEmpty());
			f.thumbnail(1);
			assertEquals(1, f.grid().getChildren().size());
			f.click(1, true, MouseButton.PRIMARY);
			verify(f.file).moveToOpIndex(1);
		});
	}

	@Test
	void queuedNavigationDoesNotCrossProjectOrBuildBoundariesOrUseRemovedOperations() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.thumbnail(0);
			AtomicReference<Consumer<CaDoodleFile>> queued = new AtomicReference<>();
			doAnswer(invocation -> {
				queued.set((Consumer<CaDoodleFile>) invocation.getArguments()[0]);
				return null;
			}).when(f.project).navigateHistory(org.mockito.Matchers.<Consumer<CaDoodleFile>>any());
			f.click(0, false, MouseButton.PRIMARY);
			f.manager.clear();
			queued.get().accept(f.file);
			verify(f.file, never()).moveToOpIndex(anyInt());
			f.thumbnail(0);
			f.click(0, false, MouseButton.PRIMARY);
			CaDoodleFile other = mock(CaDoodleFile.class);
			when(f.project.get()).thenReturn(other);
			queued.get().accept(other);
			verify(other, never()).moveToOpIndex(anyInt());
			verify(f.file, never()).moveToOpIndex(anyInt());
			when(f.project.get()).thenReturn(f.file);
			f.click(0, false, MouseButton.PRIMARY);
			f.operations.remove(0);
			queued.get().accept(f.file);
			verify(f.file, never()).moveToOpIndex(anyInt());
		});
	}

	private static final class Fixture {
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final SelectionSession session = mock(SelectionSession.class);
		final BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		final ArrayList<CaDoodleOperation> operations = new ArrayList<>(
				Arrays.asList(mock(MoveCenter.class), mock(MoveCenter.class), mock(MoveCenter.class)));
		final AtomicInteger current = new AtomicInteger(3);
		final ArrayList<Integer> requested = new ArrayList<>();
		final HBox base = new HBox();
		final ScrollPane scroll = new ScrollPane(base);
		final TimelineManager manager;
		final ICaDoodleStateUpdate listener;
		final WritableImage image = new WritableImage(4, 4);

		Fixture() {
            when(project.get()).thenReturn(file);
            when(project.isOpen()).thenReturn(true);
            when(file.getOperations()).thenReturn(operations);
            when(file.isInitialized()).thenReturn(true);
            when(file.getCurrentIndex()).thenAnswer(invocation -> current.get());
            when(file.getFrozenIndex()).thenReturn(-1);
            when(file.getStateAtOperation(org.mockito.Matchers.<CaDoodleOperation>any())).thenReturn(Collections.emptyList());
            AtomicReference<ICaDoodleStateUpdate> registered = new AtomicReference<>();
            doAnswer(invocation -> {
                registered.set((ICaDoodleStateUpdate) invocation.getArguments()[0]);
                return null;
            }).when(project).addListener(org.mockito.Matchers.<ICaDoodleStateUpdate>any());
            manager = new TimelineManager(project);
            listener = registered.get();
            manager.set(scroll, base, session, engine, new HBox(),
                    new CheckBox(), new CheckBox(), new CheckBox(), new CheckBox(), new CheckBox(),
                    new CheckBox(), new CheckBox(), new CheckBox(), new CheckBox(), new CheckBox(),
                    new CheckBox(), new CheckBox(), new CheckBox(), new CheckBox(), new CheckBox());
            try {
                GridPane grid = new GridPane();
                java.lang.reflect.Field field = TimelineManager.class.getDeclaredField("timeline");
                field.setAccessible(true);
                field.set(manager, grid);
                base.getChildren().add(grid);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
            doAnswer(invocation -> {
                ((Runnable) invocation.getArguments()[0]).run();
                return null;
            }).when(session).submit(org.mockito.Matchers.<Runnable>any());
            new Scene(base);
            doAnswer(invocation -> {
                Consumer<CaDoodleFile> action = (Consumer<CaDoodleFile>) invocation.getArguments()[0];
                action.accept(file);
                return null;
            }).when(project).navigateHistory(org.mockito.Matchers.<Consumer<CaDoodleFile>>any());
            doAnswer(invocation -> {
                int index = (Integer) invocation.getArguments()[0];
                requested.add(index);
                current.set(index + 1);
                listener.onUpdate(Collections.emptyList(), operations.get(index), file);
                return null;
            }).when(file).moveToOpIndex(anyInt());
        }

		void thumbnail(int index) {
			listener.onTimelineUpdate(index, image);
		}

		GridPane grid() {
			return (GridPane) base.getChildren().get(0);
		}

		ButtonWithOverlayImage button(int index) {
			HBox cell = (HBox) TimelineManager.getNodeAt(grid(), index, 0);
			assertNotNull(cell);
			return (ButtonWithOverlayImage) cell.getChildren().get(0);
		}

		void click(int index, boolean graphic, MouseButton mouseButton) {
			ButtonWithOverlayImage button = button(index);
			base.applyCss();
			base.layout();
			Node target = graphic ? ((Parent) button.getGraphic()).getChildrenUnmodifiable().get(0) : button;
			Event.fireEvent(target,
					new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, mouseButton, 1, false, false, false, false,
							mouseButton == MouseButton.PRIMARY, false, mouseButton == MouseButton.SECONDARY, false,
							false, true, null));
		}

		void hover(int index, boolean entered) {
			Event.fireEvent(button(index),
					new MouseEvent(entered ? MouseEvent.MOUSE_ENTERED : MouseEvent.MOUSE_EXITED, 1, 1, 1, 1,
							MouseButton.NONE, 0, false, false, false, false, false, false, false, false, false, true,
							null));
		}

		void assertMarker(int active) {
			for (int i = 0; i < operations.size(); i++) {
				assertTrue(button(i).separator.getStyleClass().contains("separator"));
				assertFalse(button(i).separator.getStyleClass().contains("timeline-block"));
				assertFalse(button(i).separator.getStyleClass().contains("timeline-none"));
				assertEquals(i == active, button(i).separator.getStyleClass().contains("timeline-place"));
				assertTrue(Collections.frequency(button(i).separator.getStyleClass(), "timeline-place") <= 1);
			}
		}
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
}
