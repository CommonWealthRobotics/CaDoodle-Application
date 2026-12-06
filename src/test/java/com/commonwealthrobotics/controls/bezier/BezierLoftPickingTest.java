package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import javafx.scene.paint.Color;

class BezierLoftPickingTest {
	private final ActiveProject project = mock(ActiveProject.class);
	private final CaDoodleFile file = mock(CaDoodleFile.class);
	private final SelectionSession session = mock(SelectionSession.class);
	private final WorkplaneManager workplane = mock(WorkplaneManager.class);
	private final BezierLoftPicking picking = new BezierLoftPicking();
	private final List<BiConsumer<String, TransformNR>> picks = new ArrayList<>();
	private final List<Runnable> cancels = new ArrayList<>();
	private final List<Color> colors = new ArrayList<>();
	private final List<Runnable> queued = new ArrayList<>();

	@BeforeEach
	void setup() {
		when(project.isOpen()).thenReturn(true);
		when(project.get()).thenReturn(file);
		doAnswer(call -> {
			colors.add((Color) call.getArguments()[0]);
			picks.add((BiConsumer<String, TransformNR>) call.getArguments()[1]);
			cancels.add((Runnable) call.getArguments()[2]);
			return null;
		}).when(workplane).pickObjectContact(any(), any(), any());
		doAnswer(call -> { queued.add((Runnable) call.getArguments()[0]); return null; }).when(session).submit(any());
		when(session.addOp(any())).thenReturn(new Thread());
	}

	@Test
	void twoContactsCaptureNamesAndPosesWithoutSelectionAndChangeColor() {
		picking.start(project, session, workplane);
		TransformNR first = new TransformNR(1, 2, 3);
		picks.get(0).accept("first", first);
		first.setX(90);
		verify(session, never()).addOp(any());
		assertNotEquals(colors.get(0), colors.get(1));
		picks.get(1).accept("second", new TransformNR(4, 5, 6));
		queued.get(0).run();
		ArgumentCaptor<BezierLoftOperation> op = ArgumentCaptor.forClass(BezierLoftOperation.class);
		verify(session).addOp(op.capture());
		assertEquals("first", op.getValue().getObject1());
		assertEquals("second", op.getValue().getObject2());
		assertEquals(1, op.getValue().getContact1().getX());
		assertEquals(6, op.getValue().getContact2().getZ());
		verify(session).save();
		verify(session, never()).getSelected();
	}

	@Test
	void cancelAtEitherStageRejectsStaleContacts() {
		for (int stage = 0; stage < 2; stage++) {
			picking.start(project, session, workplane);
			if (stage == 1)
				picks.get(picks.size() - 1).accept("first", new TransformNR());
			int index = picks.size() - 1;
			cancels.get(index).run();
			picks.get(index).accept("stale", new TransformNR());
		}
		assertTrue(queued.isEmpty());
		verify(session, never()).addOp(any());
	}

	@Test
	void repeatActivationAndDuplicateCallbacksCannotCompleteOldRun() {
		picking.start(project, session, workplane);
		picks.get(0).accept("first", new TransformNR());
		picks.get(0).accept("duplicate", new TransformNR());
		assertEquals(2, picks.size());
		picking.start(project, session, workplane);
		picks.get(1).accept("stale", new TransformNR());
		cancels.get(0).run();
		picks.get(2).accept("newFirst", new TransformNR());
		assertEquals(4, picks.size());
		assertTrue(queued.isEmpty());
	}

	@Test
	void switchingProjectOrStartingAnOperationRejectsContacts() {
		picking.start(project, session, workplane);
		when(project.get()).thenReturn(mock(CaDoodleFile.class));
		picks.get(0).accept("wrongProject", new TransformNR());
		assertEquals(1, picks.size());
		when(project.get()).thenReturn(file);
		when(file.isOperationRunning()).thenReturn(true);
		picks.get(0).accept("busy", new TransformNR());
		assertEquals(1, picks.size());
		picking.start(project, session, workplane);
		assertEquals(1, picks.size());
	}

	@Test
	void cancellationAndProjectSwitchBeforeQueuedSubmissionPreventOperation() {
		for (boolean cancel : new boolean[]{true, false}) {
			when(project.get()).thenReturn(file);
			picking.start(project, session, workplane);
			picks.get(picks.size() - 1).accept("first", new TransformNR());
			picks.get(picks.size() - 1).accept("second", new TransformNR());
			if (cancel)
				picking.cancel(workplane);
			else
				when(project.get()).thenReturn(mock(CaDoodleFile.class));
			queued.get(queued.size() - 1).run();
		}
		verify(session, never()).addOp(any());
	}
}
