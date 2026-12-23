package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ProjectSearch;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

class ProjectManagerLoadingTest extends JavaFxTest {
	@TempDir
	Path directory;

	@Test
	void projectsAppearInOrderBeforeLastThumbnailLoadsAndSearchReusesButtons() throws Exception {
		CountDownLatch thumbnailStarted = new CountDownLatch(1);
		CountDownLatch releaseThumbnail = new CountDownLatch(1);
		List<CaDoodleFile> projects = new ArrayList<>();
		WritableImage thumbnail = onFx(() -> new WritableImage(1, 1));
		for (int i = 0; i < 5; i++) {
			CaDoodleFile project = mock(CaDoodleFile.class);
			Path file = Files.createFile(directory.resolve("project-" + i + ".doodle"));
			when(project.getSelf()).thenReturn(file.toFile());
			when(project.getMyProjectName()).thenReturn("project-" + i);
			when(project.getTimeCreated()).thenReturn(1700000000000L - i);
			when(project.loadImageFromFile()).thenReturn(thumbnail);
			projects.add(project);
		}
		when(projects.get(4).loadImageFromFile()).thenAnswer(invocation -> {
			thumbnailStarted.countDown();
			releaseThumbnail.await();
			return thumbnail;
		});
		ActiveProject active = mock(ActiveProject.class);
		when(active.getProjects()).thenReturn(projects);
		ProjectManager manager = onFx(() -> {
			ProjectManager controller = new ProjectManager();
			GridPane grid = new GridPane();
			Button newProject = new Button();
			Button copyProject = new Button();
			grid.add(newProject, 0, 0);
			grid.add(copyProject, 1, 0);
			field("projectGrid").set(controller, grid);
			field("newDoodle").set(controller, newProject);
			field("copyDoodle").set(controller, copyProject);
			field("projectSearch").set(controller, new TextField());
			return controller;
		});
		ProjectSearch index = (ProjectSearch) field("searchIndex").get(manager);
		Method loadFiles = ProjectManager.class.getDeclaredMethod("loadFiles");
		loadFiles.setAccessible(true);
		Method showResults = ProjectManager.class.getDeclaredMethod("showSearchResults", List.class);
		showResults.setAccessible(true);
		FutureTask<Void> loading = new FutureTask<>(() -> {
			loadFiles.invoke(manager);
			return null;
		});
		Thread worker = new Thread(loading, "project-manager-loading-test");
		Field activeField = field("ap");
		Object previousActive = activeField.get(null);
		try {
			activeField.set(null, active);
			worker.start();
			assertTrue(thumbnailStarted.await(15, TimeUnit.SECONDS), "Final thumbnail should begin loading");
			List<VBox> initialBoxes = onFx(() -> {
				assertFalse(loading.isDone(), "Final thumbnail must still be blocked");
				assertEquals(1L, releaseThumbnail.getCount());
				return assertDisplayed(manager, projects.subList(0, 4));
			});
			releaseThumbnail.countDown();
			loading.get(15, TimeUnit.SECONDS);
			onFx(() -> {
				// No search callback has run; loading alone must attach every project.
				List<VBox> boxes = assertDisplayed(manager, projects);
				List<Button> buttons = new ArrayList<>();
				for (VBox box : boxes)
					buttons.add((Button) box.getChildren().get(0));
				for (int i = 0; i < initialBoxes.size(); i++)
					assertSame(initialBoxes.get(i), boxes.get(i));

				TextField search = (TextField) field("projectSearch").get(manager);
				search.setText("project-3");
				showResults.invoke(manager, index.search(search.getText(), () -> false));
				List<VBox> filtered = assertDisplayed(manager, Collections.singletonList(projects.get(3)));
				assertSame(boxes.get(3), filtered.get(0));
				assertSame(buttons.get(3), filtered.get(0).getChildren().get(0));

				search.clear();
				showResults.invoke(manager, index.search(search.getText(), () -> false));
				List<VBox> restored = assertDisplayed(manager, projects);
				for (int i = 0; i < projects.size(); i++) {
					assertSame(boxes.get(i), restored.get(i));
					assertSame(buttons.get(i), restored.get(i).getChildren().get(0));
				}
				return null;
			});
		} finally {
			index.close();
			releaseThumbnail.countDown();
			try {
				worker.join(15000);
				if (worker.isAlive()) {
					worker.interrupt();
					worker.join(15000);
				}
				assertFalse(worker.isAlive(), "Loading worker must stop during cleanup");
				onFx(() -> null);
			} finally {
				activeField.set(null, previousActive);
			}
		}
	}

