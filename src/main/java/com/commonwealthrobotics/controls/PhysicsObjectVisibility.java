package com.commonwealthrobotics.controls;

import java.util.IdentityHashMap;
import java.util.Map;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.beans.value.ChangeListener;
import javafx.scene.Node;

/** FX-thread-only visibility override; never changes serialized CAD flags. */
final class PhysicsObjectVisibility {
	private final Map<Node, Boolean> original = new IdentityHashMap<>();
	private final ChangeListener<Boolean> keepHidden = (observable, previous, visible) -> {
		if (visible)
			((javafx.beans.property.BooleanProperty) observable).set(false);
	};

	void hide(Map<CSG, SelectionSession.MeshHolder> meshes) {
		for (Map.Entry<CSG, SelectionSession.MeshHolder> entry : meshes.entrySet()) {
			if (!entry.getKey().getStorage().getValue("no-physics").isPresent())
				continue;
			SelectionSession.MeshHolder holder = entry.getValue();
			hide(holder.getDisplay());
			hide(holder.getHalo());
			hide(holder.edges);
		}
	}

	private void hide(Node node) {
		if (node == null || original.containsKey(node))
			return;
		original.put(node, node.isVisible());
		node.setVisible(false);
		node.visibleProperty().addListener(keepHidden);
	}

	void restore() {
		for (Map.Entry<Node, Boolean> entry : original.entrySet()) {
			Node node = entry.getKey();
			node.visibleProperty().removeListener(keepHidden);
			node.setVisible(entry.getValue());
		}
		original.clear();
	}
}
