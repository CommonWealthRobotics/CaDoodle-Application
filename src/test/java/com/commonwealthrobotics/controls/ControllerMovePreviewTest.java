package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Transform;
import javafx.scene.transform.Translate;

class ControllerMovePreviewTest {
	@Test
	void controllerTranslationIsWorldSpaceUnderRotatedTranslatedRoot() {
		Group mesh = new Group();
		Transform root = new Translate(30, 40, 50).createConcatenation(new Rotate(90, Rotate.Z_AXIS));
		mesh.getTransforms().add(root);
		Affine selection = new Affine();
		ControllerMovePreview.attach(mesh, new Affine(), selection, true);
		Point3D before = mesh.localToParent(2, 3, 4);
		selection.setTx(10);
		selection.setTy(20);
		selection.setTz(30);
		assertPoint(before.add(10, 20, 30), mesh.localToParent(2, 3, 4));
		assertEquals(root, mesh.getTransforms().get(2));
	}

	@Test
	void controllerRotationAndTranslationAlsoApplyOutsideNestedEdgeRoot() {
		Group edge = new Group();
		Group edges = new Group(edge);
		Transform root = new Translate(30, 40, 50).createConcatenation(new Rotate(90, Rotate.Y_AXIS));
		Transform rotation = new Rotate(35, 4, 5, 6, Rotate.Z_AXIS);
		Transform selection = new Translate(10, 20, 30);
		edge.getTransforms().add(root);
		ControllerMovePreview.attach(edges, rotation, selection, true);
		Point3D point = new Point3D(2, 3, 4);
		assertPoint(rotation.transform(selection.transform(root.transform(point))),
				edges.localToParent(edge.localToParent(point)));
	}

	@Test
	void ordinaryModeKeepsExistingLocalPreviewOrder() {
		Group mesh = new Group();
		Transform root = new Rotate(90, Rotate.Z_AXIS);
		Transform rotation = new Rotate(35, Rotate.Y_AXIS);
		Transform selection = new Translate(10, 20, 30);
		mesh.getTransforms().add(root);
		ControllerMovePreview.attach(mesh, rotation, selection, false);
		Point3D point = new Point3D(2, 3, 4);
		assertPoint(root.transform(rotation.transform(selection.transform(point))), mesh.localToParent(point));
	}

	@Test
	void detachingPreviewRestoresRootAndAllowsOrdinaryMode() {
		Group mesh = new Group();
		Transform root = new Rotate(90, Rotate.Z_AXIS);
		Transform rotation = new Affine();
		Transform selection = new Translate(10, 0, 0);
		mesh.getTransforms().add(root);
		ControllerMovePreview.attach(mesh, rotation, selection, true);
		assertPoint(new Point3D(10, 0, 0), mesh.localToParent(Point3D.ZERO));
		mesh.getTransforms().removeAll(rotation, selection);
		assertEquals(1, mesh.getTransforms().size());
		assertPoint(root.transform(2, 3, 4), mesh.localToParent(2, 3, 4));
		ControllerMovePreview.attach(mesh, rotation, selection, false);
		assertPoint(new Point3D(0, 10, 0), mesh.localToParent(Point3D.ZERO));
	}

	private static void assertPoint(Point3D expected, Point3D actual) {
		assertEquals(expected.getX(), actual.getX(), 1e-9);
		assertEquals(expected.getY(), actual.getY(), 1e-9);
		assertEquals(expected.getZ(), actual.getZ(), 1e-9);
	}
}
