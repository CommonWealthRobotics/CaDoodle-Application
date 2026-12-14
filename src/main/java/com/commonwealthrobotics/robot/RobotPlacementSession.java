package com.commonwealthrobotics.robot;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.event.EventHandler;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.transform.Affine;

/** Owns robot placement from queued preparation through confirmation or cancellation. */
final class RobotPlacementSession {
	@FunctionalInterface
	interface PlacementAction {
		void place(TransformNR pose) throws Exception;
	}

	private enum State {
		IDLE, PREPARING, ACTIVE
	}

	private final SelectionSession session;
	private final WorkplaneManager workplane;
	private final Runnable afterEscape;
	private final AtomicLong revision = new AtomicLong();
	private State state = State.IDLE;
	private Optional<Scene> keyScene = Optional.empty();
	private Optional<Runnable> selection = Optional.empty();
	private final EventHandler<KeyEvent> escape = this::onKeyPressed;

	RobotPlacementSession(SelectionSession session, WorkplaneManager workplane, Runnable afterEscape) {
		this.session = session;
		this.workplane = workplane;
		this.afterEscape = afterEscape;
	}

	void start(Scene scene, BooleanSupplier supported, Supplier<CSG> indicator, PlacementAction action) {
		cancel();
		workplane.cancel();
		long request = revision.incrementAndGet();
		state = State.PREPARING;
		keyScene = Optional.of(scene);
		scene.addEventFilter(KeyEvent.KEY_PRESSED, escape);
		session.submit(() -> {
			try {
				if (revision.get() != request)
					return;
				if (!supported.getAsBoolean()) {
					BowlerStudio.runLater(() -> cancelIfCurrent(request));
					return;
				}
				CSG preview = indicator.get();
				BowlerStudio.runLater(() -> activate(request, preview, action));
			} catch (Exception failure) {
				Log.error(failure);
				BowlerStudio.runLater(() -> cancelIfCurrent(request));
			}
		});
	}

	private void activate(long request, CSG preview, PlacementAction action) {
		if (revision.get() != request || state != State.PREPARING)
			return;
		boolean workplaneInOrigin = !workplane.isWorkplaneNotOrigin();
		state = State.ACTIVE;
		session.setMode(SpriteDisplayMode.PLACING);
		workplane.setIndicator(preview, new Affine());
		Runnable selected = () -> selected(request, workplaneInOrigin, action);
		selection = Optional.of(selected);
		workplane.setOnSelectEvent(selected);
		workplane.activate();
		session.setKeyBindingFocus();
	}

	private void selected(long request, boolean workplaneInOrigin, PlacementAction action) {
		if (revision.get() != request || state != State.ACTIVE)
			return;
		boolean confirmed = workplane.isClicked();
		Optional<TransformNR> pose = confirmed
				? Optional.of(workplane.getCurrentAbsolutePose().copy())
				: Optional.empty();
		// Confirmation commits the operation; release placement input before queuing the model change.
		finish();
		if (!pose.isPresent())
			return;
		long completion = revision.get();
		session.submit(() -> {
			try {
				action.place(pose.get());
				if (revision.get() == completion) {
					workplane.completeObjectPlacement(workplaneInOrigin);
					workplane.placeWorkplaneVisualization();
				}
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

	private void onKeyPressed(KeyEvent event) {
		if (state == State.ACTIVE
				&& !selection.filter(callback -> callback == workplane.getOnSelectEvent()).isPresent()) {
			finish();
			return;
		}
		if (event.getCode() == KeyCode.ESCAPE && state != State.IDLE) {
			event.consume();
			cancel();
			afterEscape.run();
		}
	}

	void cancel() {
		if (state == State.IDLE)
			return;
		finish();
		workplane.cancel();
		session.setMode(SpriteDisplayMode.Default);
		session.setKeyBindingFocus();
	}

	private void cancelIfCurrent(long request) {
		if (revision.get() == request)
			cancel();
	}

	private void finish() {
		revision.incrementAndGet();
		state = State.IDLE;
		selection = Optional.empty();
		keyScene.ifPresent(scene -> scene.removeEventFilter(KeyEvent.KEY_PRESSED, escape));
		keyScene = Optional.empty();
	}
}
