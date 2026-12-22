package com.commonwealthrobotics.controls;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Iterator;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;

/** Disable panel roots without changing their layout or descendant control states. */
public final class EditorPanelSuppression {
	private final Map<Node, Boolean> previousDisable = new IdentityHashMap<>();

	/** Call on JavaFX; absent optional FXML panels may be null. */
	public void setSuppressed(boolean suppressed, Node... panels) {
		if (!Platform.isFxApplicationThread())
			throw new IllegalStateException("Panel suppression must run on the JavaFX thread");
		if (suppressed) {
			for (Node panel : panels) {
				if (panel == null)
					continue;
				previousDisable.putIfAbsent(panel, panel.isDisable());
				panel.setDisable(true);
			}
		} else {
			for (Map.Entry<Node, Boolean> entry : previousDisable.entrySet())
				entry.getKey().setDisable(entry.getValue());
			previousDisable.clear();
		}
	}

	/** Exempt a subtree and its ancestors; suppress sibling branches instead. */
	public void setSuppressedExcept(boolean suppressed, Node interactive, Node... panels) {
		if (!Platform.isFxApplicationThread())
			throw new IllegalStateException("Panel suppression must run on the JavaFX thread");
		if (!suppressed || interactive == null) {
			setSuppressed(suppressed, panels);
			return;
		}
		Iterator<Map.Entry<Node, Boolean>> previous = previousDisable.entrySet().iterator();
		while (previous.hasNext()) {
			Map.Entry<Node, Boolean> entry = previous.next();
			if (contains(entry.getKey(), interactive) || contains(interactive, entry.getKey())) {
				entry.getKey().setDisable(entry.getValue());
				previous.remove();
			}
		}
		for (Node panel : panels)
			suppressExcept(panel, interactive);
	}

	private void suppressExcept(Node panel, Node interactive) {
		if (panel == null || contains(interactive, panel))
			return;
		if (contains(panel, interactive)) {
			for (Node child : ((Parent) panel).getChildrenUnmodifiable())
				suppressExcept(child, interactive);
		} else {
			previousDisable.putIfAbsent(panel, panel.isDisable());
			panel.setDisable(true);
		}
	}

	private static boolean contains(Node ancestor, Node node) {
		for (Node current = node; current != null; current = current.getParent())
			if (current == ancestor)
				return true;
		return false;
	}
}
