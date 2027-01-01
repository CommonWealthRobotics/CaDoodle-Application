package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Translate;

class SelectionPhysicsDisplayTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void freePartsTranslateAndTumbleOnActualMeshesWithoutChangingGeometry() throws Exception {
		onFx(() -> {
			for (double height : new double[]{.001, 20}) {
				Fixture f = new Fixture(height);
				Affine pose = new Affine();
				f.physics.bind(f.part, pose);
				f.physics.bind(f.part, pose);
				TransformFactory.nrToAffine(new TransformNR(3, -4, -2, new RotationNR(25, 40, 15)), pose);
				Point3D point = new Point3D(2, 3, 4);
				assertEquals(pose.transform(point), f.holder.getDisplay().localToParent(point));
				assertEquals(pose.transform(point), f.holder.getHalo().localToParent(point));
				assertEquals(pose.transform(point), f.holder.edges.localToParent(point));
				assertEquals(1, f.holder.getDisplay().getTransforms().size());
				assertTrue(f.cached.getTransforms().isEmpty());
				assertFalse(f.part.hasManipulator());
				assertEquals(height, f.part.getMinZ(), 1e-9);
				f.physics.clear();
				assertTrue(f.holder.getDisplay().getTransforms().isEmpty());
				assertTrue(f.holder.getHalo().getTransforms().isEmpty());
				assertTrue(f.holder.edges.getTransforms().isEmpty());
			}
		});
	}

	@Test
	void pausedPoseIsImmediatelySharedWithReplacementDisplayAndLazyHalo() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(20);
			Affine pose = new Affine();
			pose.setTz(-7);
			f.physics.bind(f.part, pose);
			MeshView oldDisplay = f.holder.getDisplay();
			MeshView oldHalo = f.holder.getHalo();
			f.holder.setDisplay(f.part.newMesh());
			f.holder.setHalo(f.part.newMesh(true));
			assertEquals(-7, f.holder.getDisplay().getLocalToParentTransform().getTz());
			assertEquals(-7, f.holder.getHalo().getLocalToParentTransform().getTz());
			assertFalse(oldDisplay.getTransforms().contains(pose));
			assertFalse(oldHalo.getTransforms().contains(pose));
			f.physics.clear();
			assertTrue(f.holder.getDisplay().getTransforms().isEmpty());
			assertTrue(f.holder.getHalo().getTransforms().isEmpty());
		});
	}

	@Test
	void stopRemovesOnlyOwnedTransformsAcrossDisplayRebuildsAndRestart() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture(20);
			Translate existing = new Translate(9, 0, 0);
			f.holder.getDisplay().getTransforms().add(existing);
			Affine first = new Affine();
			f.physics.bind(f.part, first);
			SelectionSession.MeshHolder replacement = f.session.new MeshHolder(f.part.newMesh(), null,
					f.part.getBounds());
			f.meshes.put(f.part, replacement);
			f.physics.bind(f.part, first);
			f.physics.clear();
			assertEquals(java.util.Collections.singletonList(existing), f.holder.getDisplay().getTransforms());
			assertTrue(replacement.getDisplay().getTransforms().isEmpty());
			Affine next = new Affine();
			f.physics.bind(f.part, next);
			assertEquals(java.util.Collections.singletonList(next), replacement.getDisplay().getTransforms());
			f.physics.clear();
			assertTrue(replacement.getDisplay().getTransforms().isEmpty());
		});
	}

	@Test
	void forwardsAuthoritativeBasePoseIndependentlyOfMeshBindings() {
		com.neuronrobotics.sdk.addons.kinematics.MobileBase base = mock(
				com.neuronrobotics.sdk.addons.kinematics.MobileBase.class);
		TransformNR pose = new TransformNR(12, -7, 19, new RotationNR(20, 60, -10));
		java.util.concurrent.atomic.AtomicReference<TransformNR> received = new java.util.concurrent.atomic.AtomicReference<>();
		SelectionPhysicsDisplay display = new SelectionPhysicsDisplay(mock(SelectionSession.class), (robot, frame) -> {
			assertSame(base, robot);
			received.set(frame);
		});
		display.updateBasePose(base, pose);
		assertSame(pose, received.get());
	}

	private static final class Fixture {
		final SelectionSession session = mock(SelectionSession.class);
		final HashMap<CSG, SelectionSession.MeshHolder> meshes = new HashMap<>();
		final SelectionPhysicsDisplay physics = new SelectionPhysicsDisplay(session);
		final CSG part;
		final MeshView cached;
		final SelectionSession.MeshHolder holder;

		Fixture(double height) {
			part = new Cube(10).toCSG().toZMin().movez(height);
			cached = part.getMesh();
			holder = session.new MeshHolder(part.newMesh(), part.newMesh(true), part.getBounds());
			assertNotSame(cached, holder.getDisplay());
			meshes.put(part, holder);
			when(session.getMeshes()).thenReturn(meshes);
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
