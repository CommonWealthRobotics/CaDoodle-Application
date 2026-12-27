package com.neuronrobotics.bowlerstudio.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Vector3d;

class MeshMassPropertiesTest {
	private static final double PLA = 1240;

	@Test
	void cubeUsesEnclosedVolumeEvenWhenCachedVolumeIsStale() {
		CSG cube = new Cube(10).toCSG();
		cube.setVolume(0);
		MeshMassProperties properties = MeshMassProperties.of(cube, PLA);
		assertEquals(0.00124, properties.getMassKg(), 1e-15);
		assertCenter(properties, 0, 0, 0, 1e-12);
		double moment = properties.getMassKg() * 0.01 * 0.01 / 6;
		assertArrayEquals(new double[]{moment, moment, moment, 0, 0, 0}, properties.getInertiaKgMetersSquared(), 1e-20);
		cube.setVolume(1e30);
		assertEquivalent(properties, MeshMassProperties.of(cube, PLA), 1e-12);
	}

	@Test
	void asymmetricDisconnectedMeshMatchesAnalyticBoxesRatherThanItsBoundsOrHull() {
		CSG small = new Cube(10, 20, 30).toCSG().move(-40, 10, 5);
		CSG large = new Cube(20, 30, 40).toCSG().move(60, -20, 35);
		MeshMassProperties actual = MeshMassProperties.of(join(small, large), PLA);
		assertBoxes(actual, new double[][]{{10, 20, 30, -40, 10, 5, PLA}, {20, 30, 40, 60, -20, 35, PLA}});
		assertEquivalent(actual, MeshMassProperties
				.combine(Arrays.asList(MeshMassProperties.of(small, PLA), MeshMassProperties.of(large, PLA))), 1e-10);
	}

	@Test
	void offCenterCavitySubtractsVolumeAndMomentsAndGlobalWindingDoesNotMatter() {
		CSG outer = new Cube(40, 50, 60).toCSG();
		CSG inner = new Cube(10, 20, 30).toCSG().move(5, -7, 8);
		CSG hollow = join(outer, reverse(inner));
		MeshMassProperties actual = MeshMassProperties.of(hollow, PLA);
		assertBoxes(actual, new double[][]{{40, 50, 60, 0, 0, 0, PLA}, {10, 20, 30, 5, -7, 8, -PLA}});
		assertEquivalent(actual, MeshMassProperties.of(reverse(hollow), PLA), 1e-12);
	}

	@Test
	void concaveUnionHasTheMassOfItsNonoverlappingArms() {
		CSG horizontal = new Cube(40, 10, 10).toCSG();
		CSG vertical = new Cube(10, 20, 10).toCSG().move(-15, 15, 0);
		MeshMassProperties actual = MeshMassProperties.of(horizontal.union(vertical), PLA);
		assertBoxes(actual, new double[][]{{40, 10, 10, 0, 0, 0, PLA}, {10, 20, 10, -15, 15, 0, PLA}});
	}

	@Test
	void tetrahedronHasAnalyticCentroidAndFullInertiaIncludingAllOffDiagonals() {
		CSG tetrahedron = mesh(new double[]{0, 0, 0, 12, 0, 0, 0, 24, 0, 0, 0, 36},
				new long[]{0, 2, 1, 0, 1, 3, 0, 3, 2, 1, 2, 3});
		MeshMassProperties actual = MeshMassProperties.of(tetrahedron, PLA);
		double mass = 12 * 24 * 36 / 6.0 * PLA * 1e-9;
		assertEquals(mass, actual.getMassKg(), mass * 1e-12);
		assertCenter(actual, 3, 6, 9, 1e-12);
		double factor = mass * 1e-6 / 80;
		assertArrayEquals(
				new double[]{factor * 3 * (24 * 24 + 36 * 36), factor * 3 * (12 * 12 + 36 * 36),
						factor * 3 * (12 * 12 + 24 * 24), factor * 12 * 24, factor * 12 * 36, factor * 24 * 36},
				actual.getInertiaKgMetersSquared(), mass * 1e-15);
	}

	@Test
	void aggregationUsesDifferentDensitiesAndExplicitMassesWithParallelAxisSigns() {
		CSG light = new Cube(10, 20, 30).toCSG().move(-30, -20, 10);
		CSG heavy = new Cube(30, 40, 50).toCSG().move(70, 50, -60).setMassKG(2);
		MeshMassProperties first = MeshMassProperties.of(light, 500);
		MeshMassProperties second = MeshMassProperties.of(heavy, PLA);
		MeshMassProperties actual = MeshMassProperties.combine(Arrays.asList(first, second));
		assertBoxes(actual,
				new double[][]{{10, 20, 30, -30, -20, 10, 500}, {30, 40, 50, 70, 50, -60, 2 / (30 * 40 * 50 * 1e-9)}});
		assertEquivalent(actual, MeshMassProperties.combine(Arrays.asList(second, first)), 1e-10);
		assertEquivalent(second, MeshMassProperties.combine(Collections.singletonList(second)), 1e-12);
	}

