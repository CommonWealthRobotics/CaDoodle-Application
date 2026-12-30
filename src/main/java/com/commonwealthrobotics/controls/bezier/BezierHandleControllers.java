package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;

/** Owns one controller per operation; methods run on the FX thread. */
public final class BezierHandleControllers {
	private final List<BezierHandleController> controllers = new ArrayList<>();

	public void register(BezierLoftOperation operation, Supplier<BezierHandleController> factory) {
		for (BezierHandleController controller : controllers) {
			if (controller.getOperation() == operation) {
				controller.refresh();
				return;
			}
		}
		controllers.add(factory.get());
	}

	public void refresh(BezierLoftOperation operation) {
		for (BezierHandleController controller : controllers) {
			if (controller.getOperation() == operation)
				controller.refresh();
		}
	}

	public void cancelDrag() {
		for (BezierHandleController controller : controllers)
			controller.cancelDrag();
	}

	public List<BezierHandleController> getControllers() {
		return Collections.unmodifiableList(new ArrayList<>(controllers));
	}

	public void retainOperations(List<CaDoodleOperation> operations) {
		Iterator<BezierHandleController> iterator = controllers.iterator();
		while (iterator.hasNext()) {
			BezierHandleController controller = iterator.next();
			if (!BezierOperationOwnership.ownerOf(operations, controller.getOperation()).isPresent()) {
				controller.dispose();
				iterator.remove();
			}
		}
	}

	public void select(List<String> selected, List<CaDoodleOperation> appliedOperations) {
		Optional<BezierHandleController> match = Optional.empty();
		if (selected.size() == 1) {
			for (BezierHandleController controller : controllers) {
				BezierLoftOperation operation = controller.getOperation();
				if (BezierOperationOwnership.ownerOf(appliedOperations, operation).isPresent()
						&& operation.getNamesAddedInThisOperation().contains(selected.get(0))) {
					if (match.isPresent()) {
						// Ambiguous ownership must never activate two controllers.
						hide();
						return;
					}
					match = Optional.of(controller);
				}
			}
		}
		for (BezierHandleController controller : controllers) {
			if (match.isPresent() && match.get() == controller)
				controller.setDisplayObject(selected.get(0));
			controller.setSelected(match.isPresent() && match.get() == controller);
		}
	}

	public void updateControls() {
		//Log.debug("Updating Bezier handles");
		for (BezierHandleController controller : controllers) {
			controller.updateControls();
		}
	}

	public void hide() {
		for (BezierHandleController controller : controllers) {
			controller.setSelected(false);
		}
	}

	/** Hide visuals without changing controller or object selection. */
	public void hideEditingControls() {
		for (BezierHandleController controller : controllers)
			controller.hideEditingControls();
	}

	public void clear() {
		for (BezierHandleController controller : controllers) {
			controller.dispose();
		}
		controllers.clear();
	}
}
