package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.robot.gamecontroller.FxmlJogWidget;
import com.commonwealthrobotics.robot.gamecontroller.MobileBaseJogController;
import com.commonwealthrobotics.robot.gamecontroller.RobotControllerScriptSession;
import com.commonwealthrobotics.robot.gamecontroller.GroovyControllerMapping;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.LimbType;
import com.neuronrobotics.bowlerstudio.creature.JogThread;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.application.Platform;
import javafx.scene.PerspectiveCamera;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.image.WritableImage;
import javafx.scene.control.Button;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;

class RobotLabControllerTest {
	private static final String AXIS = "r-joy-up-down";
	@TempDir
	Path directory;
	private final List<Fixture> fixtures = new ArrayList<>();

	private Fixture fixture() throws Exception {
		Fixture result = new Fixture();
		fixtures.add(result);
		return result;
	}

	@AfterEach
	void closeMappings() throws Exception {
		onFx(() -> {
			for (Fixture fixture : fixtures) {
				((RobotControllerScriptSession) field("controllerScript").get(fixture.lab)).close();
				((MobileBaseJogController) field("baseJog").get(fixture.lab)).close();
			}
		});
	}

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void gameControlTabFollowsPartsAndFirmware() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			assertEquals(java.util.Arrays.asList(f.body, f.head, f.advanced), f.tabs.getTabs());
			f.select("first");
			f.refresh();
			RobotPartsTab parts = (RobotPartsTab) field("partsTab").get(f.lab);
			RobotFirmwareTab firmware = (RobotFirmwareTab) field("firmwareTab").get(f.lab);
			assertEquals(
					java.util.Arrays.asList(f.body, f.head, f.scripts, parts.getTab(), firmware.getTab(), f.advanced),
					f.tabs.getTabs());
		});
	}

	@Test
	void robotTabsRequireASelectedRobot() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			RobotPartsTab parts = (RobotPartsTab) field("partsTab").get(f.lab);
			RobotFirmwareTab firmware = (RobotFirmwareTab) field("firmwareTab").get(f.lab);
			List<Tab> robotTabs = java.util.Arrays.asList(f.scripts, parts.getTab(), firmware.getTab());
			robotTabs.forEach(tab -> assertFalse(f.tabs.getTabs().contains(tab)));
			f.refresh();
			robotTabs.forEach(tab -> assertFalse(f.tabs.getTabs().contains(tab)));

			f.select("first");
			f.refresh();
			robotTabs.forEach(tab -> assertFalse(tab.isDisabled()));
			assertTrue(f.tabs.getTabs().containsAll(robotTabs));

			CSG ordinary = mock(CSG.class);
			when(ordinary.getMobileBaseName()).thenReturn(Optional.empty());
			when(f.session.getSelectedCSG(any())).thenReturn(Collections.singletonList(ordinary));
			f.refresh();
			robotTabs.forEach(tab -> assertFalse(f.tabs.getTabs().contains(tab)));

			f.select("second");
			f.refresh();
			robotTabs.forEach(tab -> assertFalse(tab.isDisabled()));
			assertTrue(f.tabs.getTabs().containsAll(robotTabs));
			f.refresh();
			assertEquals(6, f.tabs.getTabs().size());
			when(f.session.getSelectedCSG(any())).thenReturn(Collections.emptyList());
			when(f.session.numberSelected()).thenReturn(0);
			f.refresh();
			robotTabs.forEach(tab -> assertFalse(f.tabs.getTabs().contains(tab)));

			f.select("missing-robot");
			f.refresh();
			robotTabs.forEach(tab -> assertFalse(f.tabs.getTabs().contains(tab)));
		});
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 1, 2})
	void hidingSelectedRobotTabReturnsToGameControl(int index) throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.tabs.getSelectionModel().select(2 + index);
			when(f.session.getSelectedCSG(any())).thenReturn(Collections.emptyList());
			when(f.session.numberSelected()).thenReturn(0);
			f.refresh();
			assertEquals(java.util.Arrays.asList(f.body, f.head, f.advanced), f.tabs.getTabs());
			assertSame(f.advanced, f.tabs.getSelectionModel().getSelectedItem());
		});
	}

	@Test
	void selectingAnotherRobotReattachesCachedLimbResources() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			when(f.firstBuilder.getCapibilities()).thenReturn(new ControllerFeatures());
			when(f.secondBuilder.getCapibilities()).thenReturn(new ControllerFeatures());
			LimbOption limb = mock(LimbOption.class);
			when(limb.getName()).thenReturn("Cached leg");
			when(limb.getType()).thenReturn(LimbType.leg);
			when(limb.getImage()).thenReturn(new WritableImage(1, 1));
			field("limbOptions").set(f.lab, new ArrayList<>(Collections.singletonList(limb)));
			GridPane grid = (GridPane) field("legsOptionGrid").get(f.lab);
			f.select("first");
			f.selectionChanged.get().run();
			f.queued.removeFirst().run();
			assertEquals(1, grid.getChildren().size());
			Node tile = grid.getChildren().get(0);
			grid.getChildren().clear();
			f.select("second");
			f.selectionChanged.get().run();
			f.queued.removeFirst().run();
			assertSame(f.secondBuilder, field("builder").get(f.lab));
			assertEquals(Collections.singletonList(tile), grid.getChildren());
			verify(limb).build(f.file);
		});
	}

	@Test
	void bindsTheSelectedRobotsExactBaseRatherThanTheFirstRobot() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			assertSame(f.firstBuilder, f.robots.values().iterator().next());
			f.select("second");
			f.refresh();
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			f.widget.setValue(AXIS, 0.75f);
			f.tick();
			assertForwardVelocity(f.secondBase, -150);
			f.assertNoMotion(f.firstBase);
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
		});
	}

	@Test
	void physicsKeepsJoystickBoundToFrozenSelectionWhenNewPickingIsDisabled() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			CSG selected = mock(CSG.class);
			when(selected.getName()).thenReturn("selected-shape");
			when(selected.getMobileBaseName()).thenReturn(Optional.of("first"));
			java.util.LinkedHashSet<CSG> selection = new java.util.LinkedHashSet<>(Collections.singleton(selected));
			when(f.session.getSelected()).thenReturn(selection);
			when(f.session.getSelectable()).thenAnswer(
					call -> f.session.isPhysicsActive() ? new ArrayList<CSG>() : new ArrayList<CSG>(selection));
			doCallRealMethod().when(f.session).getSelectedCSG(any(Iterable.class));
			f.refresh();
			assertEquals(Optional.of(f.firstBase), f.adapter.getMobileBase());
			when(f.session.isPhysicsActive()).thenReturn(true);
			invoke(f.lab, "updatePhysicsMode");
			assertTrue(f.session.getSelectable().isEmpty());
			f.widget.setValue(AXIS, -.75f);
			f.tick();
			assertEquals(Optional.of(f.firstBase), f.adapter.getMobileBase());
			assertForwardVelocity(f.firstBase, 150);
			assertSame(selection, f.session.getSelected());
			assertEquals(Collections.singleton(selected), selection);
			f.assertNoMotion(f.secondBase);
		});
	}

	@Test
	void walkingSpeedEditorTracksProfileCapabilityAndSelectedRobotsMotion() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			when(f.firstBuilder.getControllerScript(f.file)).thenReturn(
					new File("src/test/resources/robot-controller/mappingControl.groovy").getAbsoluteFile());
			f.select("first");
			f.refresh();
			TextField speed = (TextField) f.widget.getNode().lookup("#walkingSpeedInput");
			assertNotNull(speed);
			assertFalse(speed.isDisabled());
			assertTrue(f.adapter.supportsWalkingSpeedOverride());
			f.widget.setValue(AXIS, -.5f);
			f.tick();
			assertForwardVelocity(f.firstBase, 500 * f.widget.getWalkingSpeedMetersPerSecond());
			f.select("second");
			f.refresh();
			assertTrue(speed.isDisabled());
			assertFalse(f.adapter.supportsWalkingSpeedOverride());
			f.widget.setValue(AXIS, -.5f);
			f.tick();
			assertForwardVelocity(f.secondBase, 100);
		});
	}

	@Test
	void selectionCallbackDetachesImmediatelyThenQueuesRefreshAndClearsHeldAxes() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = fixture();
			fixture.set(f);
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.widget.setValue("l-joy-left-right", -0.5f);
			f.select("second");
		});
		Fixture f = fixture.get();
		// Keep the FX thread occupied; detachment must not wait for the queued UI reset;
		onFx(() -> {
			Thread selection = new Thread(f.selectionChanged.get());
			selection.start();
			selection.join(5000);
			assertFalse(selection.isAlive());
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			f.tick();
			f.assertNoMotion(f.firstBase);
			verify(f.scheduled.get(0)).cancel(false);
			assertEquals(1, f.queued.size(), "Selection must enqueue a fresh display update");
			f.assertNoMotion(f.secondBase);
		});
		onFx(() -> {
			assertEquals(0.0, f.widget.getValue(AXIS));
			assertEquals(0.0, f.widget.getValue("l-joy-left-right"));
			f.widget.setValue(AXIS, 0.5f);
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			f.refresh();
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
			assertEquals(0.0, f.widget.getValue(AXIS));
			f.widget.setValue(AXIS, -0.25f);
			f.tick();
			assertForwardVelocity(f.secondBase, 50);
			f.assertNoMotion(f.firstBase);
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"no-selection", "unrelated-selection", "no-scene", "inactive-tab", "closed", "disabled-tab",
			"disabled-widget", "disabled-parent", "hidden-widget", "unavailable", "missing-base"})
	void inactiveContextsDetachAndRejectFurtherInput(String context) throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			switch (context) {
				case "no-selection" :
					when(f.session.getSelectedCSG(any())).thenReturn(Collections.emptyList());
					when(f.session.numberSelected()).thenReturn(0);
					break;
				case "unrelated-selection" :
					f.select("not-a-robot");
					break;
				case "no-scene" :
					f.root.getChildren().clear();
					break;
				case "inactive-tab" :
					f.tabs.getSelectionModel().select(f.body);
					break;
				case "closed" :
					when(f.session.isRobotLabOpen()).thenReturn(false);
					f.lab.setRobotLabOpenState(false);
					break;
				case "disabled-tab" :
					f.advanced.setDisable(true);
					break;
				case "disabled-widget" :
					f.widget.getNode().setDisable(true);
					break;
				case "disabled-parent" :
					f.tabs.setDisable(true);
					break;
				case "hidden-widget" :
					f.widget.getNode().setVisible(false);
					break;
				case "unavailable" :
					when(f.firstBase.isAvailable()).thenReturn(false);
					break;
				case "missing-base" :
					when(f.firstBuilder.getMobileBase()).thenReturn(null);
					break;
				default :
					fail(context);
			}
			f.widget.setValue(AXIS, -0.5f);
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			f.widget.setValue(AXIS, 0.25f);
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			invoke(f.lab, "updateJogTarget");
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
		});
	}

	@Test
	void changedSelectionCannotUseThePreviouslyResolvedBuilder() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.select("second");
			f.widget.setValue(AXIS, 0.5f);
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			invoke(f.lab, "updateJogTarget");
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			f.tick();
			f.assertNoMotion(f.secondBase);
			f.refresh();
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
		});
	}

	@Test
	void replacementBaseOnTheSameBuilderRequiresFreshBindingAndClearsHeldInput() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			MobileBase replacement = mock(MobileBase.class);
			when(replacement.isAvailable()).thenReturn(true);
			when(f.firstBuilder.getMobileBase()).thenReturn(replacement);
			f.widget.setValue(AXIS, -0.5f);
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			invoke(f.lab, "setupTabs");
			assertEquals(Optional.of(replacement), f.adapter.getMobileBase());
			assertEquals(0.0, f.widget.getValue(AXIS));
			f.tick();
			f.assertNoMotion(replacement);
			f.assertNoMotion(f.firstBase);
			f.widget.setValue(AXIS, 0.25f);
			f.tick();
			assertForwardVelocity(replacement, -50);
			f.assertNoMotion(f.firstBase);
		});
	}

	@Test
	void staleBackgroundCompletionCannotRebindAfterDrawerCloses() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.lab.updateDisplay();
			assertEquals(1, f.queued.size());
			when(f.session.isRobotLabOpen()).thenReturn(false);
			f.lab.setRobotLabOpenState(false);
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			assertEquals(0.0, f.widget.getValue(AXIS));
			f.queued.removeFirst().run();
			assertTrue(f.queued.isEmpty());
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.widget.setValue(AXIS, -0.5f);
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
		});
	}

	@Test
	void selectionDuringPendingRefreshSchedulesAnotherWorker() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.lab.updateDisplay();
			f.select("second");
			f.selectionChanged.get().run();
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			f.tick();
			f.assertNoMotion(f.firstBase);
			assertEquals(1, f.queued.size());
			f.queued.removeFirst().run();
			assertEquals(1, f.queued.size(), "Selection during refresh must schedule a follow-up worker");
			f.queued.removeFirst().run();
			assertTrue(f.queued.isEmpty());
			verify(f.lab.getManager(), times(2)).update(f.secondBuilder);
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			f.widget.setValue(AXIS, 0.5f);
			f.tick();
			assertForwardVelocity(f.secondBase, -100);
		});
	}

	@Test
	void poseInputReachesSelectedBaseAndCancelClearsHeldModeAndAxes() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			HashMap<DHParameterKinematics, TransformNR> tips = new HashMap<>();
			TransformNR imu = new TransformNR();
			when(f.secondBase.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
			when(f.secondBase.getIMUFromCentroid()).thenReturn(imu);
			f.select("second");
			f.refresh();
			f.widget.setValue(AXIS, 0.5f);
			f.widget.setValue("y-mode", 1);
			f.tick();
			ArgumentCaptor<TransformNR> pose = ArgumentCaptor.forClass(TransformNR.class);
			verify(f.secondBase).pose(pose.capture(), any(TransformNR.class), eq(tips));
			assertEquals(-5, pose.getValue().getZ(), 1e-6);
			verify(f.secondBase).getLegs();
			f.assertNoMotion(f.firstBase);
			f.lab.onCancel();
			assertEquals(0.0, f.widget.getValue(AXIS));
			assertEquals(0.0, f.widget.getValue("y-mode"));
			f.tick();
			verify(f.secondBase, times(1)).pose(any(TransformNR.class), any(TransformNR.class), eq(tips));
			verify(f.secondBase, never()).DriveArc(any(TransformNR.class), anyDouble());
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
			f.widget.setValue(AXIS, -0.25f);
			f.tick();
			assertForwardVelocity(f.secondBase, 50);
		});
	}

	@Test
	void operationStartClosesHeldSenderBeforeOperationAndCancelledTicksCannotMove() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.tick();
			assertForwardVelocity(f.firstBase, -150);
			assertFalse(f.file.isOperationRunning());
			f.operationStarted.get().run();
			assertTrue(f.adapter.isClosed());
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			verify(f.executor).shutdown();
			verify(f.scheduled.get(0)).cancel(false);
			verify(f.firstBase, atLeastOnce()).stopDrive();
			assertEquals(0.0, f.widget.getValue(AXIS));
			when(f.file.isOperationRunning()).thenReturn(true);
			f.tick();
			f.tick();
			assertForwardVelocity(f.firstBase, -150);
			f.assertNoMotion(f.secondBase);
			verify(f.firstBase, never()).disconnect();
			verify(f.secondBase, never()).disconnect();
			verify(f.secondBase, never()).stopDrive();
		});
	}

	@Test
	void runningFileOperationRejectsFreshInputAndDisplayRebinding() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.operationStarted.get().run();
			when(f.file.isOperationRunning()).thenReturn(true);
			f.widget.setValue(AXIS, -0.5f);
			invoke(f.lab, "updateJogTarget");
			f.refresh();
			assertSame(f.adapter, field("baseJog").get(f.lab));
			assertTrue(f.adapter.isClosed());
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			assertEquals(1, f.executors.size());
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
		});
	}

	@Test
	void freshInputAfterOperationCreatesNewSenderWithoutHeldAxesOrMode() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("second");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.widget.setValue("l-joy-left-right", -0.5f);
			f.widget.setValue("y-mode", 1);
			f.operationStarted.get().run();
			when(f.file.isOperationRunning()).thenReturn(true);
			f.tick();
			when(f.file.isOperationRunning()).thenReturn(false);
			assertEquals(0.0, f.widget.getValue(AXIS));
			assertEquals(0.0, f.widget.getValue("l-joy-left-right"));
			assertEquals(0.0, f.widget.getValue("y-mode"));
			f.widget.setValue(AXIS, 0);
			assertSame(f.adapter, field("baseJog").get(f.lab));
			f.tick();
			f.assertNoMotion(f.secondBase);
			f.widget.setValue(AXIS, -0.25f);
			MobileBaseJogController replacement = (MobileBaseJogController) field("baseJog").get(f.lab);
			assertNotSame(f.adapter, replacement);
			assertFalse(replacement.isClosed());
			assertEquals(Optional.of(f.secondBase), replacement.getMobileBase());
			assertEquals(2, f.executors.size());
			verify(f.executors.get(1), never()).shutdown();
			assertFalse(replacement.isMoving());
			assertEquals(0.0, f.widget.getValue(AXIS));
			f.widget.setValue(AXIS, -0.25f);
			f.tick();
			assertForwardVelocity(f.secondBase, 50);
			verify(f.secondBase, never()).pose(any(TransformNR.class), any(TransformNR.class),
					org.mockito.Matchers.<HashMap<DHParameterKinematics, TransformNR>>any());
			f.assertNoMotion(f.firstBase);
		});
	}

	@Test
	void bodyDragStopsSenderAndPreventsRebindingWithoutDisconnectingOtherBase() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.75f);
			f.bodyMoveStarted.get().run();
			assertTrue(f.adapter.isClosed());
			verify(f.executor).shutdown();
			verify(f.scheduled.get(0)).cancel(false);
			verify(f.firstBase, atLeastOnce()).stopDrive();
			assertEquals(0.0, f.widget.getValue(AXIS));
			when(f.session.isRobotBodyMoveActive()).thenReturn(true);
			f.widget.setValue(AXIS, -0.5f);
			invoke(f.lab, "updateJogTarget");
			f.refresh();
			assertSame(f.adapter, field("baseJog").get(f.lab));
			assertEquals(Optional.empty(), f.adapter.getMobileBase());
			assertEquals(1, f.executors.size());
			f.tick();
			f.assertNoMotion(f.firstBase);
			f.assertNoMotion(f.secondBase);
			verify(f.firstBase, never()).disconnect();
			verify(f.secondBase, never()).disconnect();
			verify(f.secondBase, never()).stopDrive();
		});
	}

	@Test
	void joystickActivitySuppressesEditingUntilEveryHeldAxisHasStopped() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.trackEditingSuppression();
			f.select("first");
			f.refresh();
			reset(f.lab.getManager());
			f.widget.setValue(AXIS, 0.75f);
			assertTrue(f.adapter.isMoving());
			assertTrue(f.editingSuppressed);
			verify(f.session).setEditingControlsSuppressed(true);
			f.assertJoystickAvailable(f.firstBase);
			f.widget.setValue("l-joy-left-right", -0.5f);
			f.widget.setValue(AXIS, 0);
			f.tick();
			assertTrue(f.adapter.isMoving());
			assertTrue(f.editingSuppressed);
			verify(f.session, never()).setEditingControlsSuppressed(false);
			f.assertJoystickAvailable(f.firstBase);
			f.widget.setValue("l-joy-left-right", 0);
			assertTrue(f.editingSuppressed, "Neutral input remains active until the drive tick");
			f.tick();
			assertFalse(f.adapter.isMoving());
			assertFalse(f.editingSuppressed);
			verify(f.session).setEditingControlsSuppressed(false);
			verify(f.lab.getManager()).update(f.firstBuilder);
			f.assertJoystickAvailable(f.firstBase);
			f.tick();
			verify(f.lab.getManager(), times(1)).update(f.firstBuilder);
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"selection", "cancel", "operation", "unavailable", "drive-error"})
	void stoppingJoystickActivityRestoresEditingForTheCurrentSelection(String stop) throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.trackEditingSuppression();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.5f);
			assertTrue(f.editingSuppressed);
			reset(f.lab.getManager());
			switch (stop) {
				case "selection" :
					f.select("second");
					f.selectionChanged.get().run();
					break;
				case "cancel" :
					f.lab.onCancel();
					break;
				case "operation" :
					f.operationStarted.get().run();
					break;
				case "unavailable" :
					when(f.firstBase.isAvailable()).thenReturn(false);
					f.tick();
					break;
				case "drive-error" :
					doThrow(new IllegalStateException("Drive failed")).when(f.firstBase)
							.DriveArc(any(TransformNR.class), anyDouble());
					f.tick();
					break;
				default :
					fail(stop);
			}
			assertFalse(f.adapter.isMoving());
			assertFalse(f.editingSuppressed);
			verify(f.session).setEditingControlsSuppressed(false);
			verify(f.lab.getManager()).update(stop.equals("selection") ? f.secondBuilder : f.firstBuilder);
			if (stop.equals("selection")) {
				verify(f.lab.getManager(), never()).update(f.firstBuilder);
				f.refresh();
				f.assertJoystickAvailable(f.secondBase);
			} else if (stop.equals("cancel")) {
				f.assertJoystickAvailable(f.firstBase);
			}
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"project", "lab"})
	void stoppingAfterClosureHidesControlsInsteadOfRestoringTheBuilder(String closed) throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.trackEditingSuppression();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.5f);
			assertTrue(f.editingSuppressed);
			reset(f.lab.getManager());
			if (closed.equals("project"))
				when(f.project.isOpen()).thenReturn(false);
			else
				when(f.session.isRobotLabOpen()).thenReturn(false);
			f.adapter.reset();
			assertFalse(f.editingSuppressed);
			verify(f.session).setEditingControlsSuppressed(false);
			verify(f.lab.getManager()).hide();
			verify(f.lab.getManager(), never()).update(any());
		});
	}

	@Test
	void recreatedControllerReportsBothActivityTransitions() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.trackEditingSuppression();
			f.select("second");
			f.refresh();
			f.widget.setValue(AXIS, 0.5f);
			assertTrue(f.editingSuppressed);
			f.operationStarted.get().run();
			assertFalse(f.editingSuppressed);
			f.suppressionRequests.clear();
			reset(f.lab.getManager());
			f.widget.setValue(AXIS, -0.25f);
			MobileBaseJogController replacement = (MobileBaseJogController) field("baseJog").get(f.lab);
			assertNotSame(f.adapter, replacement);
			assertFalse(replacement.isMoving());
			assertEquals(0.0, f.widget.getValue(AXIS));
			f.widget.setValue(AXIS, -0.25f);
			assertTrue(replacement.isMoving());
			assertTrue(f.editingSuppressed);
			assertEquals(Collections.singletonList(true), f.suppressionRequests);
			f.assertJoystickAvailable(f.secondBase);
			f.widget.setValue(AXIS, 0);
			f.tick();
			assertFalse(replacement.isMoving());
			assertFalse(f.editingSuppressed);
			assertEquals(java.util.Arrays.asList(true, false), f.suppressionRequests);
			verify(f.lab.getManager()).update(f.secondBuilder);
		});
	}

	@Test
	void delayedOldControllerStopCannotUnsuppressANewerMovingController() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = fixture();
			fixture.set(f);
			f.trackEditingSuppression();
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, 0.5f);
			assertTrue(f.editingSuppressed);
			// Hold the FX thread while the old controller queues its stop notification;
			Thread stopping = new Thread(f.adapter::reset);
			stopping.start();
			stopping.join(5000);
			assertFalse(stopping.isAlive());
			assertFalse(f.adapter.isMoving());
			f.operationStarted.get().run();
			f.widget.setValue(AXIS, -0.25f);
			MobileBaseJogController replacement = (MobileBaseJogController) field("baseJog").get(f.lab);
			assertNotSame(f.adapter, replacement);
			assertFalse(replacement.isMoving());
			assertEquals(0.0, f.widget.getValue(AXIS));
			f.widget.setValue(AXIS, -0.25f);
			assertTrue(replacement.isMoving());
			f.suppressionRequests.clear();
			reset(f.lab.getManager());
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertTrue(f.editingSuppressed);
			assertEquals(Collections.singletonList(true), f.suppressionRequests);
			verify(f.session, never()).setEditingControlsSuppressed(false);
			verify(f.lab.getManager(), never()).update(any());
			f.assertJoystickAvailable(f.firstBase);
		});
	}

	@Test
	void projectScriptEditsChangeTheMappingResetHeldInputAndWatchOnlyTheActiveTab() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			File local = directory.resolve("first-mappingControl-legacy.groovy").toFile();
			Files.copy(new File("src/test/resources/robot-controller/mappingControl-legacy.groovy").toPath(),
					local.toPath());
			when(f.firstBuilder.getControllerScript(f.file)).thenReturn(local);
			f.select("first");
			f.refresh();
			assertEquals(local, f.scriptWatches.get(0).file);
			f.widget.setValue(AXIS, .5f);
			f.tick();
			assertForwardVelocity(f.firstBase, -100);
			String script = new String(Files.readAllBytes(local.toPath()), StandardCharsets.UTF_8);
			Files.write(local.toPath(), script.replace("FORWARD_MM_PER_SECOND = 200", "FORWARD_MM_PER_SECOND = 400")
					.getBytes(StandardCharsets.UTF_8));
			f.scriptWatches.get(0).changed.run();
			assertEquals(0, f.widget.getValue(AXIS));
			assertFalse(f.adapter.isMoving());
			f.tick();
			verify(f.firstBase, times(1)).DriveArc(any(TransformNR.class), anyDouble());
			f.widget.setValue(AXIS, .5f);
			f.tick();
			ArgumentCaptor<TransformNR> commands = ArgumentCaptor.forClass(TransformNR.class);
			verify(f.firstBase, times(2)).DriveArc(commands.capture(), anyDouble());
			assertEquals(-200, commands.getValue().getX() / JogThread.getToseconds(), 1e-8);
			verify(f.firstBuilder).getControllerScript(f.file);
			f.tabs.getSelectionModel().select(f.body);
			assertTrue(f.scriptWatches.get(0).closed);
			assertFalse(f.adapter.getMobileBase().isPresent());
			f.scriptWatches.get(0).changed.run();
			assertEquals(1, f.scriptWatches.size());
			f.tabs.getSelectionModel().select(f.advanced);
			assertEquals(2, f.scriptWatches.size());
			assertFalse(f.scriptWatches.get(1).closed);
			f.lab.setRobotLabOpenState(false);
			assertTrue(f.scriptWatches.get(1).closed);
		});
	}

	@Test
	void queuedOperationStopCannotResetInputForAReplacementController() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = fixture();
			fixture.set(f);
			f.select("first");
			f.refresh();
			f.widget.setValue(AXIS, .5f);
			FutureTask<Void> stop = new FutureTask<>(() -> {
				f.operationStarted.get().run();
				return null;
			});
			new Thread(stop).start();
			stop.get(15, TimeUnit.SECONDS);
			f.widget.setValue(AXIS, -.25f);
			f.widget.setValue(AXIS, -.25f);
			assertTrue(((MobileBaseJogController) field("baseJog").get(f.lab)).isMoving());
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertEquals(-.25, f.widget.getValue(AXIS), 1e-8);
			assertTrue(((MobileBaseJogController) field("baseJog").get(f.lab)).isMoving());
			f.tick();
			assertForwardVelocity(f.firstBase, 50);
		});
	}

	@Test
	void modeDisplayFollowsCommittedProfileStateResetAndDetach() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			f.select("first");
			f.refresh();
			RadioButton drive = (RadioButton) f.widget.getNode().lookup("#driveMode");
			RadioButton pose = (RadioButton) f.widget.getNode().lookup("#poseMode");
			assertTrue(drive.isSelected() && !pose.isSelected());
			f.widget.setValue("y-mode", 1);
			assertTrue(drive.isSelected(), "Requested mode is not committed until the profile tick");
			f.tick();
			assertTrue(pose.isSelected() && !drive.isSelected());
			assertFalse(f.adapter.isMoving());
			f.lab.onCancel();
			assertTrue(drive.isSelected() && !pose.isSelected());
			f.widget.setValue("y-mode", 1);
			f.tick();
			assertTrue(pose.isSelected());
			f.scriptWatches.get(0).changed.run();
			assertTrue(drive.isSelected() && !pose.isSelected(), "Reload must display the new profile's mode");
			f.tabs.getSelectionModel().select(f.body);
			assertTrue(!drive.isSelected() && !pose.isSelected());
		});
	}

	@Test
	void delayedModeNotificationReadsTheCurrentRobotBinding() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = fixture();
			fixture.set(f);
			f.select("first");
			f.refresh();
			f.widget.setValue("y-mode", 1);
			FutureTask<Void> tick = new FutureTask<>(() -> {
				f.tick();
				return null;
			});
			new Thread(tick).start();
			tick.get(15, TimeUnit.SECONDS);
			f.select("second");
			f.refresh();
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertEquals(Optional.of(f.secondBase), f.adapter.getMobileBase());
			assertTrue(((RadioButton) f.widget.getNode().lookup("#driveMode")).isSelected());
			assertFalse(((RadioButton) f.widget.getNode().lookup("#poseMode")).isSelected());
		});
	}

	@Test
	void devicePanelStaysBelowMainPanelWhenRobotSelectionIsRestored() throws Exception {
		onFx(() -> {
			Fixture f = fixture();
			VBox page = (VBox) field("baseRobotBox").get(f.lab);
			GridPane mainPanel = (GridPane) field("robotBasePanel").get(f.lab);
			RobotDevicePanel devices = (RobotDevicePanel) field("devicePanel").get(f.lab);
			Button makeRobot = (Button) field("makeRobotButton").get(f.lab);
			f.select("first");
			f.refresh();
			assertTrue(page.getChildren().contains(makeRobot));
			assertFalse(makeRobot.isDisabled());
			assertSame(mainPanel, devices.getParent());
			assertEquals(Integer.valueOf(7), GridPane.getRowIndex(devices));
			assertEquals(Integer.valueOf(GridPane.REMAINING), GridPane.getColumnSpan(devices));
			f.select("non-robot");
			f.refresh();
			assertTrue(page.getChildren().contains(makeRobot));
			assertFalse(page.getChildren().contains(mainPanel));
			f.select("first");
			f.refresh();
			assertSame(mainPanel, devices.getParent());
			assertTrue(page.getChildren().contains(mainPanel));
			assertTrue(page.getChildren().indexOf(makeRobot) < page.getChildren().indexOf(mainPanel));
		});
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final ActiveProject project = mock(ActiveProject.class);
		boolean editingSuppressed;
		final List<Boolean> suppressionRequests = new ArrayList<>();
		final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		final List<ScheduledExecutorService> executors = new ArrayList<>();
		final List<ScriptWatch> scriptWatches = new ArrayList<>();
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final List<Runnable> ticks = new ArrayList<>();
		final List<ScheduledFuture<?>> scheduled = new ArrayList<>();
		final MobileBaseJogController adapter;
		final AtomicReference<Runnable> selectionChanged = new AtomicReference<>();
		final AtomicReference<Runnable> operationStarted = new AtomicReference<>();
		final AtomicReference<Runnable> bodyMoveStarted = new AtomicReference<>();
		final Deque<Runnable> queued = new ArrayDeque<>();
		final HashMap<String, MobileBaseBuilder> robots = new LinkedHashMap<>();
		final MobileBaseBuilder firstBuilder = mock(MobileBaseBuilder.class);
		final MobileBaseBuilder secondBuilder = mock(MobileBaseBuilder.class);
		final MobileBase firstBase = mock(MobileBase.class);
		final MobileBase secondBase = mock(MobileBase.class);
		final Tab body = new Tab("Body", new VBox());
		final Tab head = new Tab("Head", new VBox());
		final VBox scriptsContent = new VBox();
		final Tab scripts = new Tab("Scripts", new ScrollPane(scriptsContent));
		final Tab advanced = new Tab("Advanced");
		final TabPane tabs = new TabPane(body, head, scripts, advanced);
		final VBox root = new VBox(tabs);
		final RobotLab lab;
		final FxmlJogWidget widget;

		Fixture() throws Exception {
			when(project.get()).thenReturn(file);
			when(project.isOpen()).thenReturn(true);
			when(file.isInitialized()).thenReturn(true);
			when(file.getSelf()).thenReturn(new File("temp/robot-lab-controller.doodle").getAbsoluteFile());
			when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
			File source = new File("src/test/resources/robot-controller/mappingControl-legacy.groovy").getAbsoluteFile();
			when(firstBuilder.getControllerScript(file)).thenReturn(source);
			when(secondBuilder.getControllerScript(file)).thenReturn(source);
			when(file.getRobots()).thenReturn(robots);
			robots.put("first", firstBuilder);
			robots.put("second", secondBuilder);
			when(firstBuilder.getMobileBase()).thenReturn(firstBase);
			when(secondBuilder.getMobileBase()).thenReturn(secondBase);
			when(firstBuilder.getControllers()).thenReturn(new ArrayList<>());
			when(secondBuilder.getControllers()).thenReturn(new ArrayList<>());
			when(firstBase.isAvailable()).thenReturn(true);
			when(secondBase.isAvailable()).thenReturn(true);
			when(firstBase.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
			when(secondBase.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
			for (MobileBase base : new MobileBase[]{firstBase, secondBase}) {
				when(base.getRootListener()).thenReturn(new javafx.scene.transform.Affine());
				when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR());
				when(base.getIMUFromCentroid()).thenReturn(new TransformNR());
				when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>());
				when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
			}
			when(session.isRobotLabOpen()).thenReturn(true);
			when(session.selectedSnapshot()).thenReturn(Collections.singletonList("selected-shape"));
			when(session.getSelectedCSG(any())).thenReturn(Collections.emptyList());
			doAnswer(call -> {
				queued.addLast((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).submit(any(Runnable.class));
			doAnswer(call -> {
				selectionChanged.set((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).setUpdateRobotLab(any(Runnable.class));
			doAnswer(call -> {
				operationStarted.set((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).addOperationStartListener(any(Runnable.class));
			doAnswer(call -> {
				bodyMoveStarted.set((Runnable) call.getArguments()[0]);
				return null;
			}).when(session).addRobotBodyMoveListener(any(Runnable.class));
			adapter = newAdapter(executor);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(camera.getCamera()).thenReturn(new PerspectiveCamera());
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getOverlayPane()).thenReturn(new Pane());
			lab = new RobotLab(session, project, new VBox(), new Button(), new Button(), tabs, body, head, scripts, scriptsContent, advanced, new GridPane(),
					new GridPane(), new GridPane(), mock(WorkplaneManager.class), new VBox(), new GridPane(),
					new VBox(), new VBox(), new GridPane(), new GridPane(), new GridPane(), engine,
					mock(RulerManager.class), mock(ControlSprites.class));
			assertEquals(1, queued.size(), "Constructor initialization must be captured, not executed");
			((MobileBaseJogController) field("baseJog").get(lab)).close();
			field("baseJog").set(lab, adapter);
			field("scriptFactory").set(lab,
					(Function<MobileBaseJogController, RobotControllerScriptSession>) this::scriptSession);
			field("controllerScript").set(lab, scriptSession(adapter));
			field("jogFactory").set(lab, (Supplier<MobileBaseJogController>) () -> {
				try {
					return newAdapter(mock(ScheduledExecutorService.class));
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError(exception);
				}
			});
			assertNotNull(operationStarted.get());
			assertNotNull(bodyMoveStarted.get());
			widget = (FxmlJogWidget) field("jogController").get(lab);
			lab.setManager(mock(LimbControlManager.class));
			// Replace the captured catalog initialization with explicit selection/tab setup;
			queued.clear();
			field("updating").setBoolean(lab, false);
			// Keep display workers local; catalog population is outside these controller tests;
			field("controllers").set(lab, new ArrayList<>());
			field("limbOptions").set(lab, new ArrayList<>());
			new Scene(root, 650, 500);
			tabs.getSelectionModel().select(advanced);
			root.applyCss();
			root.layout();
			assertNotNull(widget.getNode().getScene());
		}

		void trackEditingSuppression() {
			when(session.setEditingControlsSuppressed(anyBoolean())).thenAnswer(call -> {
				boolean suppressed = (Boolean) call.getArguments()[0];
				suppressionRequests.add(suppressed);
				boolean changed = editingSuppressed != suppressed;
				editingSuppressed = suppressed;
				return changed;
			});
		}

		void assertJoystickAvailable(MobileBase base) throws Exception {
			assertTrue(widget.getNode().isVisible());
			assertFalse(widget.getNode().isDisabled());
			assertTrue(advanced.isSelected());
			assertFalse(advanced.isDisabled());
			assertNotNull(widget.getNode().getScene());
			MobileBaseJogController current = (MobileBaseJogController) field("baseJog").get(lab);
			assertEquals(Optional.of(base), current.getMobileBase());
		}

		private RobotControllerScriptSession scriptSession(MobileBaseJogController runtime) {
			return new RobotControllerScriptSession(runtime, Runnable::run,
					com.neuronrobotics.bowlerstudio.BowlerStudio::runLater, () -> lab.resetControllerInput(runtime),
					GroovyControllerMapping::load, (source, changed) -> {
						ScriptWatch watch = new ScriptWatch(source, changed);
						scriptWatches.add(watch);
						return watch;
					});
		}

		private MobileBaseJogController newAdapter(ScheduledExecutorService senderExecutor)
				throws ReflectiveOperationException {
			executors.add(senderExecutor);
			doAnswer(call -> {
				ticks.add((Runnable) call.getArguments()[0]);
				ScheduledFuture<?> future = mock(ScheduledFuture.class);
				scheduled.add(future);
				return future;
			}).when(senderExecutor).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(),
					any(TimeUnit.class));
			Constructor<MobileBaseJogController> constructor = MobileBaseJogController.class
					.getDeclaredConstructor(ScheduledExecutorService.class);
			constructor.setAccessible(true);
			return constructor.newInstance(senderExecutor);
		}

		void tick() {
			// Include cancelled tasks; stale callbacks must not drive a former target;
			for (Runnable task : new ArrayList<>(ticks))
				task.run();
		}

		void assertNoMotion(MobileBase base) throws Exception {
			verify(base, never()).DriveArc(any(TransformNR.class), anyDouble());
			verify(base, never()).pose(any(TransformNR.class), any(TransformNR.class),
					org.mockito.Matchers.<HashMap<DHParameterKinematics, TransformNR>>any());
		}

		void select(String name) {
			CSG shape = mock(CSG.class);
			when(shape.getMobileBaseName()).thenReturn(Optional.of(name));
			when(session.getSelectedCSG(any())).thenReturn(Collections.singletonList(shape));
			when(session.numberSelected()).thenReturn(1);
		}

		void refresh() throws Exception {
			invoke(lab, "searchForBuilder");
			invoke(lab, "setupTabs");
		}
	}

	private static final class ScriptWatch implements AutoCloseable {
		final File file;
		final Runnable changed;
		boolean closed;

		ScriptWatch(File file, Runnable changed) {
			this.file = file;
			this.changed = changed;
		}

		@Override
		public void close() {
			closed = true;
		}
	}

	private static void assertForwardVelocity(MobileBase base, double millimetersPerSecond) {
		ArgumentCaptor<TransformNR> command = ArgumentCaptor.forClass(TransformNR.class);
		verify(base).DriveArc(command.capture(), eq(JogThread.getToseconds()));
		assertEquals(millimetersPerSecond, command.getValue().getX() / JogThread.getToseconds(), 1e-6);
		assertEquals(0, command.getValue().getY(), 1e-6);
		assertEquals(0, command.getValue().getZ(), 1e-6);
	}

	private static Field field(String name) throws Exception {
		Field field = RobotLab.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void invoke(RobotLab lab, String name) throws Exception {
		Method method = RobotLab.class.getDeclaredMethod(name);
		method.setAccessible(true);
		method.invoke(lab);
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}
}
