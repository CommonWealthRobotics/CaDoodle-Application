package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.scene.transform.Affine;

class MobileBaseDisplayPhysicsTest extends com.commonwealthrobotics.JavaFxTest {
	private final CSGDatabaseInstance database = new CaDoodleFile().getCsgDBinstance();

	@Test
	void cachedFiducialIsAlwaysDisplayOnlyWhileManufacturingBodyStaysPhysical() {
		MobileBase base = base();
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(database, base);
		CSG body = new Cube(12).toCSG();
		when(manager.generator.generateBody(base)).thenReturn(new ArrayList<>(Collections.singletonList(body)));
		CSG marker = manager.getFiducial(database);
		assertDisplayOnly(marker);
		marker.getStorage().delete("no-physics");
		assertSame(marker, manager.getFiducial(database));
		assertDisplayOnly(marker);
		manager.generateBody(database);
		assertDisplayOnly(marker);
		assertFalse(body.getStorage().contains("no-physics"));
	}

	@Test
	void configurationFallbackIsMarkedBeforePublicationEvenOutsideConfigurationMode() {
		MobileBase base = base();
		OfflineFiducialCadManager manager = new OfflineFiducialCadManager(database, base);
		ArrayList<CSG> display = new ArrayList<>(Arrays.asList(new Cube(3).toCSG(), new Cube(4).toCSG()));
		when(manager.generator.generateBody(base)).thenReturn(new ArrayList<>());
		when(manager.fallback.generateBody(base)).thenReturn(display);
		doAnswer(call -> {
			for (Object part : (java.util.Collection<?>) call.getArguments()[0])
				assertDisplayOnly((CSG) part);
			return null;
		}).when(manager.display).setAllCSG(anyCollection(), isNull(File.class));
		assertFalse(manager.isConfigMode());
		manager.generateBody(database);
		verify(manager.display).setAllCSG(anyCollection(), isNull(File.class));
		for (CSG part : manager.getAllCad())
			assertDisplayOnly(part);
	}

	private static MobileBase base() {
		MobileBase base = mock(MobileBase.class);
		when(base.getScriptingName()).thenReturn("display-test");
		when(base.isAvailable()).thenReturn(true);
		when(base.getAllDHChains()).thenReturn(new ArrayList<>());
		when(base.getRootListener()).thenReturn(new Affine());
		when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
		when(base.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		return base;
	}

	private static void assertDisplayOnly(CSG part) {
		assertEquals(Boolean.TRUE, part.getStorage().getValue("no-physics").orElse(false));
	}
}
