package com.neuronrobotics.bowlerstudio.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.vitamins.Vitamins;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class VitaminMassMetadataTest extends JavaFxTest {
	@TempDir
	Path directory;
	private CSG.OptType previousBackend;

	@BeforeEach
	void useNativeGeometryBackend() {
		previousBackend = CSG.getDefaultOptionType();
		CSG.setDefaultOptType(CSG.OptType.Manifold3d);
		assertEquals(CSG.OptType.Manifold3d, CSG.getDefaultOptionType());
	}

	@AfterEach
	void restoreGeometryBackend() {
		CSG.setDefaultOptType(previousBackend);
	}

	@Test
	void clonePreservesExplicitMassWithoutSharingItsStorage() {
		CSG vitamin = new Cube(10).toCSG().setMassKG(0.125);
		CSG copy = vitamin.clone();
		assertMass(copy, 0.125);
		copy.setMassKG(0.25);
		assertMass(vitamin, 0.125);
	}

	@Test
	void rigidTransformsAndExportRotationPreserveExplicitMass() {
		CSG vitamin = new Cube(10).toCSG().setMassKG(0.125);
		assertMass(vitamin.transformed(new Transform()), 0.125);
		assertMass(vitamin.movex(35).movez(12).rotz(47), 0.125);
		assertMass(vitamin.clone().rotz(-90), 0.125);
	}

	@Test
	void scalingKnownVitaminDoesNotReplaceItsMeasuredMass() {
		CSG vitamin = new Cube(10).toCSG().setMassKG(0.125);
		assertMass(vitamin.scalex(2).scaley(3).scalez(4), 0.125);
	}

	@Test
	void emptyGeometryAlsoPreservesExplicitMassWithoutInventingOne() {
		CSG vitamin = new CSG().setMassKG(0.125);
		vitamin.setVertices(new double[0]);
		vitamin.setTriangles(new long[0]);
		assertMass(vitamin.clone(), 0.125);
		assertMass(vitamin.transformed(new Transform()), 0.125);
		assertFalse(new CSG().transformed(new Transform()).hasMassSet());
	}

	@Test
	void genericPartsKeepImplicitMassAndChangingVolume() {
		CSG part = new Cube(10).toCSG();
		CSG scaled = part.clone().scalex(2).scaley(3).scalez(4);
		assertFalse(part.hasMassSet());
		assertFalse(part.clone().hasMassSet());
		assertFalse(part.rotz(-90).hasMassSet());
		assertFalse(scaled.hasMassSet());
		assertEquals(24000, scaled.getVolume(), 0.001);
		assertEquals(0.7, scaled.getMassKG(0.7), 0.0);
	}

	@Test
	void historySynchronizationAndBooleanResultsDoNotInheritOperandMass() {
		CSG vitamin = new Cube(10).toCSG().setMassKG(0.125);
		CSG other = new Cube(10).toCSG().movex(5);
		assertFalse(new Cube(5).toCSG().historySync(vitamin).hasMassSet());
		assertFalse(vitamin.union(other).hasMassSet());
		assertFalse(vitamin.difference(other).hasMassSet());
		assertFalse(vitamin.hull().hasMassSet());
	}

	@Test
	void configuredMassLoadsWithoutOptionalCentroid() throws Exception {
		assertMass(loadVitamin(0.125, false, false), 0.125);
	}

	@Test
	void configuredMassLoadsWithIncompleteOrMalformedCentroid() throws Exception {
		assertMass(loadVitamin(0.125, true, false), 0.125);
		assertMass(loadVitamin(0.125, true, true), 0.125);
	}

	@Test
	void configuredNumericAndStringMassBecomeUsableDoubles() throws Exception {
		assertMass(loadVitamin(Integer.valueOf(2), false, false), 2.0);
		assertMass(loadVitamin("0.125", false, false), 0.125);
	}

	private CSG loadVitamin(Object mass, boolean centroidX, boolean malformedCentroid) throws Exception {
		String type = "mass-test-" + UUID.randomUUID();
		Files.write(directory.resolve("vitamin.groovy"),
				"return new eu.mihosoft.vrl.v3d.Cube(10).toCSG()\n".getBytes(StandardCharsets.UTF_8));
		ConcurrentHashMap<String, Object> metadata = new ConcurrentHashMap<>();
		metadata.put("scriptGit", directory.toString());
		metadata.put("scriptFile", "vitamin.groovy");
		ConcurrentHashMap<String, Object> configuration = new ConcurrentHashMap<>();
		configuration.put("massKg", mass);
		if (centroidX)
			configuration.put("massCentroidX", 0.0);
		if (malformedCentroid) {
			configuration.put("massCentroidY", "unknown");
			configuration.put("massCentroidZ", 0.0);
		}
		ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> database = new ConcurrentHashMap<>();
		database.put("meta", metadata);
		database.put("fixture", configuration);
		// Seed only this fixture type; the real loader runs a local script without fetching a database.
		Field field = Vitamins.class.getDeclaredField("databaseSet");
		field.setAccessible(true);
		@SuppressWarnings("unchecked")
		Map<String, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> databases = (Map<String, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>>) field
				.get(null);
		databases.put(type, database);
		try {
			return Vitamins.get(new CSGDatabaseInstance(directory.resolve(type + ".json").toFile()), type, "fixture");
		} finally {
			databases.remove(type);
		}
	}

	private static void assertMass(CSG part, double expected) {
		assertNotNull(part);
		assertTrue(part.hasMassSet(), "Explicit vitamin mass must survive geometry copies and optional metadata");
		assertEquals(expected, part.getMassKG(-1), 0.0);
	}
}
