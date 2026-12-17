package com.commonwealthrobotics.rotate;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.RulerManager;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.sdk.addons.kinematics.math.EulerAxis;

import javafx.scene.DepthTest;
import javafx.scene.Node;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;

class RotationOverlayTest extends JavaFxTest {
	@Test
	void allAxesUseDepthIndependentDoubleSidedMeshes() throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			for (EulerAxis axis : EulerAxis.values()) {
				RotationHandle rotation = new RotationHandle(axis, new Affine(), new Affine(), null, null, null,
						new Affine(), new RulerManager(null), transform -> {
						});
				for (Node node : new Node[]{rotation.handle.getSurface(), rotation.controlCircle.getSurface(),
						rotation.arc}) {
					assertTrue(node instanceof MeshView,
							"Rotation overlays must use the depth-aware 3D rendering path");
					assertEquals(DepthTest.DISABLE, node.getDepthTest());
					assertEquals(CullFace.NONE, ((MeshView) node).getCullFace());
					assertEquals(1, node.getOpacity(),
							"Keep transparency in the texture/material, avoiding 2D compositing");
				}
				assertSame(rotation.getImageSet(), rotation.handle.getParent());
				assertSame(rotation.getImageSet(), rotation.controlCircle.getParent());
				assertSame(rotation.getImageSet(), rotation.arc.getParent());
			}
			return null;
		});
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
