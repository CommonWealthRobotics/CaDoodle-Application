package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration;
import com.neuronrobotics.sdk.addons.kinematics.LinkFactory;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class RobotBuildAllocationBoundaryTest {
	private static final Gson GSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@Test
	void forcedAdmissionOnNormalBuilderStillRequiresControllerChannels() throws Exception {
		Fixture f = new Fixture();
		f.operation.forceLoad = true;
		f.builder.addLimb(f.operation, true);
		f.build();
		assertTrue(f.limbs.isEmpty());
		assertNull(f.operation.getKinematics());
		assertTrue(f.operation.getActuatorIndexOrder().isEmpty());
		verify(f.kin, never()).connect();
	}

	@Test
	void normalBuilderStillAssignsChannelsEvenForForcedAdmission() throws Exception {
		Fixture f = new Fixture();
		AddRobotController controller = GSON.fromJson("{name:'controller'}", AddRobotController.class)
				.setController(GSON.fromJson(
						"{provides:{servoChannels:3},consumes:{},vitaminType:[],vitaminSize:[],vitaminPose:[]}",
						ControllerOption.class));
		f.builder.addController(controller);
		f.operation.forceLoad = true;
		f.builder.addLimb(f.operation, true);
		f.build();
		assertEquals(Arrays.asList(f.kin), f.limbs);
		assertEquals(Arrays.asList(0, 1, 2), f.operation.getActuatorIndexOrder());
		for (int i = 0; i < 3; i++) {
			assertEquals(i, f.kin.getLinkConfiguration(i).getHardwareIndex());
			assertEquals("controller", f.kin.getLinkConfiguration(i).getDeviceScriptingName());
		}
		when(f.base.getLimbByName(f.operation.getName())).thenReturn(f.kin);
		f.build();
		assertEquals(Arrays.asList(0, 1, 2), f.operation.getActuatorIndexOrder());
		assertEquals(3, f.operation.getActuatorAssignments().size());
	}

	private static final class Fixture {
		final MobileBase base = mock(MobileBase.class);
		final DHParameterKinematics kin = mock(DHParameterKinematics.class);
		final ArrayList<DHParameterKinematics> limbs = new ArrayList<>();
		final AddRobotLimb operation = GSON.fromJson("{name:'leg'}", AddRobotLimb.class);
		final RuntimeException renderBoundary = new RuntimeException("Stop before robot XML export");
		final MobileBaseBuilder builder;

		Fixture() throws Exception {
			when(base.getGitSelfSource()).thenReturn(new String[]{"offline", "robot.xml"});
			when(base.isAvailable()).thenReturn(true);
			when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>());
			when(base.getAppendages()).thenReturn(limbs);
			when(base.getLegs()).thenReturn(new ArrayList<DHParameterKinematics>());
			when(base.getDrivable()).thenReturn(new ArrayList<DHParameterKinematics>());
			when(base.getSteerable()).thenReturn(new ArrayList<DHParameterKinematics>());
			MobileBaseCadManager renderer = mock(MobileBaseCadManager.class);
			doThrow(renderBoundary).when(renderer).render();
			builder = new MobileBaseBuilder(null, base) {
				@Override
				public MobileBaseCadManager getCadManager() { return renderer; }
			};
			when(kin.getNumberOfLinks()).thenReturn(3);
			when(kin.getFactory()).thenReturn(mock(LinkFactory.class));
			when(kin.getRobotToFiducialTransform()).thenReturn(new TransformNR());
			for (int i = 0; i < 3; i++)
				when(kin.getLinkConfiguration(i)).thenReturn(new LinkConfiguration());
			LimbOption option = mock(LimbOption.class);
			when(option.getConsumes()).thenReturn(GSON.fromJson("{servoChannels:3}", ControllerFeatures.class));
			when(option.getProvides()).thenReturn(new ControllerFeatures());
			when(option.getType()).thenReturn(LimbType.arm);
			when(option.getDefaultDHPKinematics(null, operation.getName())).thenReturn(kin);
			operation.setLimb(option);
		}

		void build() {
			assertSame(renderBoundary, assertThrows(RuntimeException.class, () -> builder.build(null)));
		}
	}
}
