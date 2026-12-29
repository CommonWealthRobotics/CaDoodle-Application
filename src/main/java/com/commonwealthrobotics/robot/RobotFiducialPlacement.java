package com.commonwealthrobotics.robot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.event.EventHandler;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/** Owns create-then-place and repeat fiducial placement on a frozen selection. */
final class RobotFiducialPlacement {
	@FunctionalInterface
	interface MarkerLoader {
		List<CSG> load(CaDoodleFile file) throws Exception;
	}

	private enum State {
		IDLE, PREPARING, ACTIVE
	}

	private final SelectionSession session;
	private final ActiveProject project;
	private final WorkplaneManager workplane;
	private final Runnable refresh;
	private final MarkerLoader marker;
	private final Supplier<MakeRobot> createRobot;
	private final AtomicLong revision = new AtomicLong();
	private volatile boolean creating;
	private volatile State state = State.IDLE;
	private Optional<Scene> scene = Optional.empty();
	private volatile Set<String> targets = Collections.emptySet();
	private final EventHandler<KeyEvent> escape = event -> {
		if (event.getCode() == KeyCode.ESCAPE && state != State.IDLE) {
			event.consume();
			cancel();
		}
	};

	RobotFiducialPlacement(SelectionSession session, ActiveProject project, WorkplaneManager workplane,
			Runnable refresh) {
		this(session, project, workplane, refresh, RobotFiducialMarker::load);
	}

	RobotFiducialPlacement(SelectionSession session, ActiveProject project, WorkplaneManager workplane,
			Runnable refresh, MarkerLoader marker) {
		this(session, project, workplane, refresh, marker, MakeRobot::new);
	}

	RobotFiducialPlacement(SelectionSession session, ActiveProject project, WorkplaneManager workplane,
			Runnable refresh, MarkerLoader marker, Supplier<MakeRobot> createRobot) {
		this.session = session;
		this.project = project;
		this.workplane = workplane;
		this.refresh = refresh;
		this.marker = marker;
		this.createRobot = createRobot;
	}

	void start(Scene keyScene) {
		Objects.requireNonNull(keyScene, "scene");
		cancel();
		if (session.isPhysicsActive() || !project.isOpen() || project.get().isOperationRunning())
			return;
		List<String> names = new ArrayList<>(session.selectedSnapshot());
		if (names.isEmpty())
			return;
		CaDoodleFile file = project.get();
		Optional<String> owner;
		try {
			owner = owner(file, names);
		} catch (IllegalArgumentException invalidSelection) {
			Log.error(invalidSelection);
			return;
		}
		session.cancelOperationModes();
		workplane.cancel();
		long request = revision.incrementAndGet();
		targets = Collections.unmodifiableSet(new HashSet<>(names));
		state = State.PREPARING;
		scene = Optional.of(keyScene);
		keyScene.addEventFilter(KeyEvent.KEY_PRESSED, escape);
		session.submit(() -> prepare(request, file, names, owner));
	}

	private void prepare(long request, CaDoodleFile file, List<String> names, Optional<String> existing) {
		try {
			if (!current(request, file)) {
				BowlerStudio.runLater(() -> cancelIfCurrent(request));
				return;
			}
			String robotName;
			if (existing.isPresent()) {
				robotName = existing.get();
			} else {
				MakeRobot create = createRobot.get();
				create.setNames(names);
				creating = true;
				try {
					project.addOp(create).join();
				} finally {
					creating = false;
				}
				robotName = create.getName();
			}
			if (!current(request, file)) {
				BowlerStudio.runLater(() -> cancelIfCurrent(request));
				return;
			}
			if (!file.getRobots().containsKey(robotName))
				throw new IllegalStateException("Robot builder is unavailable after creation");
			if (!owner(file, names).filter(robotName::equals).isPresent())
				throw new IllegalStateException("Selected objects were not assigned to the robot");
			List<CSG> preview = marker.load(file);
			BowlerStudio.runLater(() -> activate(request, file, names, robotName, preview));
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			Log.error(interrupted);
			BowlerStudio.runLater(() -> cancelIfCurrent(request));
		} catch (Exception failure) {
			Log.error(failure);
			BowlerStudio.runLater(() -> cancelIfCurrent(request));
		}
	}

