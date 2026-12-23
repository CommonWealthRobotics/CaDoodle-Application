package com.commonwealthrobotics.controls;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Accordion;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TitledPane;

/** Collapse logical content; include sections whose skins are not created yet. */
public final class AccordionSections {
	private AccordionSections() {
	}

	public static void collapseAll(Node... roots) {
		if (!Platform.isFxApplicationThread())
			throw new IllegalStateException("Accordion sections must be collapsed on the JavaFX thread");
		Set<Node> visited = Collections.newSetFromMap(new IdentityHashMap<Node, Boolean>());
		for (Node root : roots)
			collapse(root, visited);
	}

	private static void collapse(Node node, Set<Node> visited) {
		if (node == null || !visited.add(node))
			return;
		if (node instanceof Accordion) {
			Accordion accordion = (Accordion) node;
			ArrayList<TitledPane> panes = new ArrayList<>(accordion.getPanes());
			accordion.setExpandedPane(null);
			for (TitledPane pane : panes)
				collapse(pane, visited);
		}
		if (node instanceof TitledPane) {
			TitledPane pane = (TitledPane) node;
			pane.setExpanded(false);
			collapse(pane.getContent(), visited);
			collapse(pane.getGraphic(), visited);
		}
		if (node instanceof ScrollPane)
			collapse(((ScrollPane) node).getContent(), visited);
		if (node instanceof TabPane)
			for (Tab tab : ((TabPane) node).getTabs())
				collapse(tab.getContent(), visited);
		if (node instanceof Parent)
			for (Node child : new ArrayList<>(((Parent) node).getChildrenUnmodifiable()))
				collapse(child, visited);
	}
}
