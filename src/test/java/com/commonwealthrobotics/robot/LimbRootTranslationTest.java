package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.MoveUpArrow;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.rotate.RotationSessionManager;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.scene.PerspectiveCamera;
import javafx.scene.layout.Pane;

class LimbRootTranslationTest extends JavaFxTest {
	static Stream<Arguments> frames() {
		TransformNR pose = new TransformNR(80, -15, 45, new RotationNR(-15, 25, 60));
		TransformNR fiducial = new TransformNR(12, -8, 14, new RotationNR(35, -50, 20));
		TransformNR workplane = new TransformNR(70, -30, 11, new RotationNR(-20, 40, 30));
		TransformNR[][] frames = {{new TransformNR(), new TransformNR()}, {new TransformNR(-40, 12, 80), workplane},
				{pose, new TransformNR()}, {pose.times(fiducial), workplane}};
		List<Arguments> cases = new ArrayList<>();
		for (int i = 0; i < frames.length; i++)
			for (String axis : new String[]{"xy", "z"})
				cases.add(Arguments.of(i, axis, frames[i][0], frames[i][1]));
		return cases.stream();
	}

	@ParameterizedTest(name = "frame {0}, {1} handle")
	@MethodSource("frames")
	void rootDragFollowsWorkplaneAxesAfterParentFrameChanges(int frame, String axis, TransformNR parent,
			TransformNR workplane) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			Fixture fixture = new Fixture(parent, workplane);
			TransformNR start = fixture.pose.get().copy();
			TransformNR parentBefore = parent.copy();
			TransformNR workplaneBefore = workplane.copy();
			Manipulation manipulator = fixture.manipulator(axis);
			for (double amount : new double[]{8, 16, -4, 0}) {
				TransformNR delta = "z".equals(axis)
						? new TransformNR(0, 0, amount)
						: new TransformNR(amount, -amount / 2, 0);
				manipulator.setInReferenceFrame(delta);
				TransformNR expectedWorld = workplane.times(delta).times(workplane.inverse()).times(parent)
						.times(start);
				assertPose(expectedWorld, parent.times(fixture.pose.get()));
				assertPose(new TransformNR(start.getRotation()), new TransformNR(fixture.pose.get().getRotation()));
				fixture.mod.setUndo(false);
				assertPose(fixture.pose.get(), fixture.mod.getBase());
				assertArrayEquals(fixture.joints, fixture.mod.getTip(), 1e-9);
				fixture.mod.setUndo(true);
			}
			assertPose(start, fixture.pose.get());
			assertPose(parentBefore, parent);
			assertPose(workplaneBefore, workplane);
			verify(fixture.session, times(4)).beginLimbMove();
			verify(fixture.cad, times(4)).render();
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		for (int row = 0; row < 4; row++)
			for (int col = 0; col < 4; col++)
				assertEquals(expected.getMatrixTransform().get(row, col), actual.getMatrixTransform().get(row, col),
						1e-9, "Transform entry " + row + "," + col);
	}

	private static final class Fixture {
		final double[] joints = {4, -6, 12};
		final SelectionSession session = mock(SelectionSession.class);
		final MobileBaseCadManager cad = mock(MobileBaseCadManager.class);
		final AtomicReference<TransformNR> pose = new AtomicReference<>(
				new TransformNR(15, 25, -7, new RotationNR(-20, 70, 40)));
		final ModifyLimb mod;
		final LimbControlManager manager;

		Fixture(TransformNR parent, TransformNR workplane) throws Exception {
			DHParameterKinematics limb = mock(DHParameterKinematics.class);
			when(limb.getRobotToFiducialTransform()).thenAnswer(call -> pose.get());
			when(limb.getFiducialToGlobalTransform()).thenReturn(parent);
			when(limb.getCurrentJointSpaceTarget()).thenReturn(joints.clone());
			when(limb.getCurrentTaskSpaceTransform()).thenAnswer(call -> parent.times(pose.get()));
			when(limb.inverseOffset(any(TransformNR.class))).thenReturn(new TransformNR());
			when(limb.inverseKinematics(any(TransformNR.class))).thenReturn(joints.clone());
			doAnswer(call -> {
				pose.set(((TransformNR) call.getArguments()[0]).copy());
				return null;
			}).when(limb).setRobotToFiducialTransform(any(TransformNR.class));
			DHChain chain = new DHChain(limb);
			when(limb.getDhChain()).thenReturn(chain);
			for (int i = 0; i < joints.length; i++) {
				DHLink link = new DHLink(0, 0, 0, 0);
				chain.getLinks().add(link);
				when(limb.getDhLink(i)).thenReturn(link);
			}
			when(limb.getNumberOfLinks()).thenReturn(joints.length);
			mod = new ModifyLimb().setLimb(limb);
			mod.setUndo(true);
			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(project.get()).thenReturn(file);
			when(file.getWorkplane()).thenReturn(workplane);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(camera.getCamera()).thenReturn(new PerspectiveCamera());
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(camera.getZoomScale()).thenReturn(1.0);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getOverlayPane()).thenReturn(new Pane());
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			when(builder.getCadManager()).thenReturn(cad);
			manager = new LimbControlManager(engine, session, project, mock(RulerManager.class),
					mock(WorkplaneManager.class), mock(ControlSprites.class));
			manager.rotationManager = mock(RotationSessionManager.class);
			set(manager, LimbControlManager.class, "limb", limb);
			set(manager, LimbControlManager.class, "mod", mod);
			set(manager, LimbControlManager.class, "builder", builder);
		}

		Manipulation manipulator(String axis) throws Exception {
			if ("xy".equals(axis))
				return manager.baseManipulator.tip.manipulator;
			Field field = ArmPointManipulator.class.getDeclaredField("up");
			field.setAccessible(true);
			RobotZHandle up = (RobotZHandle) field.get(manager.baseManipulator);
			set(up.arrow, MoveUpArrow.class, "selected", true);
			return up.manipulator;
		}

		private static void set(Object object, Class<?> type, String name, Object value) throws Exception {
			Field field = type.getDeclaredField(name);
			field.setAccessible(true);
			field.set(object, value);
		}
	}
}
