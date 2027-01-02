package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MoveCenter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;

class RobotBodySelectionRefreshTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@ParameterizedTest
	@ValueSource(strings = {"body", "controller"})
	void selectionRefreshKeepsTheWholeChainMovingBeforeRelease(String selectedName) throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture(selectedName)) {
				for (int drag = 0; drag < 2; drag++) {
					f.refreshSelection();
					TransformNR start = f.base.getFiducialToGlobalTransform().copy();
					TransformNR tip = f.limb.getCurrentTaskSpaceTransform().copy();
					List<TransformNR> links = new ArrayList<>(f.limb.updateCadLocations());
					TransformNR delta = new TransformNR();
					for (double x : new double[]{5, 12, -3}) {
						delta = new TransformNR(x, 4, -2, new RotationNR(15, 20, -10));
						f.preview.apply(delta);
						assertPose(delta.times(start), f.base.getFiducialToGlobalTransform());
						assertPose(delta.times(tip), f.limb.getCurrentTaskSpaceTransform());
						assertPose(delta.times(tip), f.limb.getCurrentPoseTarget());
						List<TransformNR> movedLinks = f.limb.updateCadLocations();
						for (int i = 0; i < links.size(); i++)
							assertPose(delta.times(links.get(i)), movedLinks.get(i));
						assertArrayEquals(f.joints, f.limb.getCurrentJointSpaceVector(), 0);
					}
					f.preview.clear();
					assertPose(start, f.base.getFiducialToGlobalTransform());
					assertPose(tip, f.limb.getCurrentTaskSpaceTransform());
					MoveCenter move = new MoveCenter().setLocation(delta)
							.setNames(Collections.singletonList(selectedName), f.file);
					move.setCaDoodleFile(f.file);
					move.process(f.state);
					assertPose(delta.times(start), f.base.getFiducialToGlobalTransform());
				}
				verify(f.selectionChanged, never()).run();
			}
		});
	}

	@Test
	void sameNamesAfterRegenerationBindTheReplacementBase() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture("body")) {
				MobileBase replacement = new MobileBase();
				RobotBodyTransforms.setPose(replacement, new TransformNR(70, -20, 15));
				MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
				when(builder.getMobileBase()).thenReturn(replacement);
				f.file.getRobots().put("robot", builder);
				f.state.clear();
				f.state.add(
						RobotBodyTransforms.attach(f.file, new Cube(4).toCSG().setName("body"), "robot", replacement));
				TransformNR oldStart = f.base.getFiducialToGlobalTransform().copy();
				TransformNR start = replacement.getFiducialToGlobalTransform().copy();
				f.refreshSelection();
				TransformNR delta = new TransformNR(9, 2, -4);
				f.preview.apply(delta);
				assertPose(delta.times(start), replacement.getFiducialToGlobalTransform());
				assertPose(oldStart, f.base.getFiducialToGlobalTransform());
				verify(f.selectionChanged, never()).run();
				f.preview.clear();
				assertPose(start, replacement.getFiducialToGlobalTransform());
			}
		});
	}

	@Test
	void aClosedProjectDoesNotRearmThePreviewOnSelectionRefresh() throws Exception {
		onFx(() -> {
			try (Fixture f = new Fixture("body")) {
				when(f.project.isOpen()).thenReturn(false);
				f.refreshSelection();
				assertFalse(f.preview.hasTargets());
			}
		});
	}

	private static final class Fixture implements AutoCloseable {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final MobileBase base = new MobileBase();
		final RobotBodyMovePreview preview = new RobotBodyMovePreview();
		final Runnable selectionChanged = mock(Runnable.class);
		final List<CSG> state = new ArrayList<>();
		final String device = "live-body-drag-" + UUID.randomUUID();
		final DHParameterKinematics limb;
		final double[] joints;

		Fixture(String selectedName) throws Exception {
			Element xml = (Element) DocumentBuilderFactory.newInstance().newDocumentBuilder()
					.parse(new File("BowlerStudio/libraries/bowler-script-kernel/testStepFiles/limb-redo/robot.xml"))
					.getElementsByTagName("leg").item(0);
			NodeList links = xml.getElementsByTagName("link");
			for (int i = 0; i < links.getLength(); i++) {
				Element link = (Element) links.item(i);
				assertEquals("virtual", link.getElementsByTagName("type").item(0).getTextContent());
				link.getElementsByTagName("deviceName").item(0).setTextContent(device);
			}
			limb = new DHParameterKinematics(null, xml) {
				@Override
				public double[] getCurrentJointSpaceVector() {
					double[] positions = new double[getNumberOfLinks()];
					Arrays.fill(positions, 15);
					return positions;
				}

				@Override
				public double[] setDesiredTaskSpaceTransform(TransformNR target, double seconds) {
					throw new AssertionError("Body dragging must not command the limb joints");
				}
			};
			joints = limb.getCurrentJointSpaceVector();
			limb.setRobotToFiducialTransform(new TransformNR(8, -10, 4, new RotationNR(5, 20, 10)));
			base.getLegs().add(limb);
			base.setRobotToFiducialTransform(new TransformNR(2, 3, 4, new RotationNR(0, -15, 0)));
			RobotBodyTransforms.setPose(base, new TransformNR(10, 20, 30, new RotationNR(0, 35, 0)));
			when(file.getCsgDBinstance()).thenReturn(new CaDoodleFile().getCsgDBinstance());
			when(file.getCurrentState()).thenReturn(state);
			when(file.getOperations()).thenReturn(new ArrayList<>());
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			when(builder.getMobileBase()).thenReturn(base);
			HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
			robots.put("robot", builder);
			when(file.getRobots()).thenReturn(robots);
			state.add(RobotBodyTransforms.attach(file, new Cube(4).toCSG().setName("body"), "robot", base));
			state.add(RobotBodyTransforms.attach(file, new Cube(2).toCSG().movex(12).setName("controller"), "robot",
					base));
			when(project.get()).thenReturn(file);
			when(project.isOpen()).thenReturn(true);
			set("ap", project);
			set("meshes", new HashMap<>());
			set("robotBodyPreview", preview);
			set("controllerMoveMode", new ControllerMoveMode());
			set("moveGate", new Object());
			set("selectionListeners", Collections.singletonList(selectionChanged));
			LinkedHashSet<CSG> selected = new LinkedHashSet<>();
			for (CSG part : state)
				if (part.getName().equals(selectedName))
					selected.add(part);
			session.setSelected(selected);
			preview.select(file, session.selectedSnapshot());
		}

		void refreshSelection() throws Exception {
			Method refresh = SelectionSession.class.getDeclaredMethod("resetSelectedCSGsFromCurrentState", List.class);
			refresh.setAccessible(true);
			refresh.invoke(session, state);
		}

		void set(String name, Object value) throws Exception {
			Field field = SelectionSession.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(session, value);
		}

		@Override
		public void close() {
			preview.clear();
			limb.disconnect();
			limb.getFactory().getVirtual(device).disconnect();
		}
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int column = 0; column < 4; column++)
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 1e-8);
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> work = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		Platform.runLater(work);
		work.get(30, TimeUnit.SECONDS);
	}
}
