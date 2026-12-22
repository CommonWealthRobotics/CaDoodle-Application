package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

class ShapesPalletLoadingTest extends JavaFxTest {
	private static final String A = "palette-test-A";
	private static final String B = "palette-test-B";

	@Test
	void newerCategoryPublishesWhileOldResourceFinishesWithoutInterruption() throws Exception {
		BlockedResource blocked = new BlockedResource();
		List<String> calls = Collections.synchronizedList(new ArrayList<>());
		AtomicBoolean workerSilent = new AtomicBoolean();
		AtomicBoolean fxSilent = new AtomicBoolean();
		try (Fixture fixture = new Fixture((key, category, name, active) -> {
			calls.add(name);
			workerSilent.set(SplashManager.isOpeningPrevented() && !Platform.isFxApplicationThread());
			if (name.equals("A-first"))
				blocked.awaitRelease();
			return resource(fxSilent);
		}, catalog())) {
			fixture.select(A);
			assertTrue(blocked.started.await(15, TimeUnit.SECONDS));
			fixture.awaitButtons(() -> fixture.selectNow(B));
			assertEquals(1L, blocked.release.getCount(), "B must not wait for A's resource");
			blocked.finish();
			onFx(() -> {
				assertEquals(1, fixture.grid.getChildren().size());
				assertEquals("B-only", ((Button) fixture.grid.getChildren().get(0)).getTooltip().getText());
				return null;
			});
			assertEquals(Arrays.asList("A-first", "B-only"), calls);
			assertTrue(workerSilent.get());
			assertTrue(fxSilent.get());
			assertFalse(onFx(SplashManager::isOpeningPrevented), "FX suppression must not leak to later clicks");
		} finally {
			blocked.finish();
		}
	}

	@Test
	void shortSearchCancelsResourceAndStopsRemainingFactories() throws Exception {
		assertCancellation(true);
	}

	@Test
	void leavingSearchCancelsResourceAndLoadsCategoryImmediately() throws Exception {
		assertCancellation(false);
	}

	private void assertCancellation(boolean shortenQuery) throws Exception {
		BlockedResource blocked = new BlockedResource();
		List<String> calls = Collections.synchronizedList(new ArrayList<>());
		try (Fixture fixture = new Fixture((key, category, name, active) -> {
			calls.add(name);
			if (name.startsWith("A-"))
				blocked.awaitRelease();
			return resource(new AtomicBoolean());
		}, catalog())) {
			onFx(() -> {
				fixture.search.setText("A-");
				fixture.palette.setSearchMode(true, fixture.search);
				return null;
			});
			assertTrue(blocked.started.await(15, TimeUnit.SECONDS));
			if (shortenQuery) {
				onFx(() -> {
					fixture.search.setText("A");
					return null;
				});
			} else {
				fixture.awaitButtons(() -> {
					fixture.combo.getSelectionModel().select(B);
					fixture.palette.setSearchMode(false, fixture.search);
				});
			}
			blocked.finish();
			onFx(() -> {
				assertEquals(shortenQuery ? 0 : 1, fixture.grid.getChildren().size());
				return null;
			});
			assertEquals(shortenQuery ? 1 : 2, calls.size());
		} finally {
			blocked.finish();
		}
	}

	@Test
	void failedResourceDoesNotDiscardRemainingCategoryButtons() throws Exception {
		List<String> calls = Collections.synchronizedList(new ArrayList<>());
		try (Fixture fixture = new Fixture((key, category, name, active) -> {
			calls.add(name);
			if (name.equals("A-first"))
				throw new IllegalStateException("Test resource unavailable");
			return resource(new AtomicBoolean());
		}, catalog())) {
			fixture.awaitButtons(() -> fixture.selectNow(A));
			assertEquals(Arrays.asList("A-first", "A-second"), calls);
			onFx(() -> {
				assertEquals("A-second", ((Button) fixture.grid.getChildren().get(0)).getTooltip().getText());
				return null;
			});
		}
	}

	@Test
	void failedSearchResourceDoesNotDiscardOtherMatches() throws Exception {
		java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
		try (Fixture fixture = new Fixture((key, category, name, active) -> {
			if (calls.incrementAndGet() == 1)
				throw new IllegalStateException("Test search resource unavailable");
			return resource(new AtomicBoolean());
		}, catalog())) {
			fixture.awaitButtons(() -> {
				fixture.search.setText("A-");
				fixture.palette.setSearchMode(true, fixture.search);
			});
			assertEquals(2, calls.get());
			onFx(() -> {
				assertEquals(1, fixture.grid.getChildren().size());
				return null;
			});
		}
	}

