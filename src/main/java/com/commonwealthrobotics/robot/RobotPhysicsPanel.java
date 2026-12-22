package com.commonwealthrobotics.robot;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SelectionPhysicsDisplay;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.creature.PhysicsWidget;
import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsDisplay;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICaDoodleStateUpdate;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.VBox;

/** Binds the physics controls to the active document rather than the selected robot. */
final class RobotPhysicsPanel extends VBox implements ICaDoodleStateUpdate, AutoCloseable {
	private final ActiveProject project;
	private final Supplier<CaDoodlePhysicsDisplay> displays;
	private final Consumer<Boolean> physicsActivity;
	private final Set<Object> activeSessions = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
	private Optional<CaDoodleFile> boundFile = Optional.empty();
	private volatile Optional<PhysicsWidget> widget = Optional.empty();
	private volatile boolean initializing;
	private volatile boolean closed;

	RobotPhysicsPanel(ActiveProject project) {
		this(project, CaDoodlePhysicsDisplay::cachedMeshes, active -> {
		});
	}

	RobotPhysicsPanel(ActiveProject project, SelectionSession session) {
		this(project, () -> new SelectionPhysicsDisplay(session), session::setPhysicsActive);
	}

	private RobotPhysicsPanel(ActiveProject project, Supplier<CaDoodlePhysicsDisplay> displays,
			Consumer<Boolean> physicsActivity) {
		this.project = project;
		this.displays = displays;
		this.physicsActivity = physicsActivity;
		project.addListener(this);
		refresh();
	}

	private synchronized void sessionActivity(Object token, boolean active) {
		boolean wasActive = !activeSessions.isEmpty();
		if (active)
			activeSessions.add(token);
		else
			activeSessions.remove(token);
		if (wasActive != !activeSessions.isEmpty())
			physicsActivity.accept(!activeSessions.isEmpty());
	}

	private void refresh() {
		BowlerStudio.runLater(() -> {
			if (closed)
				return;
			Optional<CaDoodleFile> current = project.isOpen() ? Optional.of(project.get()) : Optional.empty();
			if (!current.equals(boundFile)) {
				widget.ifPresent(PhysicsWidget::close);
				widget = Optional.empty();
				boundFile = current;
				getChildren().clear();
				if (current.isPresent()) {
					Object token = new Object();
					PhysicsWidget controls = new PhysicsWidget(current.get(), RobotText.bundle(), displays.get());
					controls.setSessionActiveListener(active -> sessionActivity(token, active));
					widget = Optional.of(controls);
					getChildren().add(controls);
				}
			}
			setDisable(initializing || !current.isPresent() || !current.get().isInitialized());
		});
	}

	void stop() {
		widget.ifPresent(PhysicsWidget::stop);
	}

	@Override
	public void close() {
		closed = true;
		project.removeListener(this);
		widget.ifPresent(PhysicsWidget::close);
	}

	@Override
	public void onUpdate(List<CSG> currentState, CaDoodleOperation source, CaDoodleFile file) {
		refresh();
	}

	@Override
	public void onOperationStart(CaDoodleOperation source) {
		stop();
	}

	@Override
	public void onInitializationStart() {
		initializing = true;
		stop();
		refresh();
	}

	@Override
	public void onInitializationDone() {
		initializing = false;
		refresh();
	}

	@Override
	public void onRegenerateStart(CaDoodleOperation source) {
		initializing = true;
		stop();
		refresh();
	}

	@Override
	public void onRegenerateDone() {
		initializing = false;
		refresh();
	}

	@Override
	public void onSaveSuggestion() {
	}

	@Override
	public void onWorkplaneChange(TransformNR newWP) {
	}

	@Override
	public void onTimelineUpdate(int numberOfNew, WritableImage image) {
	}
}
