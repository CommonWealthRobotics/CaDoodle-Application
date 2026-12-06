package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import eu.mihosoft.vrl.v3d.Vector3d;

class BezierDragStateTest {
	private final Vector3d first = new Vector3d(1, 2, 3);
	private final Vector3d second = new Vector3d(4, 5, 6);

	@Test
	void clickDoesNotPreviewOrCommit() {
		BezierDragState state = selected();
		assertFalse(state.move(0, first));
		assertFalse(state.isDragging());
		assertFalse(state.release().isPresent());
	}

	@Test
	void movementIsDraftAndReleaseCommitsExactlyOnce() {
		BezierDragState state = selected();
		assertTrue(state.move(0, new Vector3d(8, 9, 10)));
		assertTrue(state.isDragging());
		assertEquals(4, state.points().second.x);
		assertTrue(state.move(0, new Vector3d(11, 12, 13)));
		BezierDragState.Points committed = state.release().get();
		assertEquals(11, committed.first.x);
		assertFalse(state.isDragging());
		assertFalse(state.release().isPresent());
	}

	@Test
	void selectionChangeCancelsWithoutCommitAndRejectsHiddenMovement() {
		BezierDragState state = selected();
		state.move(1, new Vector3d(7, 8, 9));
		state.select(false);
		assertFalse(state.isDragging());
		assertFalse(state.release().isPresent());
		assertEquals(4, state.points().second.x);
		assertFalse(state.move(0, new Vector3d(8, 9, 10)));
	}

	@Test
	void returningToBaselineDoesNotPersist() {
		BezierDragState state = selected();
		state.move(1, new Vector3d(7, 8, 9));
		state.move(1, second);
		assertFalse(state.release().isPresent());
	}

	@Test
	void refreshCancelsDraftAndCopiesMutablePoints() {
		BezierDragState state = selected();
		state.move(0, new Vector3d(7, 8, 9));
		Vector3d replacement = new Vector3d(20, 30, 40);
		state.refresh(replacement, second);
		replacement.x = 100;
		assertEquals(20, state.points().first.x);
		assertFalse(state.release().isPresent());
	}

	private BezierDragState selected() {
		BezierDragState state = new BezierDragState(first, second);
		state.select(true);
		return state;
	}
}
