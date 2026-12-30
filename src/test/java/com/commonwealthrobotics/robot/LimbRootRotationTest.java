package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.rotate.IOnRotateMoving;
import com.commonwealthrobotics.rotate.RotationHandle;
import com.commonwealthrobotics.rotate.RotationSessionManager;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.math.EulerAxis;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.scene.PerspectiveCamera;
import javafx.scene.layout.Pane;

class LimbRootRotationTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
	}

	@ParameterizedTest
	@EnumSource(EulerAxis.class)
	void rotatesAboutWorkplaneAxesWithoutMovingRootOrAccumulatingSweep(EulerAxis axis) throws Exception {
		exercise(axis, new TransformNR(70, -30, 11, new RotationNR(35, -50, 20)), new TransformNR());
	}

	@ParameterizedTest
	@EnumSource(EulerAxis.class)
	void accountsForLimbParentOrientation(EulerAxis axis) throws Exception {
		exercise(axis, new TransformNR(70, -30, 11, new RotationNR(35, -50, 20)),
				new TransformNR(-40, 12, 80, new RotationNR(-15, 25, 60)));
	}

	@ParameterizedTest
	@EnumSource(EulerAxis.class)
	void identityWorkplanePreservesWorldAxisBehavior(EulerAxis axis) throws Exception {
		exercise(axis, new TransformNR(), new TransformNR());
	}

	private static void exercise(EulerAxis axis, TransformNR workplane, TransformNR parent) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			Fixture fixture = new Fixture(workplane, parent);
			TransformNR start = fixture.pose.get().copy();
			for (double angle : new double[]{10, 45, -30, 0}) {
				TransformNR delta = new TransformNR(new RotationNR(axis, angle));
				fixture.moving.toUpdate(delta);
				TransformNR actual = fixture.pose.get();
				TransformNR expected = parent.inverse().times(workplane).times(delta).times(workplane.inverse())
						.times(parent).times(start);
				for (int row = 0; row < 3; row++)
					for (int col = 0; col < 3; col++)
						assertEquals(expected.getRotationMatrixArray()[row][col],
								actual.getRotationMatrixArray()[row][col], 1e-9, axis + " sweep " + angle);
				assertEquals(start.getX(), actual.getX(), 1e-9);
				assertEquals(start.getY(), actual.getY(), 1e-9);
				assertEquals(start.getZ(), actual.getZ(), 1e-9);
				fixture.mod.setUndo(false);
				for (int row = 0; row < 4; row++)
					for (int col = 0; col < 4; col++)
						assertEquals(actual.getMatrixTransform().get(row, col),
								fixture.mod.getBase().getMatrixTransform().get(row, col), 1e-9);
				fixture.mod.setUndo(true);
			}
			verify(fixture.session, times(4)).beginLimbMove();
			verify(fixture.cad, times(4)).render();
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final MobileBaseCadManager cad = mock(MobileBaseCadManager.class);
		final AtomicReference<TransformNR> pose = new AtomicReference<>(
				new TransformNR(15, 25, -7, new RotationNR(-20, 70, 40)));
		final ModifyLimb mod;
		final IOnRotateMoving moving;

		Fixture(TransformNR workplane, TransformNR parent) throws Exception {
			DHParameterKinematics limb = mock(DHParameterKinematics.class);
			when(limb.getRobotToFiducialTransform()).thenAnswer(invocation -> pose.get());
			when(limb.getFiducialToGlobalTransform()).thenReturn(parent);
			when(limb.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR());
			when(limb.getCurrentJointSpaceTarget()).thenReturn(new double[0]);
			doAnswer(invocation -> {
				pose.set(((TransformNR) invocation.getArguments()[0]).copy());
				return null;
			}).when(limb).setRobotToFiducialTransform(any(TransformNR.class));
			DHChain chain = new DHChain(limb);
			when(limb.getDhChain()).thenReturn(chain);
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
			LimbControlManager manager = new LimbControlManager(engine, session, project, mock(RulerManager.class),
					mock(WorkplaneManager.class), mock(ControlSprites.class));
			Field handles = RotationSessionManager.class.getDeclaredField("handles");
			handles.setAccessible(true);
			moving = ((RotationHandle) ((List<?>) handles.get(manager.rotationManager)).get(0)).getMoving();
			manager.rotationManager = mock(RotationSessionManager.class);
			set(manager, "limb", limb);
			set(manager, "mod", mod);
			set(manager, "builder", builder);
		}

		private static void set(LimbControlManager manager, String name, Object value) throws Exception {
			Field field = LimbControlManager.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(manager, value);
		}
	}
}
