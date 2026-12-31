package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.cache.CachedCadGeneration;
import com.neuronrobotics.bowlerstudio.creature.cache.KinematicsCadCache;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import groovy.lang.GroovyObject;
import groovy.lang.GroovyShell;
import javafx.scene.transform.Affine;

class GroovyKinematicsCacheTest {
	@TempDir
	Path workspace;

	@Test
	void groovyHookRestoresDiskCachedGeometryForReplacementLimb() throws Exception {
		File script = copyFixture();
		GroovyObject evaluated = evaluate(script);
		assertTrue(evaluated instanceof ICadGenerator);
		assertTrue(evaluated instanceof ICachedCadGenerator);
		ICadGenerator generator = (ICadGenerator) evaluated;
		DHParameterKinematics original = limb();
		ArrayList<CSG> cold = generation().generate(generator, script, original, 0, base(original));
		assertEquals(1, count(evaluated, "builds"));
		assertEquals(0, count(evaluated, "restores"));
		assertEquals(1, cold.size());
		assertEquals("local linkage", cold.get(0).getName());
		assertTrue(cold.get(0).getVertices().length > 0);
		assertSame(original.getDhLink(0).getListener(), cold.get(0).getManipulator());
		assertSame(cold.get(0), cold.get(0).prepForManufacturing());

		DHParameterKinematics replacement = limb();
		ArrayList<CSG> warm = generation().generate(generator, script, replacement, 0, base(replacement));
		assertEquals(1, count(evaluated, "builds"));
		assertEquals(1, count(evaluated, "restores"));
		assertEquals(1, warm.size());
		assertNotSame(cold.get(0), warm.get(0));
		assertEquals("local linkage", warm.get(0).getName());
		assertTrue(warm.get(0).getVertices().length > 0);
		List<?> cachedFiles = (List<?>) evaluated.getProperty("cachedFiles");
		assertEquals(1, cachedFiles.size());
		File mesh = (File) cachedFiles.get(0);
		assertTrue(mesh.isFile());
		assertTrue(mesh.getName().endsWith(".3mf"));
		assertTrue(mesh.toPath().startsWith(workspace.resolve("KinematicsCache").resolve(script.getName())));
		assertTrue(Files.size(mesh.toPath()) > 0);
		Affine currentFrame = (Affine) replacement.getDhLink(0).getListener();
		assertSame(currentFrame, warm.get(0).getManipulator());
		assertNotSame(cold.get(0).getManipulator(), warm.get(0).getManipulator());
		currentFrame.setTx(42);
		assertEquals(42, warm.get(0).getManipulator().getTx(), 0);
		assertEquals(0, cold.get(0).getManipulator().getTx(), 0);
		assertNotNull(warm.get(0).getManufacturing());
		assertSame(warm.get(0), warm.get(0).prepForManufacturing());
		List<?> manufacturingLimbs = (List<?>) evaluated.getProperty("manufacturingLimbs");
		assertEquals(2, manufacturingLimbs.size());
		assertSame(original, manufacturingLimbs.get(0));
		assertSame(replacement, manufacturingLimbs.get(1));

		Files.write(script.toPath(), "\n// Source revision; geometry unchanged\n".getBytes(StandardCharsets.UTF_8),
				StandardOpenOption.APPEND);
		GroovyObject revised = evaluate(script);
		ArrayList<CSG> rebuilt = generation().generate((ICadGenerator) revised, script, replacement, 0,
				base(replacement));
		assertEquals(1, count(revised, "builds"));
		assertEquals(0, count(revised, "restores"));
		assertEquals(1, rebuilt.size());
		assertEquals("local linkage", rebuilt.get(0).getName());
	}

	@Test
	void groovyGeneratorAlsoSupportsExistingCadGeneratorEntryPoints() throws Exception {
		GroovyObject evaluated = evaluate(copyFixture());
		ICadGenerator generator = (ICadGenerator) evaluated;
		DHParameterKinematics limb = limb();
		ArrayList<CSG> parts = generator.generateCad(limb, 0);
		assertEquals(1, parts.size());
		assertEquals("local linkage", parts.get(0).getName());
		assertSame(limb.getDhLink(0).getListener(), parts.get(0).getManipulator());
		assertEquals(1, count(evaluated, "builds"));
		assertEquals(0, count(evaluated, "restores"));
		assertTrue(generator.generateBody(base(limb)).isEmpty());
	}

	private File copyFixture() throws Exception {
		Path script = workspace.resolve("cacheAwareCad.groovy");
		try (InputStream source = getClass().getResourceAsStream("/robot-cad-cache/cacheAwareCad.groovy")) {
			assertNotNull(source);
			Files.copy(source, script);
		}
		return script.toFile();
	}

	private GroovyObject evaluate(File script) throws Exception {
		return (GroovyObject) new GroovyShell(getClass().getClassLoader()).evaluate(script);
	}

	private CachedCadGeneration generation() {
		return new CachedCadGeneration(new KinematicsCadCache(workspace));
	}

	private int count(GroovyObject generator, String property) {
		return ((Number) generator.getProperty(property)).intValue();
	}

	private DHParameterKinematics limb() {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		when(limb.getXml()).thenReturn("<limb name='local'/>");
		when(limb.getScriptingName()).thenReturn("local");
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getRootListener()).thenReturn(new Affine());
		DHLink link = mock(DHLink.class);
		when(link.getListener()).thenReturn(new Affine());
		when(limb.getDhLink(0)).thenReturn(link);
		return limb;
	}

	private MobileBase base(DHParameterKinematics limb) {
		MobileBase base = mock(MobileBase.class);
		when(base.getRootListener()).thenReturn(new Affine());
		when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
		return base;
	}
}