	@Test
	void vitaminMassOverridesPlaButStaleCentroidDoesNotOverrideGeometry() {
		CSG vitamin = new Cube(10, 20, 30).toCSG().move(40, -50, 60).setMassKG(0.75);
		vitamin.getStorage().set("massCentroid", new eu.mihosoft.vrl.v3d.Transform().move(999, 999, 999));
		MeshMassProperties actual = MeshMassProperties.of(vitamin, PLA);
		assertEquals(0.75, actual.getMassKg(), 0);
		assertCenter(actual, 40, -50, 60, 1e-12);
		assertBoxes(actual, new double[][]{{10, 20, 30, 40, -50, 60, 0.75 / (6000 * 1e-9)}});
		assertEquivalent(actual, MeshMassProperties.of(vitamin, 10), 1e-12);
	}

	@Test
	void rotationTransformsTensorAndScalingChangesMassCubicallyAndInertiaQuintically() {
		CSG box = new Cube(10, 20, 30).toCSG();
		MeshMassProperties original = MeshMassProperties.of(box, PLA);
		MeshMassProperties rotated = MeshMassProperties.of(box.rotz(45), PLA);
		double[] i = original.getInertiaKgMetersSquared();
		// CSG's positive Z rotation is clockwise in XY
		assertArrayEquals(new double[]{(i[0] + i[1]) / 2, (i[0] + i[1]) / 2, i[2], (i[1] - i[0]) / 2, 0, 0},
				rotated.getInertiaKgMetersSquared(), 1e-18);
		MeshMassProperties scaled = MeshMassProperties.of(box.scale(2), PLA);
		assertEquals(original.getMassKg() * 8, scaled.getMassKg(), 1e-14);
		for (int k = 0; k < i.length; k++)
			assertEquals(i[k] * 32, scaled.getInertiaKgMetersSquared()[k], 1e-18);
	}

	@Test
	void veryLargeTranslationPreservesCentralMoments() {
		CSG source = join(new Cube(10, 20, 30).toCSG(), new Cube(20, 30, 40).toCSG().move(60, 70, -80));
		MeshMassProperties original = MeshMassProperties.of(source, PLA);
		CSG shifted = translateExactly(source, 1e12, -2e12, 3e12);
		MeshMassProperties translated = MeshMassProperties.of(shifted, PLA);
		assertEquals(original.getMassKg(), translated.getMassKg(), 1e-14);
		assertArrayEquals(original.getInertiaKgMetersSquared(), translated.getInertiaKgMetersSquared(), 1e-17);
		Vector3d c = original.getCenterMillimeters();
		assertCenter(translated, c.x + 1e12, c.y - 2e12, c.z + 3e12, 0.001);
	}

	@Test
	void smallButRepresentableVolumeIsNotClamped() {
		CSG cube = new Cube(1).toCSG();
		double[] vertices = cube.getVertices().clone();
		for (int k = 0; k < vertices.length; k++)
			vertices[k] *= 1e-6;
		MeshMassProperties actual = MeshMassProperties.of(mesh(vertices, cube.getTriangles()), PLA);
		assertEquals(PLA * 1e-27, actual.getMassKg(), PLA * 1e-39);
		assertEquals(actual.getMassKg() * 1e-18 / 6, actual.getInertiaKgMetersSquared()[0], 1e-55);
	}

	@Test
	void returnedDataCannotMutateProperties() {
		MeshMassProperties actual = MeshMassProperties.of(new Cube(10).toCSG(), PLA);
		double inertia = actual.getInertiaKgMetersSquared()[0];
		actual.getCenterMillimeters().x = 100;
		actual.getInertiaKgMetersSquared()[0] = 100;
		assertCenter(actual, 0, 0, 0, 1e-12);
		assertEquals(inertia, actual.getInertiaKgMetersSquared()[0], 0);
	}

