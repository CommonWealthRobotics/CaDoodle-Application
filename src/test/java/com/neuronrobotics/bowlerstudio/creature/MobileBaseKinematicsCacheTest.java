package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.cache.KinematicsCadCache;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.scene.transform.Affine;

class MobileBaseKinematicsCacheTest {
	@TempDir
	Path workspace;

	@Test
	void sharedManagerLoadsGeometryAndStillPublishesAndReattachesScriptBehavior() throws Exception {
		File script = workspace.resolve("robot.groovy").toFile();
		Files.write(script.toPath(), "cache-aware generator".getBytes(StandardCharsets.UTF_8));
		MobileBase base = OfflineMobileBaseCadManager.body("base");
		DHParameterKinematics limb = OfflineMobileBaseCadManager.attach(base, null);
		when(limb.getXml()).thenReturn("<limb/>");
		when(limb.getRootListener()).thenReturn(new Affine());
		Affine frame = new Affine();
		when(limb.getDhLink(0).getListener()).thenReturn(frame);
		when(limb.getListener(0)).thenReturn(frame);
		AtomicInteger builds = new AtomicInteger();
		AtomicInteger hooks = new AtomicInteger();
		ICachedCadGenerator generator = (chain, index, cached) -> {
			hooks.incrementAndGet();
			ArrayList<CSG> output;
			if (cached.isEmpty()) {
				builds.incrementAndGet();
				output = new ArrayList<>(
						Collections.singletonList(new Cube(4).toCSG().setName("green linkage").setManipulator(frame)));
			} else {
				assertTrue(cached.keySet().iterator().next().isFile());
				output = new ArrayList<>(cached.values());
			}
			output.get(0).setManufacturing(incoming -> incoming);
			return output;
		};
		CSGDatabaseInstance db = new CSGDatabaseInstance(workspace.resolve("db.json").toFile());
		Manager manager = new Manager(db, base, script, generator, new KinematicsCadCache(workspace));
		ArrayList<CSG> cold = manager.generateCad(db, limb);
		ArrayList<CSG> warm = manager.generateCad(db, limb);
		assertEquals(1, builds.get());
		assertEquals(2, hooks.get());
		assertEquals(1, cold.size());
		assertEquals(1, warm.size());
		assertNotSame(cold.get(0), warm.get(0));
		assertSame(frame, warm.get(0).getManipulator());
		assertSame(warm.get(0), warm.get(0).prepForManufacturing());
		assertEquals(warm, manager.getDHtoCadMap().get(limb));
		assertEquals(warm, manager.getLinktoCadMap().get(limb.getLinkConfiguration(0)));
		assertEquals(warm, manager.getAllCad());
		verify(manager.display, times(2)).addCSG(anyList(), eq(script));
	}

	private static final class Manager extends MobileBaseCadManager {
		private final File script;
		private final IgenerateCad generator;
		private final KinematicsCadCache cache;
		private final ICadGenerator fallback = mock(ICadGenerator.class);
		final IMobileBaseUI display = mock(IMobileBaseUI.class);

		Manager(CSGDatabaseInstance db, MobileBase base, File script, IgenerateCad generator,
				KinematicsCadCache cache) {
			super(db, base, mock(IMobileBaseUI.class));
			this.script = script;
			this.generator = generator;
			this.cache = cache;
			setAutoRegen(false);
		}

		@Override
		public void setMobileBase(CSGDatabaseInstance db, MobileBase base) {
			// Offline fixture; omit device and script loading;
		}

		@Override
		protected IgenerateCad getIgenerateCad(CSGDatabaseInstance db, DHParameterKinematics limb) {
			return generator;
		}

		@Override
		protected ICadGenerator getConfigurationDisplay(CSGDatabaseInstance db) {
			return fallback;
		}

		@Override
		protected KinematicsCadCache getKinematicsCadCache() {
			return cache;
		}

		@Override
		public File getCadScriptFromLimnb(DHParameterKinematics limb) {
			return script;
		}

		@Override
		public IMobileBaseUI getUi() {
			return display;
		}
	}
}
