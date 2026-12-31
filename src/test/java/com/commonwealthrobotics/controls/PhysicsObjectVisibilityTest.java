package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.scene.shape.MeshView;

class PhysicsObjectVisibilityTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void propertyPresenceHidesDisplayHaloAndEdgesWithoutChangingCadFlags() throws Exception {
		onFx(() -> {
			for (boolean value : new boolean[]{true, false}) {
				Fixture f = new Fixture();
				f.part.getStorage().set("no-physics", value);
				f.visibility.hide(f.meshes);
				assertFalse(f.holder.getDisplay().isVisible());
				assertFalse(f.holder.getHalo().isVisible());
				assertFalse(f.holder.edges.isVisible());
				assertFalse(f.part.isHide());
				assertEquals(value, f.part.getStorage().getValue("no-physics").get());
				f.visibility.restore();
				assertTrue(f.holder.getDisplay().isVisible());
				assertTrue(f.holder.getHalo().isVisible());
				assertTrue(f.holder.edges.isVisible());
			}
		});
	}

	@Test
	void cleanupRestoresEveryOriginalVisibilityCombinationAndIsIdempotent() throws Exception {
		onFx(() -> {
			for (int mask = 0; mask < 8; mask++) {
				Fixture f = new Fixture();
				f.part.getStorage().set("no-physics", true);
				boolean display = (mask & 1) != 0;
				boolean halo = (mask & 2) != 0;
				boolean edges = (mask & 4) != 0;
				f.holder.getDisplay().setVisible(display);
				f.holder.getHalo().setVisible(halo);
				f.holder.edges.setVisible(edges);
				f.visibility.hide(f.meshes);
				f.visibility.hide(f.meshes);
				f.holder.getDisplay().setVisible(true);
				f.holder.getHalo().setVisible(true);
				f.holder.edges.setVisible(true);
				assertFalse(f.holder.getDisplay().isVisible());
				assertFalse(f.holder.getHalo().isVisible());
				assertFalse(f.holder.edges.isVisible());
				f.visibility.restore();
				f.visibility.restore();
				assertEquals(display, f.holder.getDisplay().isVisible());
				assertEquals(halo, f.holder.getHalo().isVisible());
				assertEquals(edges, f.holder.edges.isVisible());
				f.holder.getDisplay().setVisible(!display);
				assertEquals(!display, f.holder.getDisplay().isVisible());
				f.visibility.hide(f.meshes);
				f.visibility.restore();
				assertEquals(!display, f.holder.getDisplay().isVisible());
			}
		});
	}

	@Test
	void ordinaryPhysicsObjectsAreUntouched() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.holder.getHalo().setVisible(false);
			f.visibility.hide(f.meshes);
			assertTrue(f.holder.getDisplay().isVisible());
			assertFalse(f.holder.getHalo().isVisible());
			assertTrue(f.holder.edges.isVisible());
			f.holder.getDisplay().setVisible(false);
			f.visibility.restore();
			assertFalse(f.holder.getDisplay().isVisible());
		});
	}

	@Test
	void cleanupRestoresDetachedNodesAndAllowsAbsentHalos() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.part.getStorage().set("no-physics", true);
			f.part.setIsHide(true);
			f.holder.setHalo(null);
			f.holder.getDisplay().setVisible(false);
			f.visibility.hide(f.meshes);
			f.meshes.clear();
			f.visibility.restore();
			assertFalse(f.holder.getDisplay().isVisible());
			assertTrue(f.holder.edges.isVisible());
			assertTrue(f.part.isHide());
		});
	}

	private static final class Fixture {
		final CSG part = new Cube(10).toCSG();
		final SelectionSession session = mock(SelectionSession.class);
		final SelectionSession.MeshHolder holder = session.new MeshHolder(new MeshView(), new MeshView(),
				part.getBounds());
		final HashMap<CSG, SelectionSession.MeshHolder> meshes = new HashMap<>();
		final PhysicsObjectVisibility visibility = new PhysicsObjectVisibility();

		Fixture() {
			meshes.put(part, holder);
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
