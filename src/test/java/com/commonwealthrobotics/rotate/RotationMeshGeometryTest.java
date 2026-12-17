package com.commonwealthrobotics.rotate;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import javafx.scene.image.WritableImage;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.TriangleMesh;

class RotationMeshGeometryTest {
	@Test
	void imageQuadRetainsLocalCoordinatesAndTextureAlpha() {
		RotationImageMesh image = new RotationImageMesh(0.5);
		WritableImage pixels = new WritableImage(2, 1);
		pixels.getPixelWriter().setArgb(0, 0, 0xffff8000);
		pixels.getPixelWriter().setArgb(1, 0, 0x004080ff);
		image.setImage(pixels);
		image.setFitWidth(100);
		image.setFitHeight(60);
		TriangleMesh mesh = (TriangleMesh) image.getSurface().getMesh();
		assertArrayEquals(new float[]{0, 0, 0, 100, 0, 0, 100, 60, 0, 0, 60, 0}, mesh.getPoints().toArray(null));
		PhongMaterial material = (PhongMaterial) image.getSurface().getMaterial();
		assertEquals(128, material.getDiffuseMap().getPixelReader().getArgb(0, 0) >>> 24);
		assertEquals(0, material.getDiffuseMap().getPixelReader().getArgb(1, 0) >>> 24);
		assertEquals(255, pixels.getPixelReader().getArgb(0, 0) >>> 24);
		assertEquals(1, image.getOpacity());
		assertTrue(image.getPickTarget().contains(25, 30));
		assertFalse(image.getPickTarget().contains(75, 30));
		assertEquals(0, image.getPickTarget().getOpacity());
		assertTrue(image.getSurface().isMouseTransparent());
		assertFalse(image.isPickOnBounds());
	}

	@Test
	void sweepSupportsBothDirectionsAndClearsAtZero() {
		RotationSweepMesh sweep = new RotationSweepMesh();
		sweep.setRadiusX(20);
		sweep.setRadiusY(10);
		sweep.setStartAngle(30);
		TriangleMesh mesh = (TriangleMesh) sweep.getMesh();
		for (double angle : new double[]{90, -90, 180, -180, 22.5, -0.5, 0}) {
			sweep.setLength(angle);
			int segments = (int) Math.ceil(Math.abs(angle));
			assertEquals(segments * 6, mesh.getFaces().size());
			if (angle == 0) {
				assertEquals(0, mesh.getPoints().size());
				continue;
			}
			int last = mesh.getPoints().size() - 3;
			assertEquals(20 * Math.cos(Math.toRadians(30 + angle)), mesh.getPoints().get(last), 1e-5);
			assertEquals(-10 * Math.sin(Math.toRadians(30 + angle)), mesh.getPoints().get(last + 1), 1e-5);
		}
	}
}
