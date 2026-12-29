package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class MobileBaseBuilderFiducialLoadTest {
	@Test
	void followerBuilderEnsuresOnlyItsSubtreeOnTheOwningManager() throws Exception {
		CSGDatabaseInstance db = new CaDoodleFile().getCsgDBinstance();
		MobileBase root = OfflineFiducialCadManager.body("same-name");
		MobileBase follower = OfflineFiducialCadManager.body("same-name");
		MobileBase nested = OfflineFiducialCadManager.body("same-name");
		MobileBase sibling = OfflineFiducialCadManager.body("same-name");
		OfflineFiducialCadManager.attach(root, follower);
		OfflineFiducialCadManager.attach(root, sibling);
		OfflineFiducialCadManager.attach(follower, nested);
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, root);
		MobileBaseBuilder builder = new MobileBaseBuilder(db, follower) {
			@Override
			protected MobileBaseCadManager loadCadManager(CSGDatabaseInstance database, MobileBase base) {
				assertSame(follower, base);
				return manager;
			}
		};
		for (int i = 0; i < 3; i++) {
			assertSame(manager, builder.getCadManager());
			assertEquals(2, manager.getAllCad().size());
			assertFalse(manager.getBasetoCadMap().containsKey(root));
			assertFalse(manager.getBasetoCadMap().containsKey(sibling));
			for (MobileBase body : java.util.Arrays.asList(follower, nested)) {
				CSG marker = manager.getFiducial(db, body);
				assertSame(body.getRootListener(), marker.getManipulator());
				assertEquals(1, manager.getBasetoCadMap().get(body).size());
			}
			manager.clear();
		}
		assertEquals(2, manager.pinLoads);
	}

	@Test
	void standaloneXmlLoadCreatesBodyMarkerWithoutAnyTimelineOperations() throws Exception {
		CSGDatabaseInstance db = new CaDoodleFile().getCsgDBinstance();
		MobileBase original = new MobileBase();
		original.setScriptingName("plain-xml");
		original.setGitSelfSource(new String[]{"offline", "plain-xml.xml"});
		original.setGlobalToFiducialTransform(new TransformNR(30, -15, 9, new RotationNR(12, 41, -8)));
		original.setRobotToFiducialTransform(new TransformNR(-4, 8, 3, new RotationNR(-7, 19, 23)));
		String xml = original.getXml();
		for (int reload = 0; reload < 2; reload++) {
			MobileBase loaded = new MobileBase(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
			OfflineFiducialCadManager manager = new OfflineFiducialCadManager(db, loaded);
			MobileBaseBuilder builder = new MobileBaseBuilder(db, loaded) {
				@Override
				protected MobileBaseCadManager loadCadManager(CSGDatabaseInstance database, MobileBase base) {
					assertSame(loaded, base);
					return manager;
				}
			};
			assertTrue(builder.operations.isEmpty());
			assertSame(manager, builder.getCadManager());
			CSG marker = manager.getFiducial(db);
			assertSame(manager, builder.getCadManager());
			assertEquals(1, manager.getBasetoCadMap().get(loaded).size());
			assertEquals(1, manager.getAllCad().size());
			assertSame(marker, manager.getBasetoCadMap().get(loaded).get(0));
			assertSame(loaded.getRootListener(), marker.getManipulator());
			assertEquals(0,
					loaded.forwardOffset(new TransformNR()).getMatrixTransform()
							.minus(TransformFactory.affineToNr(marker.getManipulator()).getMatrixTransform()).normF(),
					1e-8);
			assertTrue(marker.isHole());
			manager.clear();
			builder.getCadManager();
			assertSame(marker, manager.getAllCad().get(0));
			assertEquals(1, manager.pinLoads);
			assertTrue(builder.operations.isEmpty());
		}
	}
}
