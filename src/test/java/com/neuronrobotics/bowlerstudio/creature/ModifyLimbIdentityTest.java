package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.DHChain;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;

class ModifyLimbIdentityTest {
	private static final Gson GSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private final CaDoodleFile file = mock(CaDoodleFile.class);
	private final HashMap<String, MobileBaseBuilder> robots = new HashMap<>();
	private final ArrayList<CaDoodleOperation> history = new ArrayList<>();

	@BeforeEach
	void setup() {
		when(file.getRobots()).thenReturn(robots);
		when(file.getOperations()).thenReturn(history);
	}

	@Test
	void erasedTargetIsRecoveredFromTheExactEarlierOutputProducer() {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{names:['leg_17']}");
		history.add(producer("robot", "leg"));
		history.add(operation);
		operation.process(Collections.emptyList());
		assertSame(owner.limb, operation.getLimb());
		assertEquals("robot", operation.getBuilderName());
	}

	@Test
	void modificationOutputIdsResolveThroughTheProducerRatherThanBecomingLimbIds() {
		Owner owner = owner("robot", "leg");
		ModifyLimb previous = saved("{name:'earlier-modification',builderName:'robot',limbName:'leg'}");
		ModifyLimb operation = saved("{names:['earlier-modification_17']}");
		history.add(previous);
		history.add(operation);
		operation.process(Collections.emptyList());
		assertSame(owner.limb, operation.getLimb());
		assertEquals("robot", operation.getBuilderName());
	}

