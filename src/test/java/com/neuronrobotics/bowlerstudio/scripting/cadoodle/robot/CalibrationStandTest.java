package com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleJsonOperationAdapterFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Cylinder;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.application.Platform;
import javafx.scene.transform.Affine;

class CalibrationStandTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void toolkit() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void cubeUsesAllWorldPartsAndFaceNormalsPointOutward() {
		CSG cube = CalibrationStandGeometry
				.base(Arrays.asList(new Cube(20).toCSG().movex(-50), new Cube(10).toCSG().movex(20).movez(-30)));
		assertEquals(20, cube.getMaxZ() - cube.getMinZ(), 1e-8);
		assertEquals(0, cube.getMinZ(), 1e-8);
		assertEquals(-17.5, (cube.getMinX() + cube.getMaxX()) / 2, 1e-8);
		for (Vector3d target : Arrays.asList(new Vector3d(200, 0, 0), new Vector3d(-200, 0, 0), new Vector3d(0, 200, 0),
				new Vector3d(0, -200, 0), new Vector3d(0, 0, 200), new Vector3d(0, 0, -200))) {
			Transform plane = TransformFactory.nrToCSG(CalibrationStandGeometry.closestFace(cube, target));
			Vector3d center = new Vector3d(0, 0, 0).transformed(plane);
			Vector3d normal = new Vector3d(0, 0, 1).transformed(plane).minus(center);
			assertTrue(normal.dot(target.minus(center)) > 0);
		}
		assertThrows(IllegalArgumentException.class, () -> CalibrationStandGeometry.base(Collections.emptyList()));
	}

	@Test
	void paraboloidHasTruncatedTipAndExactDepthAndPadEnclosesFiducials() {
		CSG pin = new Cylinder(3.2, 3.2, 15.2, 32).toCSG().movez(-7.6);
		CSG cone = CalibrationStandGeometry.cone(pin);
		assertEquals(11, cone.getMaxX() - cone.getMinX(), 1e-6);
		assertEquals(0, cone.getMinZ(), 1e-6);
		assertEquals(8, cone.getMaxZ(), 1e-6);
		Transform back = TransformFactory.nrToCSG(CalibrationStandGeometry.coneBack(new TransformNR()));
		assertVector(new Vector3d(0, 0, -8), new Vector3d(0, 0, 0).transformed(back));
		assertVector(new Vector3d(0, 0, -9), new Vector3d(0, 0, 1).transformed(back));
		assertEquals(8, cone.getMaxZ() - cone.getMinZ(), 1e-6);
		assertTrue(volume(cone.difference(pin)) < volume(cone));
		CSG hole = RobotFiducialGeometry.capture(Arrays.asList(pin, pin.movex(8), pin.movey(8))).createHole("marker",
				"robot");
		CSG pad = CalibrationStandGeometry.pad(hole);
		assertEquals(-4, pad.getMinX(), 1e-6);
		assertEquals(12, pad.getMaxX(), 1e-6);
		assertEquals(0, pad.getMinZ(), 1e-6);
		assertEquals(8, pad.getMaxZ(), 1e-6);
		assertTrue(volume(pad.difference(hole)) < volume(pad));
	}

	@Test
	void generationPreservesInputsNamesIndependentCurvesAndEditsAfterRobotChanges() throws Exception {
		Fixture f = new Fixture(directory.resolve("project.doodle").toFile());
		List<CSG> result = f.operation.process(f.input);
		assertEquals(7, result.size());
		assertNoPhysics(f.operation, result);
		assertFalse(f.input.get(0).getStorage().contains("no-physics"));
		assertSame(f.input.get(0), result.get(0));
		assertSame(f.input.get(1), result.get(1));
		assertEquals(5, f.operation.getNamesAddedInThisOperation().size());
		for (int sequence = 1; sequence <= 4; sequence++)
			assertTrue(f.operation.getNamesAddedInThisOperation().contains(f.operation.getName() + "_" + sequence));
		assertEquals(2, f.operation.getLofts().size());
		BezierLoftOperation baseCurve = f.operation.getLofts().get(0);
		BezierLoftOperation limbCurve = f.operation.getLofts().get(1);
		assertNotEquals(baseCurve.getFile(), limbCurve.getFile());
		TransformNR padContact = baseCurve.getContact2();
		assertVector(baseCurve.getEditor().get().getEndPoint(),
				new Vector3d(padContact.getX(), padContact.getY(), padContact.getZ()));
		CSG displayedHole = f.input.get(1)
				.transformed(TransformFactory.nrToCSG(RobotBodyTransforms.worldFromLocal(f.file, f.input.get(1))));
		for (CSG shape : result)
			if (baseCurve.getNamesAddedInThisOperation().contains(shape.getName())) {
				assertEquals(0, volume(shape.intersect(displayedHole)), 1e-4);
				assertTrue(shape.getParameters(f.file.getCsgDBinstance()).contains(baseCurve.slices().getName()));
			}
		BezierEditor editor = limbCurve.getEditor().get();
		double distance = editor.getEndPoint().minus(editor.getStartPoint()).magnitude();
		assertEquals(distance, editor.getControlOne().minus(editor.getStartPoint()).magnitude(), 1e-5);
		assertEquals(distance, editor.getControlTwo().minus(editor.getEndPoint()).magnitude(), 1e-5);
		Vector3d firstOffset = editor.getControlOne().minus(editor.getStartPoint()).plus(new Vector3d(1, 0, 0));
		Vector3d secondOffset = editor.getControlTwo().minus(editor.getEndPoint()).plus(new Vector3d(1, 0, 0));
		limbCurve.commitControlPoints(editor.getStartPoint().plus(firstOffset),
				editor.getEndPoint().plus(secondOffset));
		Vector3d untouched = baseCurve.getEditor().get().getControlOne().clone();
		List<String> names = f.operation.getNamesAddedInThisOperation();
		when(f.limb.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR(20, 0, 80));
		f.operation.process(f.input);
		assertSame(limbCurve, f.operation.getLofts().get(1));
		assertEquals(names, f.operation.getNamesAddedInThisOperation());
		assertVector(firstOffset, editor.getControlOne().minus(editor.getStartPoint()));
		assertVector(secondOffset, editor.getControlTwo().minus(editor.getEndPoint()));
		assertVector(untouched, baseCurve.getEditor().get().getControlOne());
		Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation()
				.registerTypeAdapterFactory(new CaDoodleJsonOperationAdapterFactory()).create();
		CalibrationStand restored = (CalibrationStand) gson.fromJson(gson.toJson(f.operation, CaDoodleOperation.class),
				CaDoodleOperation.class);
		restored.setCaDoodleFile(f.file);
		assertNoPhysics(restored, restored.process(f.input));
		assertEquals(names, restored.getNamesAddedInThisOperation());
		BezierEditor reopened = restored.getLofts().get(1).getEditor().get();
		assertVector(firstOffset, reopened.getControlOne().minus(reopened.getStartPoint()));
		assertVector(secondOffset, reopened.getControlTwo().minus(reopened.getEndPoint()));
	}

	@Test
	void addingALimbAfterLoadingWithoutASequenceCounterDoesNotReuseOutputNames() throws Exception {
		Fixture f = new Fixture(directory.resolve("sequence.doodle").toFile());
		f.operation.process(f.input);
		Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation()
				.registerTypeAdapterFactory(new CaDoodleJsonOperationAdapterFactory()).create();
		com.google.gson.JsonObject document = gson.toJsonTree(f.operation, CaDoodleOperation.class).getAsJsonObject();
		document.getAsJsonObject("data").remove("nextOutputSequence");
		CalibrationStand restored = (CalibrationStand) gson.fromJson(document, CaDoodleOperation.class);
		restored.setCaDoodleFile(f.file);
		DHParameterKinematics added = mock(DHParameterKinematics.class);
		when(added.getScriptingName()).thenReturn("leg-2");
		when(added.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR(-20, 0, 80));
		when(f.file.getRobots().get("robot").getMobileBase().getAllDHChains())
				.thenReturn(new ArrayList<>(Arrays.asList(f.limb, added)));
		List<CSG> result = restored.process(f.input);
		assertTrue(restored.getConnectionFailures().isEmpty(), restored.getConnectionFailures().toString());
		assertEquals(9, result.size());
		assertEquals(7, restored.getNamesAddedInThisOperation().size());
		assertTrue(restored.getNamesAddedInThisOperation().contains(restored.getName() + "_5"));
		assertTrue(restored.getNamesAddedInThisOperation().contains(restored.getName() + "_6"));
	}

	@Test
	void limbSupportUsesTheRegisteredPinInsteadOfTheBareKinematicEndpoint() {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration link = new com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration();
		TransformNR tip = down(20, 30, 80);
		TransformNR pinPose = TransformFactory.csgToNR(new Transform().translate(-10.7, 12.6, 0).rotX(-90));
		link.getVitamins().add(new com.neuronrobotics.sdk.addons.kinematics.VitaminLocation(false, "linkFiducialPin",
				"ElecFreakPin", "RoundRound", pinPose));
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getLinkConfiguration(0)).thenReturn(link);
		when(limb.getCurrentTaskSpaceTransform()).thenReturn(tip);
		CSG pin = new Cylinder(3.2, 3.2, 15.2, 24).toCSG();
		CalibrationStandPinPlacement placement = CalibrationStandPinPlacement.forLimb(limb, pin);
		Transform rawPose = TransformFactory.nrToCSG(tip.times(pinPose));
		Transform expected = TransformFactory.nrToCSG(tip.times(pinPose).times(new TransformNR(0, 0, 7.6)));
		Transform actual = TransformFactory.nrToCSG(placement.getCenterPose());
		for (Vector3d point : Arrays.asList(new Vector3d(0, 0, 0), new Vector3d(0, 0, 1))) {
			assertVector(point.transformed(expected), point.transformed(actual));
			assertVector(point.transformed(rawPose),
					point.transformed(TransformFactory.nrToCSG(placement.getRawPinPose())));
		}
		link.getVitamins().clear();
		link.setLinkFiducialTransform(new TransformNR(1, 2, 3));
		CalibrationStandPinPlacement fallbackPlacement = CalibrationStandPinPlacement.forLimb(limb, pin);
		Transform fallback = TransformFactory.nrToCSG(fallbackPlacement.getCenterPose());
		assertVector(new Vector3d(1, 2, 3).transformed(TransformFactory.nrToCSG(tip)),
				new Vector3d(0, 0, 0).transformed(fallback));
		assertVector(new Vector3d(0, 0, 0).transformed(fallback),
				new Vector3d(0, 0, 7.6).transformed(TransformFactory.nrToCSG(fallbackPlacement.getRawPinPose())));
	}

	@Test
	void coneTopMeetsPinCenterAndItsSocketCoversTheOuterHalf() throws Exception {
		Fixture f = new Fixture(directory.resolve("pin-placement.doodle").toFile());
		com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration link = new com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration();
		TransformNR pinPose = TransformFactory.csgToNR(new Transform().translate(-10.7, 12.6, 0).rotX(-90));
		link.getVitamins().add(new com.neuronrobotics.sdk.addons.kinematics.VitaminLocation(false, "linkFiducialPin",
				"ElecFreakPin", "RoundRound", pinPose));
		when(f.limb.getNumberOfLinks()).thenReturn(1);
		when(f.limb.getLinkConfiguration(0)).thenReturn(link);
		when(f.limb.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR(40, 0, 60));
		List<CSG> result = f.operation.process(f.input);
		assertTrue(f.operation.getConnectionFailures().isEmpty(), f.operation.getConnectionFailures().toString());
		CSG cone = CaDoodleFile.getByName(result, f.operation.getName() + "_3");
		CSG rawPin = new Cylinder(3.2, 3.2, 15.2, 24).toCSG();
		TransformNR rawPose = new TransformNR(40, 0, 60).times(pinPose);
		TransformNR centerPose = rawPose.times(new TransformNR(0, 0, 7.6));
		CSG pinWorld = rawPin.transformed(TransformFactory.nrToCSG(rawPose));
		CSG blank = CalibrationStandGeometry.cone(rawPin).toZMax().transformed(TransformFactory.nrToCSG(centerPose));
		assertEquals(volume(pinWorld) / 2, volume(blank) - volume(cone), 1e-3);
		assertEquals(0, volume(cone.intersect(pinWorld)), 1e-5);
		assertEquals(5, cone.getMinY(), 1e-5);
		assertEquals(13, cone.getMaxY(), 1e-5);
		Transform back = TransformFactory.nrToCSG(f.operation.getLofts().get(1).getContact2());
		assertVector(new Vector3d(29.3, 13, 60), new Vector3d(0, 0, 0).transformed(back));
		assertVector(new Vector3d(29.3, 14, 60), new Vector3d(0, 0, 1).transformed(back));
	}

	@Test
	void coneTopStaysAtTheFiducialInTranslatedAndRotatedFrames() throws Exception {
		Fixture f = new Fixture(directory.resolve("top-anchor.doodle").toFile());
		List<TransformNR> poses = Arrays.asList(new TransformNR(40, 5, 70),
				TransformFactory.csgToNR(new Transform().translate(45, -23, 90).rotX(31).rotY(-47).rotZ(19)));
		for (TransformNR fiducial : poses) {
			when(f.limb.getCurrentTaskSpaceTransform()).thenReturn(fiducial);
			List<CSG> result = f.operation.process(f.input);
			assertTrue(f.operation.getConnectionFailures().isEmpty(), f.operation.getConnectionFailures().toString());
			CSG cone = CaDoodleFile.getByName(result, f.operation.getName() + "_3")
					.transformed(TransformFactory.nrToCSG(fiducial.inverse()));
			assertEquals(0, cone.getMaxZ(), 1e-5);
			assertEquals(-8, cone.getMinZ(), 1e-5);
			assertEquals(11, cone.getTotalX(), 1e-5);
			assertEquals(11, cone.getTotalY(), 1e-5);
			Transform back = TransformFactory
					.nrToCSG(fiducial.inverse().times(f.operation.getLofts().get(1).getContact2()));
			assertVector(new Vector3d(0, 0, -8), new Vector3d(0, 0, 0).transformed(back));
			assertVector(new Vector3d(0, 0, -9), new Vector3d(0, 0, 1).transformed(back));
		}
	}

	@Test
	void recordedCurvePreservesOffsetsWhenBaseAndPadDimensionsChange() throws Exception {
		Fixture f = new Fixture(directory.resolve("recorded-overlap.doodle").toFile());
		MobileBase base = f.file.getRobots().get("robot").getMobileBase();
		when(base.getAllDHChains()).thenReturn(new ArrayList<>());
		TransformNR root = TransformFactory.csgToNR(new Transform().translate(-46, -34, 131).rotX(-90));
		when(base.getRobotToFiducialTransform()).thenReturn(root);
		CSG body = new Cube(80, 60, 10).toCSG().movex(-33.81893906995889).movey(-2.85692663800841)
				.movez(3.916437218481544).setName("body").setMobileBaseName("robot");
		CSG pin = new Cylinder(3.2, 3.2, 15.2, 24).toCSG().movez(-7.6);
		CSG localMarker = RobotFiducialGeometry.capture(Arrays.asList(pin, pin.movex(8), pin.movey(8)))
				.createHole("marker", "robot");
		CSG marker = localMarker.transformed(TransformFactory.nrToCSG(root)).syncProperties(f.file.getCsgDBinstance(),
				localMarker);
		BezierEditor recorded = new BezierEditor(directory.resolve(f.operation.getName() + "_2.bez").toFile(), 12);
		recorded.setStart(new Vector3d(-33.81893906995889, -2.85692663800841, 28.916437218481544));
		recorded.setEnd(new Vector3d(-42, -39, 135));
		recorded.setCP1(new Vector3d(-33.81893906995889, -2.85692663800841, 141.28624545188433));
		recorded.setCP2(new Vector3d(-42, -151.36980823340278, 135));
		recorded.awaitSaves();
		List<CSG> result = f.operation.process(Arrays.asList(body, marker));
		assertTrue(f.operation.getConnectionFailures().isEmpty(), f.operation.getConnectionFailures().toString());
		assertEquals(5, result.size());
		BezierEditor curve = f.operation.getLofts().get(0).getEditor().get();
		assertVector(new Vector3d(-33.81893906995889, -2.85692663800841, 20), curve.getStartPoint());
		assertVector(new Vector3d(-42, -42, 135), curve.getEndPoint());
		assertVector(new Vector3d(0, 0, 112.36980823340278), curve.getControlOne().minus(curve.getStartPoint()));
		assertVector(new Vector3d(0, -112.36980823340278, 0), curve.getControlTwo().minus(curve.getEndPoint()));
	}

	@Test
	void failedConnectionKeepsAllSupportsAndOtherConnections() throws Exception {
		Fixture f = new Fixture(directory.resolve("partial.doodle").toFile());
		BezierLoftOperation failure = new BezierLoftOperation("failed-connection") {
			@Override
			public List<CSG> process(List<CSG> input) {
				throw new IllegalArgumentException("Injected connection failure");
			}
		};
		java.lang.reflect.Field connections = CalibrationStand.class.getDeclaredField("connections");
		connections.setAccessible(true);
		@SuppressWarnings("unchecked")
		java.util.Map<String, BezierLoftOperation> curves = (java.util.Map<String, BezierLoftOperation>) connections
				.get(f.operation);
		curves.put("base", failure);
		List<CSG> result = f.operation.process(f.input);
		assertEquals(6, result.size());
		assertNoPhysics(f.operation, result);
		assertEquals(Collections.singleton("base"), f.operation.getConnectionFailures().keySet());
		assertTrue(f.operation.getConnectionFailures().get("base").contains("Injected connection failure"));
		assertEquals(4, f.operation.getNamesAddedInThisOperation().size());
		assertNotNull(CaDoodleFile.getByName(result, f.operation.getName()));
		assertNotNull(CaDoodleFile.getByName(result, f.operation.getName() + "_1"));
		assertNotNull(CaDoodleFile.getByName(result, f.operation.getName() + "_2"));
	}

	@Test
	void worldBoundsExcludeOtherRobotsAndIncludeTransformedRobotParts() throws Exception {
		Fixture f = new Fixture(directory.resolve("world.doodle").toFile());
		when(f.file.getRobots().get("robot").getMobileBase().getAllDHChains()).thenReturn(new ArrayList<>());
		Affine moved = new Affine();
		TransformFactory.nrToAffine(new TransformNR(10, 20, -40), moved);
		f.input.get(0).setManipulator(moved);
		List<CSG> input = new ArrayList<>(f.input);
		CSG other = new Cube(100).toCSG().movez(-1000).setName("other").setMobileBaseName("another-robot");
		input.add(other);
		List<CSG> result = f.operation.process(input);
		CSG cube = CaDoodleFile.getByName(result, f.operation.getName());
		assertEquals(0, cube.getMinZ(), 1e-6);
		assertEquals(20, cube.getMaxZ(), 1e-6);
		assertEquals(10, (cube.getMinX() + cube.getMaxX()) / 2, 1e-6);
		assertEquals(20, (cube.getMinY() + cube.getMaxY()) / 2, 1e-6);
		assertSame(other, result.get(2));
		assertEquals(1, f.operation.getLofts().size());
	}

	@Test
	void missingRobotOrMarkerDoesNotGenerateUnintendedObjects() throws Exception {
		Fixture f = new Fixture(directory.resolve("project.doodle").toFile());
		assertThrows(IllegalArgumentException.class,
				() -> f.operation.process(Collections.singletonList(f.input.get(0))));
		f.file.getRobots().clear();
		assertThrows(IllegalArgumentException.class, () -> f.operation.process(f.input));
	}

	private static void assertNoPhysics(CalibrationStand operation, List<CSG> result) {
		for (CSG part : result)
			if (operation.getNamesAddedInThisOperation().contains(part.getName())) {
				assertEquals(Boolean.TRUE, part.getStorage().getValue("no-physics").orElse(false));
			}
	}

	private static double volume(CSG solid) {
		double[] v = solid.getVertices();
		long[] t = solid.getTriangles();
		double sum = 0;
		for (int i = 0; i < t.length; i += 3) {
			int a = (int) t[i] * 3, b = (int) t[i + 1] * 3, c = (int) t[i + 2] * 3;
			sum += v[a] * (v[b + 1] * v[c + 2] - v[b + 2] * v[c + 1]) + v[a + 1] * (v[b + 2] * v[c] - v[b] * v[c + 2])
					+ v[a + 2] * (v[b] * v[c + 1] - v[b + 1] * v[c]);
		}
		return Math.abs(sum / 6);
	}

	private static TransformNR down(double x, double y, double z) {
		return TransformFactory.csgToNR(new Transform().translate(x, y, z).rotX(180));
	}

	private static void assertVector(Vector3d expected, Vector3d actual) {
		assertEquals(0, expected.minus(actual).magnitude(), 1e-5);
	}

	private static class Fixture {
		final CaDoodleFile file;
		final CalibrationStand operation = new CalibrationStand().setRobotName("robot");
		final DHParameterKinematics limb = mock(DHParameterKinematics.class);
		final List<CSG> input;

		Fixture(File target) throws Exception {
			file = new CaDoodleFile().setSelf(target);
			MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
			MobileBase base = mock(MobileBase.class);
			when(builder.getMobileBase()).thenReturn(base);
			when(base.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
			when(base.getRobotToFiducialTransform()).thenReturn(down(-20, 0, 65));
			when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
			when(limb.getScriptingName()).thenReturn("leg-1");
			when(limb.getCurrentTaskSpaceTransform()).thenReturn(new TransformNR(20, 0, 65));
			file.getRobots().put("robot", builder);
			CSG body = new Cube(80, 60, 10).toCSG().setName("body").setMobileBaseName("robot");
			CSG pin = new Cylinder(3.2, 3.2, 15.2, 24).toCSG().movez(-7.6);
			operation.capturePin(pin);
			CSG marker = RobotFiducialGeometry.capture(Arrays.asList(pin, pin.movex(8), pin.movey(8)))
					.createHole("marker", "robot");
			Affine pose = new Affine();
			TransformFactory.nrToAffine(down(-20, 0, 65), pose);
			marker.setManipulator(pose);
			input = Arrays.asList(body, marker);
			operation.setCaDoodleFile(file);
		}
	}
}
