package com.commonwealthrobotics.robot;

import java.util.List;
import java.util.Optional;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.creature.PhysicsWidget;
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
	private Optional<CaDoodleFile> boundFile = Optional.empty();
	private volatile Optional<PhysicsWidget> widget = Optional.empty();
	private volatile boolean initializing;
	private volatile boolean closed;

	RobotPhysicsPanel(ActiveProject project) {
		this.project = project;
		project.addListener(this);
		refresh();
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
					PhysicsWidget controls = new PhysicsWidget(current.get(), RobotText.bundle());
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