	@Test
	void invalidMeshesDensitiesMassesAndAggregationsFailClearly() {
		assertInvalid(() -> MeshMassProperties.of(null, PLA));
		assertInvalid(() -> MeshMassProperties.of(new CSG(), PLA));
		CSG cube = new Cube(10).toCSG();
		for (double invalid : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
			assertInvalid(() -> MeshMassProperties.of(cube, invalid));
			assertInvalid(() -> MeshMassProperties.of(new Cube(10).toCSG().setMassKG(invalid), PLA));
		}
		CSG badMetadata = new Cube(10).toCSG();
		badMetadata.getStorage().set("massKg", "heavy");
		assertInvalid(() -> MeshMassProperties.of(badMetadata, PLA));
		assertInvalid(
				() -> MeshMassProperties.of(mesh(new double[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, new long[]{0, 1, 2}), PLA));
		assertInvalid(() -> MeshMassProperties.of(mesh(new double[]{Double.NaN, 0, 0}, new long[]{0, 0, 0}), PLA));
		assertInvalid(() -> MeshMassProperties.of(mesh(new double[]{0, 0, 0}, new long[]{0, 1, 2}), PLA));
		assertInvalid(() -> MeshMassProperties.of(mesh(new double[]{0, 0}, new long[]{0, 0, 0}), PLA));
		assertInvalid(() -> MeshMassProperties.combine(Collections.emptyList()));
		assertInvalid(() -> MeshMassProperties.combine(null));
		assertInvalid(() -> MeshMassProperties.combine(Collections.singletonList(null)));
	}

	private static void assertInvalid(org.junit.jupiter.api.function.Executable operation) {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, operation);
		assertFalse(error.getMessage().isEmpty());
	}

	private static CSG mesh(double[] vertices, long[] triangles) {
		CSG result = new CSG();
		result.setVertices(vertices.clone());
		result.setTriangles(triangles.clone());
		return result;
	}

	private static CSG reverse(CSG source) {
		long[] indices = source.getTriangles().clone();
		for (int t = 0; t < indices.length; t += 3) {
			long first = indices[t];
			indices[t] = indices[t + 1];
			indices[t + 1] = first;
		}
		return mesh(source.getVertices(), indices);
	}

	private static CSG join(CSG first, CSG second) {
		double[] vertices = Arrays.copyOf(first.getVertices(),
				first.getVertices().length + second.getVertices().length);
		System.arraycopy(second.getVertices(), 0, vertices, first.getVertices().length, second.getVertices().length);
		long[] triangles = Arrays.copyOf(first.getTriangles(),
				first.getTriangles().length + second.getTriangles().length);
		for (int k = 0; k < second.getTriangles().length; k++)
			triangles[first.getTriangles().length + k] = second.getTriangles()[k] + first.getVertCount();
		return mesh(vertices, triangles);
	}

	private static CSG translateExactly(CSG source, double x, double y, double z) {
		double[] vertices = source.getVertices().clone();
		for (int k = 0; k < vertices.length; k += 3) {
			vertices[k] += x;
			vertices[k + 1] += y;
			vertices[k + 2] += z;
		}
		return mesh(vertices, source.getTriangles());
	}

	private static void assertCenter(MeshMassProperties properties, double x, double y, double z, double tolerance) {
		Vector3d center = properties.getCenterMillimeters();
		assertEquals(x, center.x, tolerance);
		assertEquals(y, center.y, tolerance);
		assertEquals(z, center.z, tolerance);
	}

	private static void assertEquivalent(MeshMassProperties expected, MeshMassProperties actual, double tolerance) {
		assertEquals(expected.getMassKg(), actual.getMassKg(), tolerance);
		Vector3d center = expected.getCenterMillimeters();
		assertCenter(actual, center.x, center.y, center.z, tolerance);
		assertArrayEquals(expected.getInertiaKgMetersSquared(), actual.getInertiaKgMetersSquared(), tolerance * 1e-6);
	}

	// Rows contain dimensions, center and signed density; negative density models a cavity.
	private static void assertBoxes(MeshMassProperties actual, double[][] boxes) {
		double mass = 0;
		double[] center = new double[3];
		for (double[] box : boxes) {
			double m = box[0] * box[1] * box[2] * box[6] * 1e-9;
			mass += m;
			for (int k = 0; k < 3; k++)
				center[k] += m * box[k + 3];
		}
		for (int k = 0; k < 3; k++)
			center[k] /= mass;
		double[] inertia = new double[6];
		for (double[] box : boxes) {
			double m = box[0] * box[1] * box[2] * box[6] * 1e-9;
			double x = (box[3] - center[0]) * 1e-3;
			double y = (box[4] - center[1]) * 1e-3;
			double z = (box[5] - center[2]) * 1e-3;
			inertia[0] += m * ((box[1] * box[1] + box[2] * box[2]) * 1e-6 / 12 + y * y + z * z);
			inertia[1] += m * ((box[0] * box[0] + box[2] * box[2]) * 1e-6 / 12 + x * x + z * z);
			inertia[2] += m * ((box[0] * box[0] + box[1] * box[1]) * 1e-6 / 12 + x * x + y * y);
			inertia[3] -= m * x * y;
			inertia[4] -= m * x * z;
			inertia[5] -= m * y * z;
		}
		assertEquals(mass, actual.getMassKg(), Math.abs(mass) * 1e-12);
		assertCenter(actual, center[0], center[1], center[2], 1e-10);
		assertArrayEquals(inertia, actual.getInertiaKgMetersSquared(), Math.abs(mass) * 1e-14);
	}
}
