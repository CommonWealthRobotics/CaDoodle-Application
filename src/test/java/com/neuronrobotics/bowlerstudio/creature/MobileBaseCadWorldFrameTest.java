package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.sdk.addons.kinematics.AbstractKinematicsNR;
import com.neuronrobotics.sdk.addons.kinematics.AbstractLink;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.scene.transform.Affine;

class MobileBaseCadWorldFrameTest {
	@Test
	void rootLimbJointAndFollowerApplyEachRegistrationExactlyOnce() throws Exception {
		MobileBase base = mock(MobileBase.class);
		MobileBase follower = mock(MobileBase.class);
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		DHParameterKinematics followerLimb = mock(DHParameterKinematics.class);
		TransformNR fiducial = pose(30, -20, 5, 31);
		TransformNR root = pose(-8, 13, 9, -47);
		TransformNR limbRoot = pose(12, 4, -3, 29);
		TransformNR followerRoot = pose(6, -9, 2, 53);
		TransformNR followerLimbRoot = pose(-4, 7, 11, -19);
		frames(base, fiducial, root);
		frames(limb, pose(999, 888, 777, 81), limbRoot);
		frames(follower, pose(-999, 222, 333, -61), followerRoot);
		frames(followerLimb, pose(222, -333, 111, 17), followerLimbRoot);
		when(base.getAllDHChains()).thenReturn(new ArrayList<>(Arrays.asList(limb)));
		when(follower.getAllDHChains()).thenReturn(new ArrayList<>(Arrays.asList(followerLimb)));
		DHChain chain = mock(DHChain.class);
		DHChain followerChain = mock(DHChain.class);
		DHLink link = mock(DHLink.class);
		Affine jointListener = new Affine();
		when(link.getListener()).thenReturn(jointListener);
		when(chain.getLinks()).thenReturn(new ArrayList<>(Arrays.asList(link)));
		when(limb.getChain()).thenReturn(chain);
		when(limb.getAbstractLink(0)).thenReturn(mock(AbstractLink.class));
		when(limb.getSlaveMobileBase(0)).thenReturn(follower);
		when(followerLimb.getChain()).thenReturn(followerChain);
		double[] joints = new double[]{23};
		double[] followerJoints = new double[0];
		TransformNR jointStep = pose(3, 7, -2, 37);
		when(chain.getChainInFrame(eq(joints), any(TransformNR.class))).thenAnswer(invocation -> {
			TransformNR world = (TransformNR) invocation.getArguments()[1];
			return new ArrayList<>(Arrays.asList(world.times(jointStep)));
		});
		when(followerChain.getChainInFrame(eq(followerJoints), any(TransformNR.class)))
				.thenReturn(new ArrayList<TransformNR>());
		HashMap<DHParameterKinematics, double[]> poses = new HashMap<>();
		poses.put(limb, joints);
		poses.put(followerLimb, followerJoints);
		HashMap<Affine, TransformNR> rendered = new HashMap<>();
		MobileBaseCadManager manager = mock(MobileBaseCadManager.class, CALLS_REAL_METHODS);
		Method update = MobileBaseCadManager.class.getDeclaredMethod("updateMobileBase", MobileBase.class,
				TransformNR.class, HashMap.class, HashMap.class);
		update.setAccessible(true);
		update.invoke(manager, base, base.getFiducialToGlobalTransform(), rendered, poses);
		TransformNR baseWorld = fiducial.times(root);
		TransformNR limbWorld = baseWorld.times(limbRoot);
		TransformNR jointWorld = limbWorld.times(jointStep);
		TransformNR followerWorld = jointWorld.times(followerRoot);
		assertPose(baseWorld, rendered.get(base.getRootListener()));
		assertPose(limbWorld, rendered.get(limb.getRootListener()));
		assertPose(jointWorld, rendered.get(jointListener));
		assertPose(followerWorld, rendered.get(follower.getRootListener()));
		assertPose(followerWorld.times(followerLimbRoot), rendered.get(followerLimb.getRootListener()));
		for (AbstractKinematicsNR model : Arrays.asList(base, limb, follower, followerLimb)) {
			verify(model, never()).setGlobalToFiducialTransform(any(TransformNR.class));
			verify(model, never()).setRobotToFiducialTransform(any(TransformNR.class));
		}
	}

	private static void frames(AbstractKinematicsNR model, TransformNR fiducial, TransformNR root) {
		when(model.getFiducialToGlobalTransform()).thenReturn(fiducial);
		when(model.getRobotToFiducialTransform()).thenReturn(root);
		when(model.getRootListener()).thenReturn(new Affine());
	}

	private static TransformNR pose(double x, double y, double z, double azimuth) {
		return new TransformNR(x, y, z, new RotationNR(13, azimuth, -21));
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		assertNotNull(actual);
		for (int row = 0; row < 4; row++) {
			for (int column = 0; column < 4; column++) {
				assertEquals(expected.getMatrixTransform().get(row, column),
						actual.getMatrixTransform().get(row, column), 1e-8);
			}
		}
	}
}