	private void activate(long request, CaDoodleFile file, List<String> names, String robotName, List<CSG> preview) {
		if (!current(request, file)) {
			cancelIfCurrent(request);
			return;
		}
		if (!targets.equals(new HashSet<>(session.selectedSnapshot()))) {
			cancelIfCurrent(request);
			return;
		}
		session.selectAllFromCurrentState(names);
		if (!current(request, file))
			return;
		state = State.ACTIVE;
		session.setMode(SpriteDisplayMode.PLACING);
		workplane.pickObjectContact(names, preview, (name, pose) -> confirm(request, file, robotName, names, pose),
				() -> cancelIfCurrent(request));
		session.setKeyBindingFocus();
		refresh.run();
	}

	private void confirm(long request, CaDoodleFile file, String robotName, List<String> names, TransformNR pose) {
		if (!current(request, file) || state != State.ACTIVE)
			return;
		TransformNR picked = pose.copy();
		finish();
		session.submit(() -> {
			if (!project.isOpen() || project.get() != file || session.isPhysicsActive()
					|| project.isDisableRegenerate())
				return;
			try {
				MakeRobot creation = creation(file, robotName);
				TransformNR global = file.getRobots().get(robotName).getMobileBase().getFiducialToGlobalTransform()
						.copy();
				TransformNR local = global.inverse().times(picked);
				creation.setFiducialLocation(local);
				Thread regeneration = project.regenerateFrom(file, creation);
				if (regeneration == null)
					throw new IllegalStateException("Robot fiducial regeneration was not started");
				regeneration.join();
				if (!project.isOpen() || project.get() != file)
					return;
				RobotBodyTransforms.setPose(file.getRobots().get(robotName).getMobileBase(), global);
				project.save();
				session.selectAll(names);
				refresh.run();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				Log.error(interrupted);
			} catch (Exception failure) {
				Log.error(failure);
			} finally {
				session.setKeyBindingFocus();
			}
		});
	}

	void selectionChanged() {
		if (state != State.IDLE && !targets.equals(new HashSet<>(session.selectedSnapshot())))
			invalidate();
	}

	void operationStarted() {
		if (!creating && state != State.IDLE)
			invalidate();
	}

	private void invalidate() {
		long request = revision.incrementAndGet();
		BowlerStudio.runLater(() -> cancelIfCurrent(request));
	}

	void cancel() {
		if (state == State.IDLE)
			return;
		boolean active = state == State.ACTIVE;
		finish();
		if (active)
			workplane.cancel();
		session.setMode(SpriteDisplayMode.Default);
		session.setKeyBindingFocus();
	}

	private boolean current(long request, CaDoodleFile file) {
		return revision.get() == request && project.isOpen() && project.get() == file && !session.isPhysicsActive();
	}

	private void cancelIfCurrent(long request) {
		if (revision.get() == request)
			cancel();
	}

	private void finish() {
		revision.incrementAndGet();
		state = State.IDLE;
		targets = Collections.emptySet();
		scene.ifPresent(value -> value.removeEventFilter(KeyEvent.KEY_PRESSED, escape));
		scene = Optional.empty();
	}

	private static Optional<String> owner(CaDoodleFile file, List<String> names) {
		Set<String> owners = new HashSet<>();
		Set<String> found = new HashSet<>();
		boolean unowned = false;
		for (CSG part : file.getCurrentState()) {
			if (!names.contains(part.getName()))
				continue;
			found.add(part.getName());
			Optional<String> robot = part.getMobileBaseName();
			if (robot.isPresent())
				owners.add(robot.get());
			else
				unowned = true;
		}
		if (!found.equals(new HashSet<>(names)) || owners.size() > 1 || (unowned && !owners.isEmpty()))
			throw new IllegalArgumentException("Select objects from one robot or unassigned body objects");
		return owners.stream().findFirst();
	}

	private static MakeRobot creation(CaDoodleFile file, String robotName) {
		for (CaDoodleOperation operation : file.getOperations())
			if (operation instanceof MakeRobot && robotName.equals(((MakeRobot) operation).getName()))
				return (MakeRobot) operation;
		throw new IllegalStateException("The selected robot has no Make Robot operation");
	}
}