	@Test
	void advancedModeReplacesBlockedCatalogWithoutStalePublication() throws Exception {
		BlockedResource blocked = new BlockedResource();
		AtomicBoolean catalogSilent = new AtomicBoolean();
		AtomicBoolean publicationSilent = new AtomicBoolean();
		ShapesPallet.CatalogProvider provider = (advanced, load) -> {
			catalogSilent.set(!Platform.isFxApplicationThread() && SplashManager.isOpeningPrevented());
			if (advanced)
				blocked.awaitRelease();
			HashMap<String, HashMap<String, HashMap<String, String>>> result = catalog().load(advanced, load);
			result.put(advanced ? "old-catalog" : "new-catalog", new HashMap<>());
			return result;
		};
		try (Fixture fixture = new Fixture((key, category, name, active) -> resource(new AtomicBoolean()), provider)) {
			onFx(() -> {
				fixture.combo.getItems().addListener((ListChangeListener<String>) change -> publicationSilent
						.set(Platform.isFxApplicationThread() && SplashManager.isOpeningPrevented()));
				fixture.palette.updateShapesPalletOptions(true);
				return null;
			});
			assertTrue(blocked.started.await(15, TimeUnit.SECONDS));
			CountDownLatch replaced = new CountDownLatch(1);
			onFx(() -> {
				fixture.combo.getItems().addListener((ListChangeListener<String>) change -> replaced.countDown());
				fixture.palette.updateShapesPalletOptions(false);
				return null;
			});
			assertTrue(replaced.await(15, TimeUnit.SECONDS));
			blocked.finish();
			onFx(() -> {
				assertTrue(fixture.combo.getItems().contains("new-catalog"));
				assertFalse(fixture.combo.getItems().contains("old-catalog"));
				return null;
			});
			assertTrue(catalogSilent.get());
			assertTrue(publicationSilent.get());
		} finally {
			blocked.finish();
		}
	}

	private static ShapePalletButtonResources resource(AtomicBoolean fxSilent) {
		ShapePalletButtonResources resource = mock(ShapePalletButtonResources.class);
		when(resource.getImage()).thenAnswer(invocation -> {
			fxSilent.set(Platform.isFxApplicationThread() && SplashManager.isOpeningPrevented());
			return new WritableImage(2, 2);
		});
		return resource;
	}

	private static ShapesPallet.CatalogProvider catalog() {
		return (advanced, load) -> {
			HashMap<String, HashMap<String, HashMap<String, String>>> catalog = new LinkedHashMap<>();
			catalog.put("BasicShapes", new HashMap<>());
			catalog.put(A, category("A-first", "A-second"));
			catalog.put(B, category("B-only"));
			return catalog;
		};
	}

	private static HashMap<String, HashMap<String, String>> category(String... names) {
		HashMap<String, HashMap<String, String>> category = new LinkedHashMap<>();
		for (int i = 0; i < names.length; i++) {
			HashMap<String, String> properties = new HashMap<>();
			properties.put("order", Integer.toString(i));
			category.put(names[i], properties);
		}
		return category;
	}

	private static final class Fixture implements AutoCloseable {
		final ComboBox<String> combo = onFx(ComboBox::new);
		final GridPane grid = onFx(GridPane::new);
		final TextField search = onFx(TextField::new);
		final ShapesPallet palette;
		final Object previousSelection = ConfigurationDatabase.get("ShapesPallet", "selected", "BasicShapes");

		Fixture(ShapesPallet.ResourceFactory resources, ShapesPallet.CatalogProvider catalogs) throws Exception {
			ActiveProject active = mock(ActiveProject.class);
			when(active.getProjects()).thenReturn(Collections.emptyList());
			ConfigurationDatabase.put("ShapesPallet", "selected", "BasicShapes");
			CountDownLatch ready = new CountDownLatch(1);
			palette = onFx(() -> {
				VBox root = new VBox(combo, grid, search);
				new Scene(root);
				root.applyCss();
				ShapesPallet result = new ShapesPallet(combo, grid, null, active, null, resources, catalogs);
				combo.setOnAction(event -> result.onSetCategory());
				combo.getItems().addListener((ListChangeListener<String>) change -> ready.countDown());
				result.updateShapesPalletOptions(false);
				return result;
			});
			assertTrue(ready.await(15, TimeUnit.SECONDS));
			onFx(() -> null);
		}

		void select(String category) throws Exception {
			onFx(() -> {
				selectNow(category);
				return null;
			});
		}

		void selectNow(String category) {
			combo.getSelectionModel().select(category);
		}

		void awaitButtons(Runnable action) throws Exception {
			CountDownLatch published = new CountDownLatch(1);
			ListChangeListener<Node> listener = change -> {
				if (!grid.getChildren().isEmpty())
					published.countDown();
			};
			try {
				onFx(() -> {
					grid.getChildren().addListener(listener);
					action.run();
					return null;
				});
				assertTrue(published.await(15, TimeUnit.SECONDS), "Current category should publish a button");
			} finally {
				onFx(() -> {
					grid.getChildren().removeListener(listener);
					return null;
				});
			}
		}

		@Override
		public void close() throws Exception {
			onFx(() -> {
				search.clear();
				palette.setSearchMode(true, search);
				ConfigurationDatabase.put("ShapesPallet", "selected", previousSelection);
				return null;
			});
		}
	}

	private static final class BlockedResource {
		final CountDownLatch started = new CountDownLatch(1);
		final CountDownLatch release = new CountDownLatch(1);
		final AtomicReference<Thread> worker = new AtomicReference<>();
		final AtomicBoolean interrupted = new AtomicBoolean();

		void awaitRelease() throws Exception {
			worker.set(Thread.currentThread());
			started.countDown();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (true) {
				try {
					if (!release.await(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS))
						throw new IllegalStateException("Blocked test resource was not released");
					return;
				} catch (InterruptedException failure) {
					interrupted.set(true);
					throw failure;
				}
			}
		}

		void finish() throws Exception {
			release.countDown();
			Thread thread = worker.get();
			if (thread != null) {
				thread.join(15000);
				assertFalse(thread.isAlive(), "Canceled palette worker should finish");
				assertFalse(interrupted.get(), "Switching palettes must not interrupt an in-flight resource");
			}
		}
	}

	private static <T> T onFx(Callable<T> action) throws Exception {
		FutureTask<T> task = new FutureTask<>(action);
		Platform.runLater(task);
		return task.get(15, TimeUnit.SECONDS);
	}
}
