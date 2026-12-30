package com.commonwealthrobotics.robot;

import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import java.util.function.Supplier;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.FailedToApplyOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;
import com.neuronrobotics.sdk.common.Log;

import javafx.scene.control.Button;
import eu.mihosoft.vrl.v3d.CSG;

/** Captures the selected robot before queueing stand generation. */
final class RobotCalibrationStandAction {
	private final SelectionSession session;
	private final ActiveProject project;
	private final Supplier<Optional<String>> selectedRobot;
	private final Button button;
	private final Runnable prepare;

	RobotCalibrationStandAction(SelectionSession session, ActiveProject project,
			Supplier<Optional<String>> selectedRobot, Button button, Runnable prepare) {
		this.session = session;
		this.project = project;
		this.selectedRobot = selectedRobot;
		this.button = button;
		this.prepare = prepare;
		button.setOnAction(event -> run());
		refresh();
	}

	void refresh() {
		boolean selected = project.isOpen() && selectedRobot.get().isPresent();
		button.setVisible(selected);
		button.setManaged(selected);
		button.setDisable(!selected || session.isPhysicsActive() || busy(project.get()));
	}

	void run() {
		if (!project.isOpen() || session.isPhysicsActive() || busy(project.get()))
			return;
		Optional<String> robot = selectedRobot.get();
		if (!robot.isPresent())
			return;
		CaDoodleFile file = project.get();
		String name = robot.get();
		prepare.run();
		session.setKeyBindingFocus();
		session.submit(() -> {
			if (!project.isOpen() || project.get() != file || busy(file) || session.isPhysicsActive()
					|| !file.getRobots().containsKey(name))
				return;
			try {
				Optional<CalibrationStand> existing = existingStand(file, name);
				CalibrationStand operation = existing.orElseGet(() -> new CalibrationStand().setRobotName(name));
				Thread worker = existing.isPresent()
						? project.regenerateFrom(file, operation)
						: session.addOp(operation);
				if (worker == null)
					return;
				worker.join();
				if (project.isOpen() && project.get() == file) {
					if (existing.isPresent())
						project.save();
					List<String> outputs = new ArrayList<>();
					for (CSG shape : file.getCurrentState())
						if (operation.getNamesAddedInThisOperation().contains(shape.getName()))
							outputs.add(shape.getName());
					if (!outputs.isEmpty())
						session.selectAll(outputs);
				}
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				Log.error(interrupted);
			} catch (FailedToApplyOperation failure) {
				Log.error(failure);
			}
		});
	}

	private static boolean busy(CaDoodleFile file) {
		return file.isOperationRunning() || file.isRegenerating() || file.isInitializing();
	}

	private static Optional<CalibrationStand> existingStand(CaDoodleFile file, String robotName) {
		List<CaDoodleOperation> operations = file.getOperations();
		// Start at the earliest applied stand; replay also updates any later operations;
		for (int i = 0; i < file.getCurrentIndex() && i < operations.size(); i++) {
			CaDoodleOperation operation = operations.get(i);
			if (operation instanceof CalibrationStand) {
				CalibrationStand stand = (CalibrationStand) operation;
				if (robotName.equals(stand.getRobotName()))
					return Optional.of(stand);
			}
		}
		return Optional.empty();
	}
}
