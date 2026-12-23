package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Accordion;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;

class AccordionSectionsTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void collapsesEveryLogicalSectionWithoutRequiringSkinsOrExpandedParents() throws Exception {
		onFx(() -> {
			TitledPane first = new TitledPane("First", new Pane());
			TitledPane second = new TitledPane("Second", new Pane());
			Accordion nested = new Accordion(first, second);
			assertTrue(first.isExpanded());
			assertTrue(second.isExpanded());
			TitledPane otherTab = new TitledPane("Other tab", new Pane());
			TabPane tabs = new TabPane(new Tab("Selected", new ScrollPane(nested)), new Tab("Other", otherTab));
			TitledPane outer = new TitledPane("Outer", tabs);
			outer.setExpanded(false);
			outer.setDisable(true);
			outer.setVisible(false);
			outer.setManaged(false);
			AccordionSections.collapseAll(outer, first, null, outer);
			for (TitledPane pane : new TitledPane[]{outer, first, second, otherTab})
				assertFalse(pane.isExpanded());
			assertNull(nested.getExpandedPane());
			assertTrue(outer.isDisable());
			assertFalse(outer.isVisible());
			assertFalse(outer.isManaged());
		});
	}

	@Test
	void skinnedAccordionsCollapseWithoutChangingUnrelatedPanels() throws Exception {
		onFx(() -> {
			TitledPane shape = new TitledPane("Shape", new Pane());
			TitledPane material = new TitledPane("Material", new Pane());
			shape.setAnimated(false);
			material.setAnimated(false);
			Accordion context = new Accordion(shape, material);
			TitledPane unrelated = new TitledPane("Unrelated", new Pane());
			VBox root = new VBox(context, unrelated);
			new Scene(root);
			root.applyCss();
			context.setExpandedPane(material);
			assertTrue(material.isExpanded());
			AccordionSections.collapseAll(context);
			AccordionSections.collapseAll(context);
			assertNull(context.getExpandedPane());
			assertFalse(shape.isExpanded());
			assertFalse(material.isExpanded());
			assertTrue(unrelated.isExpanded());
			context.setExpandedPane(shape);
			assertTrue(shape.isExpanded(), "Normal expansion remains available after collapse");
		});
	}

	@Test
	void directSceneChangesRequireJavaFx() {
		assertThrows(IllegalStateException.class, AccordionSections::collapseAll);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
