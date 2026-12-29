package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.AbstractLink;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration;
import com.neuronrobotics.sdk.addons.kinematics.LinkFactory;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.scene.transform.Affine;

class MobileBaseCadRegenerationTest {
	private final CSGDatabaseInstance db = new CaDoodleFile().getCsgDBinstance();

	@Test
	void bodyGenerationReplacesOnlyItsOwnPartsAndPublishesBeforeDisplay() throws Exception {
		MobileBase base = base("root");
		OfflineMobileBaseCadManager manager = new OfflineMobileBaseCadManager(db, base);
		doAnswer(call -> {
			assertEquals(1, ((java.util.Collection<?>) call.getArguments()[0]).size());
			return null;
		}).when(manager.display).setAllCSG(anyCollection(), isNull(java.io.File.class));
		for (int i = 0; i < 3; i++) {
			assertEquals(1, manager.generateBody(db, base, i == 0).size());
			assertEquals(1, manager.getAllCad().size());
		}
		Field stl = MobileBaseCadManager.class.getDeclaredField("showingStl");
		stl.setAccessible(true);
		stl.setBoolean(manager, true);
		manager.generateBody(db);
		assertEquals(1, manager.getAllCad().size());
		verify(manager.generator, times(3)).generateBody(base);
	}

	@Test
	void generatorFailureUsesDisplayFallbackAndFallbackFailureLeavesNoParts() {
		MobileBase base = base("root");
		OfflineMobileBaseCadManager manager = new OfflineMobileBaseCadManager(db, base);
		when(manager.generator.generateBody(base)).thenThrow(new IllegalStateException("generator failed"));
		assertEquals(1, manager.generateBody(db).size());
		when(manager.fallback.generateBody(base)).thenThrow(new IllegalStateException("fallback failed"));
		assertTrue(manager.generateBody(db).isEmpty());
	}

	@Test
	void followersStayInTheirOwnBodyListWithoutDuplicatingGlobalParts() {
		MobileBase root = base("same-name");
		MobileBase follower = base("same-name");
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		DHLink joint = mock(DHLink.class);
		LinkConfiguration configuration = new LinkConfiguration();
		LinkFactory factory = mock(LinkFactory.class);
		when(root.getAllDHChains()).thenReturn(new ArrayList<>(Arrays.asList(limb)));
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getDhLink(0)).thenReturn(joint);
		when(limb.getLinkConfiguration(0)).thenReturn(configuration);
		when(limb.getFactory()).thenReturn(factory);
		when(factory.getLink(configuration)).thenReturn(mock(AbstractLink.class));
		when(joint.getSlaveMobileBase()).thenReturn(follower);
		OfflineMobileBaseCadManager manager = new OfflineMobileBaseCadManager(db, root);
		for (int i = 0; i < 3; i++) {
			assertEquals(3, manager.generateBody(db).size());
			assertEquals(3, manager.getAllCad().size());
			assertEquals(1, manager.getBasetoCadMap().get(root).size());
			assertEquals(1, manager.getBasetoCadMap().get(follower).size());
			assertEquals(1, manager.getDHtoCadMap().get(limb).size());
			assertEquals(0, manager.getAllCad().stream().filter(CSG::isHole).count());
		}
	}

	@Test
	void publicLimbOutputIncludesPhysicalDescendants() {
		MobileBase root = OfflineMobileBaseCadManager.body("root");
		MobileBase follower = OfflineMobileBaseCadManager.body("follower");
		MobileBase nested = OfflineMobileBaseCadManager.body("nested");
		DHParameterKinematics limb = OfflineMobileBaseCadManager.attach(root, follower);
		DHParameterKinematics nestedLimb = OfflineMobileBaseCadManager.attach(follower, nested);
		OfflineMobileBaseCadManager manager = new OfflineMobileBaseCadManager(db, root);
		for (int i = 0; i < 3; i++) {
			ArrayList<CSG> output = manager.generateCad(db, limb);
			assertEquals(4, output.size());
			assertTrue(output.stream().noneMatch(CSG::isHole));
			for (MobileBase body : Arrays.asList(follower, nested))
				for (CSG part : manager.getBasetoCadMap().get(body))
					assertTrue(output.contains(part));
			assertEquals(1, manager.getDHtoCadMap().get(limb).size());
			assertEquals(1, manager.getDHtoCadMap().get(nestedLimb).size());
			assertEquals(5, manager.generateBody(db).size());
			assertEquals(0, manager.getAllCad().stream().filter(CSG::isHole).count());
		}
	}

	@Test
	void cachedSiblingSubtreesRemainIsolatedAcrossIncrementalAndStlGeneration() throws Exception {
		MobileBase root = OfflineMobileBaseCadManager.body("same-name");
		MobileBase left = OfflineMobileBaseCadManager.body("same-name");
		MobileBase right = OfflineMobileBaseCadManager.body("same-name");
		OfflineMobileBaseCadManager.attach(root, left);
		OfflineMobileBaseCadManager.attach(root, right);
		OfflineMobileBaseCadManager manager = new OfflineMobileBaseCadManager(db, root);
		assertEquals(5, manager.generateBody(db).size());
		CSG rightPhysical = manager.getBasetoCadMap().get(right).stream().filter(part -> !part.isHole()).findFirst()
				.get();
		for (int i = 0; i < 3; i++) {
			assertEquals(1, manager.generateBody(db, left, false).size());
			assertEquals(5, manager.getAllCad().size());
			assertTrue(manager.getAllCad().contains(rightPhysical));
		}
		Field stl = MobileBaseCadManager.class.getDeclaredField("showingStl");
		stl.setAccessible(true);
		stl.setBoolean(manager, true);
		reset(manager.generator);
		for (int i = 0; i < 3; i++) {
			assertEquals(5, manager.generateBody(db, root, false).size());
			assertEquals(5, manager.getAllCad().size());
		}
		assertEquals(5, manager.generateBody(db).size());
		verifyZeroInteractions(manager.generator);
	}

	private static MobileBase base(String name) {
		MobileBase base = mock(MobileBase.class);
		when(base.getScriptingName()).thenReturn(name);
		when(base.isAvailable()).thenReturn(true);
		when(base.getAllDHChains()).thenReturn(new ArrayList<>());
		when(base.getRootListener()).thenReturn(new Affine());
		when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
		when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		return base;
	}

}
