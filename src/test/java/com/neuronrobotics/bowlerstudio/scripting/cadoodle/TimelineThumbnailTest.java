package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.ImagePorviderInterface;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.embed.swing.JFXPanel;
import javafx.scene.image.WritableImage;

class TimelineThumbnailTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void toolkit() {
		new JFXPanel();
	}

	@Test
	void delayedThumbnailUsesItsOperationSnapshotRatherThanTheLaterCurrentState() throws Exception {
		CaDoodleFile file = file();
		CaDoodleOperation first = operation();
		cache(file, first, "first");
		Path legacy = file.getImageCacheDir().toPath().resolve("1.png");
		java.nio.file.Files.write(legacy, new byte[]{1, 2, 3});
		Runnable delayed = file.thumbnailTask(first);
		cache(file, operation(), "second");
		AtomicReference<List<CSG>> rendered = new AtomicReference<>();
		ICaDoodleStateUpdate listener = mock(ICaDoodleStateUpdate.class);
		file.addListener(listener);
		ImagePorviderInterface previous = CaDoodleFile.getImageEngine();
		try {
			CaDoodleFile.setImageEngine((db, state, target) -> {
				if (!target.toPath().startsWith(directory))
					return previous.get(db, state, target);
				rendered.set(state);
				return new WritableImage(4, 4);
			});
			delayed.run();
			assertNotNull(rendered.get());
			assertEquals("first", rendered.get().get(0).getName());
			assertTrue(file.getTimelineImageFile(first).exists());
			assertArrayEquals(new byte[]{1, 2, 3}, java.nio.file.Files.readAllBytes(legacy));
			verify(listener).onTimelineUpdate(eq(0), any(WritableImage.class), same(first), same(file));
		} finally {
			CaDoodleFile.setImageEngine(previous);
		}
	}

	@Test
	void aQueuedThumbnailDoesNotRetargetItselfAfterHistoryInsertion() throws Exception {
		CaDoodleFile file = file();
		CaDoodleOperation operation = operation();
		cache(file, operation, "before");
		Runnable queued = file.thumbnailTask(operation);
		file.getOperations().add(0, operation());
		java.util.concurrent.atomic.AtomicBoolean rendered = new java.util.concurrent.atomic.AtomicBoolean();
		ImagePorviderInterface previous = CaDoodleFile.getImageEngine();
		try {
			CaDoodleFile.setImageEngine((db, state, target) -> {
				if (!target.toPath().startsWith(directory))
					return previous.get(db, state, target);
				rendered.set(true);
				return new WritableImage(4, 4);
			});
			queued.run();
			assertFalse(rendered.get());
		} finally {
			CaDoodleFile.setImageEngine(previous);
		}
	}

	@Test
	void anImageRenderedBeforeItsOperationMovedIsNotPublishedUnderTheOldIndex() throws Exception {
		assertObsoleteRenderDiscarded(true);
	}

	@Test
	void anImageRenderedBeforeItsSnapshotChangedCannotOverwriteTheNewResult() throws Exception {
		assertObsoleteRenderDiscarded(false);
	}

	private void assertObsoleteRenderDiscarded(boolean move) throws Exception {
		CaDoodleFile file = file();
		CaDoodleOperation operation = operation();
		cache(file, operation, "before");
		java.io.File output = file.getTimelineImageFile(operation);
		ICaDoodleStateUpdate listener = mock(ICaDoodleStateUpdate.class);
		file.addListener(listener);
		ImagePorviderInterface previous = CaDoodleFile.getImageEngine();
		try {
			CaDoodleFile.setImageEngine((db, state, target) -> {
				if (!target.toPath().startsWith(directory))
					return previous.get(db, state, target);
				if (move) {
					file.getOperations().add(0, operation());
				} else {
					try {
						store(file, operation, "after");
					} catch (Exception failure) {
						throw new AssertionError(failure);
					}
				}
				return new WritableImage(4, 4);
			});
			file.thumbnailTask(operation).run();
			assertFalse(output.exists());
			verifyZeroInteractions(listener);
		} finally {
			CaDoodleFile.setImageEngine(previous);
		}
	}

	private CaDoodleFile file() {
		return new CaDoodleFile().setSelf(directory.resolve("thumbnail.doodle").toFile());
	}

	private static void cache(CaDoodleFile file, CaDoodleOperation operation, String shape) throws Exception {
		file.getOperations().add(operation);
		file.setCurrentIndex(file.getOperations().size());
		store(file, operation, shape);
	}

	private static void store(CaDoodleFile file, CaDoodleOperation operation, String shape) throws Exception {
		Method method = CaDoodleFile.class.getDeclaredMethod("storeResultInCache", CaDoodleOperation.class, List.class);
		method.setAccessible(true);
		method.invoke(file, operation, Collections.singletonList(new Cube(1).toCSG().setName(shape)));
	}

	private static CaDoodleOperation operation() {
		return new CaDoodleOperation() {
			@Override
			public String getType() {
				return "thumbnail test";
			}

			@Override
			public List<CSG> process(List<CSG> incoming) {
				return incoming;
			}

			@Override
			public List<String> getNamesAddedInThisOperation() {
				return Collections.emptyList();
			}
		};
	}
}
