package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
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
		BezierLoftDiagnostics.log("start diagnostics=v1 projectOpen=" + project.isOpen());
		cancel(workplane);
		if (!project.isOpen() || project.get().isOperationRunning()) {
			BezierLoftDiagnostics.log("start rejected: project closed or operation running");
			return;
		}
		workplane.cancel();
		Run run = new Run(project.get());
		BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " project=" + run.project.getSelf());
		active = Optional.of(run);
		pick(run, project, session, workplane);
	}

	public void cancel(WorkplaneManager workplane) {
		if (!active.isPresent())
			return;
		BezierLoftDiagnostics.log("cancel requested for active selection");
		active = Optional.empty();
		workplane.cancel();
	}

	private boolean current(Run run, ActiveProject project) {
		return active.filter(candidate -> candidate == run).isPresent() && project.isOpen()
				&& project.get() == run.project && !run.project.isOperationRunning();
	}

	private void pick(Run run, ActiveProject project, SelectionSession session, WorkplaneManager workplane) {
		Stage expected = run.stage;
		BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " arming stage=" + expected);
		session.setMode(SpriteDisplayMode.PLACING);
		workplane.pickObjectContact(expected == Stage.FIRST ? Color.TURQUOISE : Color.DARKORANGE,
				(name, contact) -> accept(run, expected, name, contact, project, session, workplane), () -> {
					BezierLoftDiagnostics
							.log("operation=" + run.operation.getName() + " cancellation callback stage=" + expected);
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
		BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " callback expected=" + expected + " actual="
				+ run.stage + " object=" + name + " worldPose=" + BezierLoftDiagnostics.pose(contact));
		if (!current(run, project) || run.stage != expected) {
			BezierLoftDiagnostics.log("callback rejected: activeRun="
					+ active.filter(candidate -> candidate == run).isPresent() + " projectOpen=" + project.isOpen()
					+ " sameProject=" + (project.isOpen() && project.get() == run.project) + " operationRunning="
					+ run.project.isOperationRunning() + " expected=" + expected + " actual=" + run.stage);
			return;
		}
		if (expected == Stage.FIRST) {
			run.operation.setFirst(name, contact);
			BezierLoftDiagnostics
					.log("operation=" + run.operation.getName() + " stored FIRST object=" + run.operation.getObject1()
							+ " worldPose=" + BezierLoftDiagnostics.pose(run.operation.getContact1()));
			run.stage = Stage.SECOND;
			pick(run, project, session, workplane);
			return;
		}
		run.operation.setSecond(name, contact);
		BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " stored SECOND object="
				+ run.operation.getObject2() + " worldPose=" + BezierLoftDiagnostics.pose(run.operation.getContact2()));
		run.stage = Stage.SUBMITTING;
		BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " queue submission");
		session.submit(() -> {
			if (!current(run, project)) {
				BezierLoftDiagnostics.log("operation=" + run.operation.getName()
						+ " queued submission rejected: selection cancelled, project changed, or project busy");
				return;
			}
			BezierLoftDiagnostics.log("SUBMIT operation=" + run.operation.getName() + " object1="
					+ run.operation.getObject1() + " pose1=" + BezierLoftDiagnostics.pose(run.operation.getContact1())
					+ " object2=" + run.operation.getObject2() + " pose2="
					+ BezierLoftDiagnostics.pose(run.operation.getContact2()));
			Thread worker = session.addOp(run.operation);
			if (worker == null) {
				BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " addOp returned no worker");
				return;
			}
			BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " worker=" + worker.getName());
			try {
				worker.join();
			} catch (InterruptedException e) {
				BezierLoftDiagnostics
						.log("operation=" + run.operation.getName() + " interrupted while awaiting worker");
				Thread.currentThread().interrupt();
				return;
			}
			List<String> reported = run.operation.getNamesAddedInThisOperation();
			List<String> present = new ArrayList<>();
			for (CSG shape : run.project.getCurrentState())
				if (reported.contains(shape.getName()))
					present.add(shape.getName());
			BezierLoftDiagnostics.log("operation=" + run.operation.getName() + " worker exited; reportedOutputs="
					+ reported + " presentInProject=" + present);
			if (!current(run, project)) {
				BezierLoftDiagnostics.log("operation=" + run.operation.getName()
						+ " post-operation selection update skipped: run no longer current");
				return;
			}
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
