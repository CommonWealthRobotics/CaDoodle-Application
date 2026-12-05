package com.commonwealthrobotics.controls;

import java.util.Optional;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.scene.paint.Color;

/** Owns the two object contacts independently of the current selection. */
public final class BezierLoftPicking {
	private enum Stage {
		FIRST, SECOND, SUBMITTING
	}
	private static final class Run {
		final CaDoodleFile project;
		final BezierLoftOperation operation = new BezierLoftOperation();
		Stage stage = Stage.FIRST;
		Run(CaDoodleFile project) {
			this.project = project;
		}
	}
	private volatile Optional<Run> active = Optional.empty();

	public void start(ActiveProject project, SelectionSession session, WorkplaneManager workplane) {
		cancel(workplane);
		if (!project.isOpen() || project.get().isOperationRunning())
			return;
		workplane.cancel();
		Run run = new Run(project.get());
		active = Optional.of(run);
		pick(run, project, session, workplane);
	}

	public void cancel(WorkplaneManager workplane) {
		if (!active.isPresent())
			return;
		active = Optional.empty();
		workplane.cancel();
	}

	private boolean current(Run run, ActiveProject project) {
		return active.filter(candidate -> candidate == run).isPresent() && project.isOpen()
				&& project.get() == run.project && !run.project.isOperationRunning();
	}

	private void pick(Run run, ActiveProject project, SelectionSession session, WorkplaneManager workplane) {
		Stage expected = run.stage;
		session.setMode(SpriteDisplayMode.PLACING);
		workplane.pickObjectContact(expected == Stage.FIRST ? Color.TURQUOISE : Color.DARKORANGE,
				(name, contact) -> accept(run, expected, name, contact, project, session, workplane), () -> {
					if (active.filter(candidate -> candidate == run).isPresent()) {
						active = Optional.empty();
						session.setMode(SpriteDisplayMode.Default);
						session.setKeyBindingFocus();
					}
				});
		session.setKeyBindingFocus();
	}

	private void accept(Run run, Stage expected, String name, TransformNR contact, ActiveProject project,
			SelectionSession session, WorkplaneManager workplane) {
		if (!current(run, project) || run.stage != expected)
			return;
		if (expected == Stage.FIRST) {
			run.operation.setFirst(name, contact);
			run.stage = Stage.SECOND;
			pick(run, project, session, workplane);
			return;
		}
		run.operation.setSecond(name, contact);
		run.stage = Stage.SUBMITTING;
		session.submit(() -> {
			if (!current(run, project))
				return;
			Thread worker = session.addOp(run.operation);
			if (worker == null)
				return;
			try {
				worker.join();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
			if (!current(run, project))
				return;
			active = Optional.empty();
			session.clearSelection();
			session.selectAll(run.operation.getNamesAddedInThisOperation());
			session.save();
			session.setMode(SpriteDisplayMode.Default);
			session.updateControls();
			session.setKeyBindingFocus();
		});
	}
}