	@Test
	void fxmlSortControlsPreserveSearchAndReuseCachedButtons() throws Exception {
		WritableImage thumbnail = onFx(() -> new WritableImage(1, 1));
		List<CaDoodleFile> projects = new ArrayList<>();
		String[] names = {"matching-old", "matching-new", "unrelated"};
		for (int i = 0; i < names.length; i++) {
			CaDoodleFile project = mock(CaDoodleFile.class);
			when(project.getSelf()).thenReturn(Files.createFile(directory.resolve(names[i] + ".doodle")).toFile());
			when(project.getMyProjectName()).thenReturn(names[i]);
			when(project.getTimeCreated()).thenReturn(1700000000000L + i);
			when(project.getTimeLastOpened()).thenReturn(1700000001000L - i);
			when(project.loadImageFromFile()).thenReturn(thumbnail);
			projects.add(project);
		}
		List<CaDoodleFile> createdOrder = Arrays.asList(projects.get(2), projects.get(1), projects.get(0));
		File activeProjectFile = projects.get(0).getSelf();
		long activeProjectCreated = projects.get(0).getTimeCreated();
		CaDoodleFile diskSnapshot = mock(CaDoodleFile.class);
		when(diskSnapshot.getSelf()).thenReturn(activeProjectFile);
		when(diskSnapshot.getMyProjectName()).thenReturn(names[0]);
		when(diskSnapshot.getTimeCreated()).thenReturn(activeProjectCreated);
		when(diskSnapshot.getTimeLastOpened()).thenReturn(-1L);
		when(diskSnapshot.loadImageFromFile()).thenReturn(thumbnail);
		ActiveProject active = mock(ActiveProject.class);
		when(active.isOpen()).thenReturn(true);
		when(active.get()).thenReturn(projects.get(0));
		CountDownLatch loadingStarted = new CountDownLatch(1);
		AtomicReference<Thread> loadingWorker = new AtomicReference<>();
		when(active.getProjects()).thenAnswer(invocation -> {
			loadingWorker.set(Thread.currentThread());
			loadingStarted.countDown();
			return Arrays.asList(projects.get(2), projects.get(1), diskSnapshot);
		});
		ProjectManager manager = onFx(ProjectManager::new);
		ProjectSearch index = (ProjectSearch) field("searchIndex").get(manager);
		ResourceBundle resources = ResourceBundle.getBundle("lang.Messages", Locale.ENGLISH);
		FXMLLoader loader = new FXMLLoader(ProjectManager.class.getResource("ProjectManager.fxml"), resources);
		loader.setController(manager);
		Field activeField = field("ap");
		Object previousActive = activeField.get(null);
		try {
			activeField.set(null, active);
			onFx(() -> {
				loader.load();
				assertTrue(loadingStarted.await(15, TimeUnit.SECONDS), "FXML initializer should start loading");
				return null;
			});
			TextField search = (TextField) loader.getNamespace().get("projectSearch");
			RadioButton recent = (RadioButton) loader.getNamespace().get("sortRecent");
			RadioButton created = (RadioButton) loader.getNamespace().get("sortCreated");
			awaitDisplayed(manager, projects, () -> {
			});
			List<VBox> boxes = onFx(() -> {
				HBox row = (HBox) loader.getNamespace().get("searchRow");
				HBox controls = (HBox) loader.getNamespace().get("sortControls");
				assertEquals(Arrays.asList(search, controls), row.getChildren());
				assertEquals(Arrays.asList(recent, created), controls.getChildren());
				assertSame(loader.getNamespace().get("projectSort"), recent.getToggleGroup());
				assertSame(recent.getToggleGroup(), created.getToggleGroup());
				assertTrue(recent.isSelected());
				assertFalse(created.isSelected());
				assertEquals(ProjectSearch.SortOrder.RECENT, index.getSortOrder());
				assertEquals(resources.getString("projectmanager.search"), search.getPromptText());
				assertEquals(resources.getString("projectmanager.sort_recent"), recent.getText());
				assertEquals(resources.getString("projectmanager.sort_created"), created.getText());
				return assertDisplayed(manager, projects);
			});
			List<Node> buttons = onFx(() -> {
				List<Node> result = new ArrayList<>();
				for (VBox box : boxes)
					result.add(box.getChildren().get(0));
				return result;
			});
			awaitDisplayed(manager, createdOrder, created::fire);
			onFx(() -> {
				List<VBox> sorted = assertDisplayed(manager, createdOrder);
				for (int i = 0; i < projects.size(); i++) {
					int original = projects.size() - 1 - i;
					assertSame(boxes.get(original), sorted.get(i));
					assertSame(buttons.get(original), sorted.get(i).getChildren().get(0));
				}
				assertTrue(created.isSelected());
				assertFalse(recent.isSelected());
				assertEquals(ProjectSearch.SortOrder.CREATED, index.getSortOrder());
				return null;
			});
			awaitDisplayed(manager, projects, recent::fire);
			awaitDisplayed(manager, projects.subList(0, 2), () -> search.setText("matching"));
			awaitDisplayed(manager, Arrays.asList(projects.get(1), projects.get(0)), created::fire);
			onFx(() -> {
				List<VBox> filtered = assertDisplayed(manager, Arrays.asList(projects.get(1), projects.get(0)));
				assertSame(boxes.get(1), filtered.get(0));
				assertSame(boxes.get(0), filtered.get(1));
				assertSame(buttons.get(1), filtered.get(0).getChildren().get(0));
				assertSame(buttons.get(0), filtered.get(1).getChildren().get(0));
				assertEquals("matching", search.getText());
				assertTrue(created.isSelected());
				assertFalse(recent.isSelected());
				return null;
			});
			awaitDisplayed(manager, projects.subList(0, 2), recent::fire);
			onFx(() -> {
				assertEquals("matching", search.getText());
				assertTrue(recent.isSelected());
				assertFalse(created.isSelected());
				return null;
			});
			awaitDisplayed(manager, projects, search::clear);
			onFx(() -> {
				List<VBox> restored = assertDisplayed(manager, projects);
				for (int i = 0; i < projects.size(); i++) {
					assertSame(boxes.get(i), restored.get(i));
					assertSame(buttons.get(i), restored.get(i).getChildren().get(0));
				}
				return null;
			});
		} finally {
			index.close();
			try {
				Thread worker = loadingWorker.get();
				if (worker != null) {
					worker.join(15000);
					assertFalse(worker.isAlive(), "Search initializer and worker must stop before restoring ap");
				}
				onFx(() -> null);
			} finally {
				activeField.set(null, previousActive);
			}
		}
	}

