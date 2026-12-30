package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.rotate.RotationSessionManager;
import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation.DragState;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.scene.layout.Pane;

class LimbHandleBodyPoseTest {
	@Test
	void showingALimbRefreshesBothHandlesWithoutACameraChange() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			SelectionSession session = mock(SelectionSession.class);
			DHParameterKinematics limb = mock(DHParameterKinematics.class);
			when(session.getBounds(limb)).thenReturn(new eu.mihosoft.vrl.v3d.Cube(10).toCSG().getBounds());
			when(limb.getRobotToFiducialTransform()).thenReturn(new TransformNR());
			when(limb.getCurrentJointSpaceTarget()).thenReturn(new double[0]);
			when(limb.getDhChain()).thenReturn(new DHChain(limb));
			when(limb.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR());
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getOverlayPane()).thenReturn(new Pane());
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(camera.getCamera()).thenReturn(new javafx.scene.PerspectiveCamera());
			LimbControlManager manager = spy(new LimbControlManager(engine, session, mock(ActiveProject.class),
					mock(RulerManager.class), mock(WorkplaneManager.class), mock(ControlSprites.class)));
			doNothing().when(manager).threeDTarget(anyDouble(), anyDouble(), anyDouble(), any(TransformNR.class),
					anyBoolean(), anyDouble());
			manager.show(limb);
			verify(manager).threeDTarget(anyDouble(), anyDouble(), anyDouble(), any(TransformNR.class), anyBoolean(),
					anyDouble());
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void rootAndTipTrackChangingBodyPoseInTheWorkplane(boolean transformedWorkplane) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			TransformNR workplane = transformedWorkplane
					? new TransformNR(70, -30, 11, new RotationNR(35, -50, 20))
					: new TransformNR();
			TransformNR root = new TransformNR(15, 25, -7, new RotationNR(-20, 70, 40));
			TransformNR tip = new TransformNR(120, -40, 30, new RotationNR(10, 20, 30));
			DHParameterKinematics limb = mock(DHParameterKinematics.class);
			when(limb.getRobotToFiducialTransform()).thenReturn(root);

			ActiveProject project = mock(ActiveProject.class);
			CaDoodleFile file = mock(CaDoodleFile.class);
			when(project.get()).thenReturn(file);
			when(file.getWorkplane()).thenReturn(workplane);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(engine.getOverlayPane()).thenReturn(new Pane());
			when(camera.getZoomScale()).thenReturn(1.0);
			LimbControlManager manager = new LimbControlManager(engine, mock(SelectionSession.class), project,
					mock(RulerManager.class), mock(WorkplaneManager.class), mock(ControlSprites.class));
			manager.baseManipulator = mock(ArmPointManipulator.class);
			manager.tipManipulator = mock(ArmPointManipulator.class);
			manager.rotationManager = mock(RotationSessionManager.class);
			when(manager.baseManipulator.getState()).thenReturn(DragState.IDLE);
			when(manager.tipManipulator.getState()).thenReturn(DragState.IDLE);
			Field field = LimbControlManager.class.getDeclaredField("limb");
			field.setAccessible(true);
			field.set(manager, limb);
			for (TransformNR body : new TransformNR[]{new TransformNR(), new TransformNR(80, -15, 45),
					new TransformNR(-40, 12, 80, new RotationNR(-15, 25, 60)), new TransformNR()}) {
				when(limb.getFiducialToGlobalTransform()).thenReturn(body);
				when(limb.getCurrentTaskSpaceTransform()).thenReturn(body.times(tip));
				TransformNR originalGlobal = body.copy();
				TransformNR originalFiducial = root.copy();
				manager.threeDTarget(800, 600, -400, new TransformNR(), false, 60);
				assertTarget(manager.baseManipulator, workplane.inverse().times(body).times(root));
				assertTarget(manager.tipManipulator, workplane.inverse().times(body).times(tip));
				assertEquals(0, originalGlobal.getMatrixTransform().minus(body.getMatrixTransform()).normF(), 1e-12);
				assertEquals(0, originalFiducial.getMatrixTransform().minus(root.getMatrixTransform()).normF(), 1e-12);
			}
			verify(limb, never()).setGlobalToFiducialTransform(any(TransformNR.class));
			verify(limb, never()).setRobotToFiducialTransform(any(TransformNR.class));
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static void assertTarget(ArmPointManipulator manipulator, TransformNR expected) {
		ArgumentCaptor<TransformNR> target = ArgumentCaptor.forClass(TransformNR.class);
		verify(manipulator).threeDTarget(eq(800.0), eq(600.0), eq(-400.0), target.capture(), any(TransformNR.class),
				eq(false));
		for (int row = 0; row < 4; row++)
			for (int col = 0; col < 4; col++)
				assertEquals(expected.getMatrixTransform().get(row, col),
						target.getValue().getMatrixTransform().get(row, col), 1e-9);
		reset(manipulator);
		when(manipulator.getState()).thenReturn(DragState.IDLE);
	}
}
