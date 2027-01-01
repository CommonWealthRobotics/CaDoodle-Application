package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;

import javafx.application.Platform;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;

class RobotPartsTabTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void projectBomLoadsOnWorkerAndPublishesOnlyOnUi() throws Exception {
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			VBox content = new VBox();
			Tab tab = new Tab();
			RobotPartsTab panel = new RobotPartsTab(tab, content, workers::add, ui::add, failure -> fail(failure));
			new TabPane(tab);
			CaDoodleFile project = project();
			panel.refresh(project);
			verify(project, never()).getBom();
			assertFalse(content.getChildren().get(0) instanceof TableView);
			workers.remove().run();
			verify(project).getBom();
			assertFalse(content.getChildren().get(0) instanceof TableView);
			ui.remove().run();
			assertTrue(content.getChildren().get(0) instanceof TableView);
		});
	}

	@Test
	void inactiveTabsDoNotLoadAndStaleResultsCannotReplaceClearOrNewerRequests() throws Exception {
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			VBox content = new VBox();
			Tab tab = new Tab();
			RobotPartsTab panel = new RobotPartsTab(tab, content, workers::add, ui::add, failure -> fail(failure));
			CaDoodleFile project = project();
			panel.refresh(project);
			assertTrue(workers.isEmpty());
			Tab other = new Tab();
			TabPane tabs = new TabPane(tab, other);
			panel.refresh(project);
			workers.remove().run();
			panel.clear();
			ui.remove().run();
			assertFalse(content.getChildren().get(0) instanceof TableView);
			panel.refresh(project);
			workers.remove().run();
			panel.refresh(project);
			ui.remove().run();
			assertFalse(content.getChildren().get(0) instanceof TableView);
			workers.remove().run();
			tabs.getSelectionModel().select(other);
			ui.remove().run();
			assertFalse(content.getChildren().get(0) instanceof TableView);
		});
	}

	@Test
	void failuresAreReportedAndNextRefreshCanSucceed() throws Exception {
		onFx(() -> {
			List<Exception> errors = new ArrayList<>();
			VBox content = new VBox();
			Tab tab = new Tab();
			RobotPartsTab panel = new RobotPartsTab(tab, content, Runnable::run, Runnable::run, errors::add);
			new TabPane(tab);
			CaDoodleFile project = mock(CaDoodleFile.class);
			VitaminBomManager manager = mock(VitaminBomManager.class);
			when(manager.getVitamins()).thenReturn(Collections.emptyList());
			when(project.getBom()).thenThrow(new IllegalStateException("Offline")).thenReturn(manager);
			panel.refresh(project);
			assertEquals(1, errors.size());
			assertFalse(content.getChildren().get(0) instanceof TableView);
			panel.refresh(project);
			assertTrue(content.getChildren().get(0) instanceof TableView);
		});
	}

	@Test
	void rendersQuantitiesPricesAndLineTotalsInScrollableNonClosableTab() throws Exception {
		onFx(() -> {
			VBox content = new VBox();
			Tab tab = new Tab();
			RobotPartsTab panel = new RobotPartsTab(tab, content, Runnable::run, Runnable::run,
					failure -> fail(failure));
			RobotBomViewModel.Row priced = new RobotBomViewModel.Row("motor", "small", 3,
					Optional.of(new BigDecimal("0.10")));
			RobotBomViewModel.Row missing = new RobotBomViewModel.Row("script", "part", 1, Optional.empty());
			panel.render(new RobotBomViewModel(Arrays.asList(priced, missing)));
			TableView<?> table = (TableView<?>) content.getChildren().get(0);
			assertEquals(2, table.getItems().size());
			assertEquals(5, table.getColumns().size());
			assertEquals("motor", table.getColumns().get(0).getCellData(0));
			assertEquals("small", table.getColumns().get(1).getCellData(0));
			assertEquals("3", table.getColumns().get(2).getCellData(0));
			assertNotEquals(table.getColumns().get(3).getCellData(0), table.getColumns().get(4).getCellData(0));
			assertEquals(table.getColumns().get(3).getCellData(1), table.getColumns().get(4).getCellData(1));
			assertEquals(4, content.getChildren().size());
			panel.render(new RobotBomViewModel(Collections.singletonList(priced)));
			assertEquals(2, content.getChildren().size());
			panel.clear();
			assertSame(tab, panel.getTab());
			assertFalse(tab.isClosable());
			ScrollPane scroll = (ScrollPane) tab.getContent();
			assertTrue(scroll.isFitToWidth());
			assertTrue(scroll.isFitToHeight());
			assertSame(content, scroll.getContent());
		});
	}

	private static CaDoodleFile project() {
		CaDoodleFile project = mock(CaDoodleFile.class);
		VitaminBomManager manager = mock(VitaminBomManager.class);
		when(manager.getVitamins()).thenReturn(Collections.emptyList());
		when(project.getBom()).thenReturn(manager);
		return project;
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