	@ParameterizedTest
	@ValueSource(strings = {"leg_0", "leg_01", "leg_-1", "leg_+1", "leg_2147483648", "leg_17-extra", "leg_extra_17"})
	void malformedOutputIdsAreNotGuessed(String selected) {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{names:['" + selected + "']}");
		history.add(producer("robot", "leg"));
		history.add(operation);
		assertThrows(RuntimeException.class, () -> operation.process(Collections.emptyList()));
		verify(owner.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void laterProducersCannotSupplyAnEarlierOperationsMissingTarget() {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{names:['leg_17']}");
		history.add(operation);
		history.add(producer("robot", "leg"));
		assertThrows(RuntimeException.class, () -> operation.process(Collections.emptyList()));
		verify(owner.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void collidingOutputNamespacesAreRejectedRatherThanMatchedByLongestPrefix() {
		Owner first = owner("first", "leg"), second = owner("second", "leg_1");
		ModifyLimb operation = saved("{names:['leg_1']}");
		history.add(producer("first", "leg"));
		history.add(producer("second", "leg_1"));
		history.add(operation);
		RuntimeException failure = assertThrows(RuntimeException.class,
				() -> operation.process(Collections.emptyList()));
		assertTrue(failure.getMessage().contains("Ambiguous"));
		verify(first.builder, never()).addModification(any(ModifyLimb.class));
		verify(second.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void legacySavedLimbSurvivesRemovalOfTheSelectedCadOutputs() {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{limbName:'leg',names:['removed-part_99']}");
		assertDoesNotThrow(() -> operation.process(Collections.emptyList()));
		assertEquals("robot", operation.getBuilderName());
		assertSame(owner.limb, operation.getLimb());
		verify(owner.builder).addModification(operation);
	}

	@Test
	void knownTargetDoesNotRequireSelectedGeometryNames() {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{builderName:'robot',limbName:'leg'}");
		operation.process(Collections.emptyList());
		assertSame(owner.limb, operation.getLimb());
	}

	@Test
	void liveLimbBindingCapturesItsStableNameBeforeFirstReplay() {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = new ModifyLimb().setLimb(owner.limb).setNames(Collections.emptyList());
		operation.setCaDoodleFile(file);
		ModifyLimb restored = GSON.fromJson(GSON.toJson(operation), ModifyLimb.class);
		restored.setCaDoodleFile(file);
		restored.process(Collections.emptyList());
		assertSame(owner.limb, restored.getLimb());
		assertEquals("robot", restored.getBuilderName());
	}

	@Test
	void builderIdentityIsSerializedAlongsideTheLimb() {
		ModifyLimb operation = saved("{limbName:'leg',names:['removed-part_99']}");
		operation.setBuilderName("robot");
		ModifyLimb restored = GSON.fromJson(GSON.toJson(operation), ModifyLimb.class);
		assertEquals("robot", restored.getBuilderName());
	}

	@Test
	void persistedTargetDoesNotFollowAnUnrelatedRenamedMesh() {
		Owner original = owner("original", "leg");
		Owner other = owner("other", "different-leg");
		ModifyLimb operation = saved("{builderName:'original',limbName:'leg',names:['reused-name']}");
		operation.process(Collections.singletonList(part("reused-name", "other", "different-leg")));
		assertEquals("original", operation.getBuilderName());
		assertSame(original.limb, operation.getLimb());
		verify(other.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void legacyDuplicateLimbNamesCanUseAnExactSelectedOwner() {
		Owner first = owner("first", "leg");
		Owner second = owner("second", "leg");
		ModifyLimb operation = saved("{limbName:'leg',names:['selected']}");
		operation.process(Collections.singletonList(part("selected", "second", "leg")));
		assertEquals("second", operation.getBuilderName());
		assertSame(second.limb, operation.getLimb());
		verify(first.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void multipleSelectedOwnersAreRejectedRegardlessOfIncomingOrder() {
		Owner first = owner("first", "leg"), second = owner("second", "leg");
		CSG a = part("first-part", "first", "leg"), b = part("second-part", "second", "leg");
		for (List<CSG> incoming : Arrays.asList(Arrays.asList(a, b), Arrays.asList(b, a))) {
			ModifyLimb operation = saved("{limbName:'leg',names:['first-part','second-part']}");
			RuntimeException failure = assertThrows(RuntimeException.class, () -> operation.process(incoming));
			assertTrue(failure.getMessage().contains("Ambiguous"));
		}
		verify(first.builder, never()).addModification(any(ModifyLimb.class));
		verify(second.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void selectedBodyCannotSupplyTheOwnerForAnotherSelectedLimb() {
		Owner first = owner("first", "leg"), second = owner("second", "leg");
		CSG body = part("body", "first", "leg");
		when(body.getLimbName()).thenReturn(Optional.empty());
		CSG selectedLimb = part("selected-limb", "second", "leg");
		ModifyLimb operation = saved("{limbName:'leg',names:['body','selected-limb']}");
		operation.process(Arrays.asList(body, selectedLimb));
		assertEquals("second", operation.getBuilderName());
		assertSame(second.limb, operation.getLimb());
		verify(first.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void ambiguousLegacyOwnershipFailsRatherThanChoosingAnotherRobot() {
		Owner first = owner("first", "leg");
		Owner second = owner("second", "leg");
		ModifyLimb operation = saved("{limbName:'leg',names:['removed-part_99']}");
		RuntimeException failure = assertThrows(RuntimeException.class,
				() -> operation.process(Collections.emptyList()));
		assertTrue(failure.getMessage().contains("Ambiguous"));
		verify(first.builder, never()).addModification(any(ModifyLimb.class));
		verify(second.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void missingPersistedOwnerIsNotReplacedWithAnotherRobot() {
		Owner other = owner("other", "leg");
		ModifyLimb operation = saved("{builderName:'missing',limbName:'leg',names:['selected']}");
		assertThrows(RuntimeException.class,
				() -> operation.process(Collections.singletonList(part("selected", "other", "leg"))));
		assertEquals("missing", operation.getBuilderName());
		verify(other.builder, never()).addModification(any(ModifyLimb.class));
	}

	@Test
	void replayRefreshesRecreatedKinematicsWithoutChangingTheTarget() {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{limbName:'leg',names:['removed-part_99']}");
		operation.process(Collections.emptyList());
		DHParameterKinematics replacement = limb("leg");
		when(owner.base.getLimbByName("leg")).thenReturn(replacement);
		operation.process(Collections.emptyList());
		assertSame(replacement, operation.getLimb());
		assertEquals("robot", operation.getBuilderName());
	}

	@Test
	void elbowRegenerationOnlyReplacesTheExactLimbAndRobot() throws Exception {
		Owner owner = owner("robot", "leg");
		ModifyLimb operation = saved("{builderName:'robot',limbName:'leg',names:['selected']}");
		operation.setElbow(new TransformNR());
		CSG selected = part("selected", "robot", "leg");
		CSG similar = part("similar", "robot", "leg-long");
		CSG anotherRobot = part("another", "other", "leg");
		CSG regenerated = mock(CSG.class);
		when(owner.cad.generateCad(null, owner.limb))
				.thenReturn(new ArrayList<>(Collections.singletonList(regenerated)));
		List<CSG> result = operation.process(Arrays.asList(selected, similar, anotherRobot));
		assertEquals(Arrays.asList(similar, anotherRobot, regenerated), result);
		verify(regenerated).setLimbName("leg");
		verify(regenerated).setMobileBaseName("robot");
	}

	private ModifyLimb saved(String json) {
		ModifyLimb operation = GSON.fromJson(json, ModifyLimb.class);
		operation.setCaDoodleFile(file);
		return operation;
	}

	private static AddRobotLimb producer(String owner, String name) {
		AddRobotLimb operation = mock(AddRobotLimb.class);
		when(operation.getName()).thenReturn(name);
		when(operation.getBuilderName()).thenReturn(owner);
		return operation;
	}

	private Owner owner(String name, String limbName) {
		Owner owner = new Owner(limbName);
		when(owner.builder.getMobileBase()).thenReturn(owner.base);
		when(owner.builder.getCadManager()).thenReturn(owner.cad);
		when(owner.base.getLimbByName(limbName)).thenReturn(owner.limb);
		robots.put(name, owner.builder);
		return owner;
	}

	private static DHParameterKinematics limb(String name) {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		when(limb.getScriptingName()).thenReturn(name);
		when(limb.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		when(limb.getCurrentJointSpaceTarget()).thenReturn(new double[]{0});
		DHChain chain = new DHChain(limb);
		DHLink link = new DHLink(0, 0, 1, 0);
		chain.getLinks().add(link);
		when(limb.getDhChain()).thenReturn(chain);
		when(limb.getDhLink(0)).thenReturn(link);
		when(limb.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR());
		return limb;
	}

	private static CSG part(String name, String owner, String limb) {
		CSG part = mock(CSG.class);
		when(part.getName()).thenReturn(name);
		when(part.getMobileBaseName()).thenReturn(Optional.of(owner));
		when(part.getLimbName()).thenReturn(Optional.of(limb));
		return part;
	}

	private static final class Owner {
		final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		final MobileBase base = mock(MobileBase.class);
		final MobileBaseCadManager cad = mock(MobileBaseCadManager.class);
		final DHParameterKinematics limb;

		Owner(String name) {
			limb = ModifyLimbIdentityTest.limb(name);
		}
	}
}
