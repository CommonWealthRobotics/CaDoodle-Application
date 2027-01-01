package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.robot.gamecontroller.FxmlJogWidget;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

class RobotLabButtonLabelTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void labelFollowsSelectedRobotAndResetsForOrdinaryOrEmptySelection() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			RobotLab lab = mock(RobotLab.class, CALLS_REAL_METHODS);
			SelectionSession session = mock(SelectionSession.class);
			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
			robots.put("robot", mock(MobileBaseBuilder.class));
			when(project.get()).thenReturn(file);
			when(project.isOpen()).thenReturn(true);
			when(file.getRobots()).thenReturn(robots);
			when(session.selectedSnapshot()).thenReturn(Collections.singletonList("shape"));
			when(session.numberSelected()).thenReturn(1);
			CSG shape = mock(CSG.class);
			when(session.getSelectedCSG(any())).thenReturn(Collections.singletonList(shape));
			Button button = new Button(RobotText.text("mainwindow.make_robot"));
			Tab body = new Tab();
			Tab head = new Tab();
			Tab advanced = new Tab();
			RobotScriptsTab scripts = new RobotScriptsTab(new Tab(), new VBox(), taskToRun -> {
				fail("Unselected scripts tab should not schedule work");
			});
			FxmlJogWidget jog = new FxmlJogWidget((name, value) -> {
			});
			set(lab, "session", session);
			set(lab, "ap", project);
			set(lab, "makeRobotButton", button);
			set(lab, "calibrationStand",
					new RobotCalibrationStandAction(session, project, Optional::empty, new Button(), () -> {
					}));
			set(lab, "baseRobotBox", new VBox());
			set(lab, "bodyTab", body);
			set(lab, "headTab", head);
			set(lab, "advancedTab", advanced);
			set(lab, "robotLabTabPane", new TabPane(body, head, advanced));
			set(lab, "robotBasePanel", new GridPane());
			set(lab, "scriptsTab", scripts);
			set(lab, "partsTab", new RobotPartsTab(new Tab(), new VBox(), taskToRun -> {
				fail("Unselected parts tab should not schedule work");
			}));
			set(lab, "firmwareTab", new RobotFirmwareTab(new Tab(), new VBox(), taskToRun -> {
				fail("Unselected firmware tab should not schedule work");
			}));
			set(lab, "jogController", jog);
			set(lab, "restoringBuilders", true);

			when(shape.getMobileBaseName()).thenReturn(Optional.empty());
			refresh(lab);
			assertEquals(RobotText.text("mainwindow.make_robot"), button.getText());
			assertFalse(button.isDisabled());

			when(shape.getMobileBaseName()).thenReturn(Optional.of("robot"));
			refresh(lab);
			assertEquals("Move Feducial", button.getText());
			assertFalse(button.isDisabled());

			when(shape.getMobileBaseName()).thenReturn(Optional.of("missing-robot"));
			refresh(lab);
			assertEquals(RobotText.text("mainwindow.make_robot"), button.getText());

			when(shape.getMobileBaseName()).thenReturn(Optional.of("robot"));
			refresh(lab);
			assertEquals("Move Feducial", button.getText());
			when(session.getSelectedCSG(any())).thenReturn(Collections.emptyList());
			when(session.numberSelected()).thenReturn(0);
			refresh(lab);
			assertEquals(RobotText.text("mainwindow.make_robot"), button.getText());
			assertTrue(button.isDisabled());
			return null;
		});
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}

	private static void refresh(RobotLab lab) throws Exception {
		for (String name : new String[]{"searchForBuilder", "setupTabs"}) {
			Method method = RobotLab.class.getDeclaredMethod(name);
			method.setAccessible(true);
			method.invoke(lab);
		}
	}

	private static void set(RobotLab lab, String name, Object value) throws Exception {
		Field field = RobotLab.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(lab, value);
	}
}