	@SuppressWarnings("unchecked")
	private static void awaitDisplayed(ProjectManager manager, List<CaDoodleFile> expected, Runnable action)
			throws Exception {
		GridPane grid = (GridPane) field("projectGrid").get(manager);
		Map<CaDoodleFile, VBox> cache = (Map<CaDoodleFile, VBox>) field("cachedButtons").get(manager);
		CountDownLatch displayed = new CountDownLatch(1);
		Runnable check = () -> {
			if (grid.getChildren().size() != expected.size() + 2)
				return;
			for (int i = 0; i < expected.size(); i++)
				if (grid.getChildren().get(i + 2) != cache.get(expected.get(i)))
					return;
			displayed.countDown();
		};
		ListChangeListener<Node> listener = change -> check.run();
		try {
			onFx(() -> {
				grid.getChildren().addListener(listener);
				action.run();
				check.run();
				return null;
			});
			assertTrue(displayed.await(15, TimeUnit.SECONDS), "Expected sorted search results should arrive");
			onFx(() -> assertDisplayed(manager, expected));
		} finally {
			onFx(() -> {
				grid.getChildren().removeListener(listener);
				return null;
			});
		}
	}

	@SuppressWarnings("unchecked")
	private static List<VBox> assertDisplayed(ProjectManager manager, List<CaDoodleFile> projects) throws Exception {
		GridPane grid = (GridPane) field("projectGrid").get(manager);
		Map<CaDoodleFile, VBox> cache = (Map<CaDoodleFile, VBox>) field("cachedButtons").get(manager);
		assertEquals(projects.size() + 2, grid.getChildren().size(),
				"Loaded projects should be attached immediately, without a search callback");
		assertSame(field("newDoodle").get(manager), grid.getChildren().get(0));
		assertSame(field("copyDoodle").get(manager), grid.getChildren().get(1));
		List<VBox> boxes = new ArrayList<>();
		for (int i = 0; i < projects.size(); i++) {
			VBox box = cache.get(projects.get(i));
			assertNotNull(box);
			assertSame(box, grid.getChildren().get(i + 2));
			assertSame(grid, box.getParent());
			assertTrue(box.isVisible());
			assertTrue(box.getChildren().get(0) instanceof Button);
			assertTrue(box.getChildren().get(0).isVisible());
			assertEquals(Integer.valueOf((i + 2) % 4), GridPane.getColumnIndex(box));
			assertEquals(Integer.valueOf((i + 2) / 4), GridPane.getRowIndex(box));
			boxes.add(box);
		}
		return boxes;
	}

	private static Field field(String name) throws Exception {
		Field field = ProjectManager.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static <T> T onFx(Callable<T> action) throws Exception {
		FutureTask<T> task = new FutureTask<>(action);
		Platform.runLater(task);
		return task.get(15, TimeUnit.SECONDS);
	}
}
