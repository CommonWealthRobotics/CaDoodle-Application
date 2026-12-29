package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.sdk.addons.kinematics.AbstractLink;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration;
import com.neuronrobotics.sdk.addons.kinematics.LinkFactory;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.scene.transform.Affine;

class MobileBaseFiducialVisualizerTest {
	private final CSGDatabaseInstance db = new CaDoodleFile().getCsgDBinstance();

	@Test
	void registersOneLocalMarkerAndPreservesBridgeIdentityAcrossClear() throws Exception {
		MobileBase base = base("robot");
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, base);
		CSG marker = manager.getFiducial(db);
		assertMarker(manager, base, marker);
		assertTrue(marker.isNoScale());
		assertTrue(marker.isAlwaysShow());
		assertTrue(marker.isMotionLock());
		assertNull(marker.prepForManufacturing());
		assertEquals(Boolean.TRUE, marker.getStorage().getValue("no-physics").get());
		assertSame(base.getRootListener(), marker.getManipulator());
		assertEquals(-1, marker.getMinX(), 1e-8);
		assertEquals(9, marker.getMaxX(), 1e-8);
		assertEquals(-1, marker.getMinY(), 1e-8);
		assertEquals(9, marker.getMaxY(), 1e-8);
		assertEquals(-3, marker.getMinZ(), 1e-8);
		assertEquals(3, marker.getMaxZ(), 1e-8);
		marker.setName("project-marker").setMobileBaseName("project-robot");
		marker.getStorage().set(RobotFiducialGeometry.OWNER_KEY, "project-robot");
		manager.clear();
		assertSame(marker, manager.getFiducial(db));
		assertEquals("project-marker", marker.getName());
		assertTrue(RobotFiducialGeometry.belongsTo(marker, "project-robot"));
		assertEquals(1, manager.pinLoads);
		assertMarker(manager, base, marker);
	}

	@Test
	void bodyGenerationReplacesOnlyItsOwnPartsAndPublishesMarkerBeforeDisplay() throws Exception {
		MobileBase base = base("root");
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, base);
		CSG marker = manager.getFiducial(db);
		doAnswer(call -> {
			assertTrue(((java.util.Collection<?>) call.getArguments()[0]).contains(marker));
			return null;
		}).when(manager.display).setAllCSG(anyCollection(), isNull(java.io.File.class));
		for (int i = 0; i < 3; i++) {
			assertEquals(2, manager.generateBody(db, base, i == 0).size());
			assertEquals(2, manager.getAllCad().size());
			assertMarker(manager, base, marker);
		}
		Field stl = MobileBaseCadManager.class.getDeclaredField("showingStl");
		stl.setAccessible(true);
		stl.setBoolean(manager, true);
		manager.generateBody(db);
		assertEquals(2, manager.getAllCad().size());
		assertMarker(manager, base, marker);
		verify(manager.generator, times(3)).generateBody(base);
	}

	@Test
	void generatorAndFallbackFailuresStillPublishMarker() {
		MobileBase base = base("root");
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, base);
		when(manager.generator.generateBody(base)).thenThrow(new IllegalStateException("generator failed"));
		assertEquals(2, manager.generateBody(db).size());
		CSG marker = manager.getFiducial(db);
		when(manager.fallback.generateBody(base)).thenThrow(new IllegalStateException("fallback failed"));
		assertEquals(Collections.singletonList(marker), manager.generateBody(db));
		assertMarker(manager, base, marker);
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
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, root);
		for (int i = 0; i < 3; i++) {
			assertEquals(5, manager.generateBody(db).size());
			assertEquals(5, manager.getAllCad().size());
			assertEquals(2, manager.getBasetoCadMap().get(root).size());
			assertEquals(2, manager.getBasetoCadMap().get(follower).size());
			assertEquals(1, manager.getDHtoCadMap().get(limb).size());
			assertEquals(2, manager.getAllCad().stream().filter(CSG::isHole).count());
		}
		assertEquals(2, manager.pinLoads);
	}

	@Test
	void foreignMarkerIsNeverClaimedByMetadataAndRootAffineTracksBothFrameComponents() throws Exception {
		MobileBase base = base("robot");
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, base);
		CSG foreign = RobotFiducialGeometry.capture(Arrays.asList(new Cube(1).toCSG()))
				.createHole("RobotFiducial-robot", "robot");
		manager.getBasetoCadMap().put(base, new ArrayList<>(Arrays.asList(foreign)));
		CSG marker = manager.getFiducial(db);
		assertNotSame(foreign, marker);
		assertTrue(manager.getBasetoCadMap().get(base).contains(foreign));
		double[] local = marker.getVertices().clone();
		TransformNR f = new TransformNR(30, -20, 7, new RotationNR(10, 35, -21));
		TransformNR r = new TransformNR(-8, 14, 5, new RotationNR(17, -41, 9));
		when(base.getFiducialToGlobalTransform()).thenReturn(f);
		when(base.getRobotToFiducialTransform()).thenReturn(r);
		HashMap<Affine, TransformNR> updates = new HashMap<>();
		Method update = MobileBaseCadManager.class.getDeclaredMethod("updateBase", MobileBase.class, TransformNR.class,
				HashMap.class);
		update.setAccessible(true);
		update.invoke(manager, base, base.getFiducialToGlobalTransform(), updates);
		updates.forEach((affine, pose) -> TransformFactory.nrToAffine(pose, affine));
		assertEquals(0,
				f.times(r).getMatrixTransform()
						.minus(TransformFactory.affineToNr(marker.getManipulator()).getMatrixTransform()).normF(),
				1e-8);
		assertArrayEquals(local, marker.getVertices(), 0);
	}

	@Test
	void markerTraversalVisitsSharedAndCyclicBodyIdentitiesOnlyOnce() {
		MobileBase root = OfflineFiducialCadManager.body("same-name");
		MobileBase follower = OfflineFiducialCadManager.body("same-name");
		OfflineFiducialCadManager.attach(root, follower);
		OfflineFiducialCadManager.attach(root, follower);
		OfflineFiducialCadManager.attach(follower, root);
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, root);
		assertEquals(Arrays.asList(manager.getFiducial(db, root), manager.getFiducial(db, follower)),
				manager.getFiducials(db, root));
		assertEquals(2, manager.getAllCad().size());
		assertEquals(2, manager.pinLoads);
	}

	@Test
	void publicLimbOutputIncludesPhysicalDescendantsButNotManagerMarkers() {
		MobileBase root = OfflineFiducialCadManager.body("root");
		MobileBase follower = OfflineFiducialCadManager.body("follower");
		MobileBase nested = OfflineFiducialCadManager.body("nested");
		DHParameterKinematics limb = OfflineFiducialCadManager.attach(root, follower);
		DHParameterKinematics nestedLimb = OfflineFiducialCadManager.attach(follower, nested);
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, root);
		for (int i = 0; i < 3; i++) {
			ArrayList<CSG> output = manager.generateCad(db, limb);
			assertEquals(4, output.size());
			assertTrue(output.stream().noneMatch(CSG::isHole));
			for (MobileBase body : Arrays.asList(follower, nested))
				for (CSG part : manager.getBasetoCadMap().get(body))
					assertEquals(!part.isHole(), output.contains(part));
			assertEquals(1, manager.getDHtoCadMap().get(limb).size());
			assertEquals(1, manager.getDHtoCadMap().get(nestedLimb).size());
			assertEquals(8, manager.generateBody(db).size());
			assertEquals(3, manager.getAllCad().stream().filter(CSG::isHole).count());
		}
	}

	@Test
	void cachedSiblingSubtreesRemainIsolatedAcrossIncrementalAndStlGeneration() throws Exception {
		MobileBase root = OfflineFiducialCadManager.body("same-name");
		MobileBase left = OfflineFiducialCadManager.body("same-name");
		MobileBase right = OfflineFiducialCadManager.body("same-name");
		OfflineFiducialCadManager.attach(root, left);
		OfflineFiducialCadManager.attach(root, right);
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, root);
		java.util.List<CSG> markers = manager.getFiducials(db, root);
		assertEquals(3, markers.size());
		assertEquals(markers, manager.getFiducials(db, root));
		assertEquals(8, manager.generateBody(db).size());
		CSG rightPhysical = manager.getBasetoCadMap().get(right).stream().filter(part -> !part.isHole()).findFirst()
				.get();
		for (int i = 0; i < 3; i++) {
			assertEquals(2, manager.generateBody(db, left, false).size());
			assertEquals(8, manager.getAllCad().size());
			assertTrue(manager.getAllCad().contains(rightPhysical));
			assertEquals(Collections.singletonList(markers.get(1)), manager.getFiducials(db, left));
		}
		Field stl = MobileBaseCadManager.class.getDeclaredField("showingStl");
		stl.setAccessible(true);
		stl.setBoolean(manager, true);
		reset(manager.generator);
		for (int i = 0; i < 3; i++) {
			assertEquals(8, manager.generateBody(db, root, false).size());
			assertEquals(8, manager.getAllCad().size());
			for (int body = 0; body < 3; body++)
				assertMarker(manager, Arrays.asList(root, left, right).get(body), markers.get(body));
		}
		assertEquals(8, manager.generateBody(db).size());
		verifyZeroInteractions(manager.generator);
		assertEquals(3, manager.pinLoads);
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

	private static void assertMarker(MobileBaseCadManager manager, MobileBase base, CSG marker) {
		assertTrue(marker.isHole());
		assertEquals(1, manager.getBasetoCadMap().get(base).stream().filter(part -> part == marker).count());
		assertEquals(1, manager.getAllCad().stream().filter(part -> part == marker).count());
	}
}
