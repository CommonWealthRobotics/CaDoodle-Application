package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import eu.mihosoft.vrl.v3d.CSG;

class CaDoodleRegenerationCursorTest {
	@TempDir
	Path directory;

	@Test
	void regenerationRestoresLiveStateAtFirstAndMiddleCursorsAndKeepsNavigationWorking() throws Exception {
		verifyRegenerationAtCursor(1);
		verifyRegenerationAtCursor(2);
	}

	@Test
	void regenerationAtHistoryEndKeepsAllLiveEffectsApplied() throws Exception {
		verifyRegenerationAtCursor(5);
	}

	private void verifyRegenerationAtCursor(int cursor) throws Exception {
		CaDoodleFile file = new CaDoodleFile() {
			@Override
			public File getSelf() {
				// No persisted project; skip thumbnail rendering
				return null;
			}

			@Override
			public File getTimelineImageFile(CaDoodleOperation operation) {
				return directory.resolve("timeline-" + opToIndex(operation) + ".png").toFile();
			}
		};
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<Throwable>());
		file.setSaveUpdate(new ICadoodleSaveStatusUpdate() {
			@Override
			public void renderSplashFrame(int percent, String message) {
			}

			@Override
			public void onFailure(Throwable failure) {
				failures.add(failure);
			}
		});
		LiveState state = new LiveState();
		List<StateOperation> operations = Arrays.asList(new UndoableStateOperation(state, 10),
				new UndoableStateOperation(state, 20), new StateOperation(), new UndoableStateOperation(state, 30),
				new UndoableStateOperation(state, 40));
		try {
			file.getOperations().addAll(operations);
			file.setCurrentIndex(operations.size());
			regenerate(file, operations.get(0), failures);
			assertEquals(40, state.value);
			while (file.getCurrentIndex() > cursor)
				file.back();
			int[] expected = {0, 10, 20, 20, 30, 40};
			assertEquals(cursor, file.getCurrentIndex());
			assertEquals(expected[cursor], state.value);

			UndoableStateOperation edited = (UndoableStateOperation) operations.get(cursor - 1);
			edited.value++;
			state.undoCursors.clear();
			regenerate(file, edited, failures);
			assertEquals(cursor, file.getCurrentIndex());
			assertEquals(edited.value, state.value, "live effects must match the restored cursor, not history end");
			List<Integer> expectedUndoCursors = new ArrayList<>();
			for (int index = operations.size() - 1; index >= cursor; index--) {
				if (operations.get(index) instanceof ICadoodleOperationUndo)
					expectedUndoCursors.add(index);
			}
			assertEquals(expectedUndoCursors, state.undoCursors,
					"undo must run newest first after decrementing the cursor");
			for (int index = 0; index < operations.size(); index++)
				assertEquals(index < cursor - 1 ? 1 : 2, operations.get(index).runs);

			for (int index = cursor; index <= operations.size(); index++) {
				if (index > cursor)
					file.forward();
				assertEquals(index, file.getCurrentIndex());
				assertEquals(expectedValue(operations, index), state.value);
			}
			while (file.getCurrentIndex() > cursor) {
				file.back();
				assertEquals(expectedValue(operations, file.getCurrentIndex()), state.value);
			}
			assertEquals(cursor, file.getCurrentIndex());
			assertEquals(edited.value, state.value);
			assertTrue(failures.isEmpty(), failures.toString());
		} finally {
			file.close();
		}
	}

	private static int expectedValue(List<StateOperation> operations, int cursor) {
		for (int index = cursor - 1; index >= 0; index--) {
			if (operations.get(index) instanceof UndoableStateOperation)
				return ((UndoableStateOperation) operations.get(index)).value;
		}
		return 0;
	}

	private static void regenerate(CaDoodleFile file, CaDoodleOperation source, List<Throwable> failures)
			throws Exception {
		Thread regeneration = file.regenerateFrom(source);
		regeneration.join(10000);
		assertFalse(regeneration.isAlive(), "regeneration must finish");
		assertFalse(file.isRegenerating());
		assertTrue(failures.isEmpty(), failures.toString());
	}

	private static final class LiveState {
		int value;
		final List<Integer> undoCursors = new ArrayList<>();
	}

	private static class StateOperation extends CaDoodleOperation {
		int runs;

		@Override
		public String getType() {
			return "OfflineState";
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			runs++;
			return incoming;
		}

		@Override
		public List<String> getNamesAddedInThisOperation() {
			return Collections.emptyList();
		}
	}

	private static final class UndoableStateOperation extends StateOperation implements ICadoodleOperationUndo {
		private final LiveState state;
		private int previous;
		private int value;

		UndoableStateOperation(LiveState state, int value) {
			this.state = state;
			this.value = value;
		}

		@Override
		public List<CSG> process(List<CSG> incoming) {
			previous = state.value;
			state.value = value;
			return super.process(incoming);
		}

		@Override
		public void undo() {
			state.undoCursors.add(getCaDoodleFile().getCurrentIndex());
			state.value = previous;
		}

		@Override
		public void redo() {
			state.value = value;
		}
	}
}
