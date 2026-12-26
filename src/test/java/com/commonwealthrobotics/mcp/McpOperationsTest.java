package com.commonwealthrobotics.mcp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.*;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.paint.Color;

class McpOperationsTest {
	private static Map<String, Object> params(Object... entries) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (int i = 0; i < entries.length; i += 2)
			result.put((String) entries[i], entries[i + 1]);
		return result;
	}

	private static CaDoodleOperation create(String type, Map<String, Object> params) {
		return McpOperations.create(type, params, null, new TransformNR());
	}

	@org.junit.jupiter.api.io.TempDir
	java.nio.file.Path directory;

	@Test
	void importsSourceAlreadyInsideProjectUsingOperationOwnedFilename() throws Exception {
		CaDoodleFile project = new CaDoodleFile();
		project.setSelf(java.nio.file.Files.createFile(directory.resolve("project.doodle")).toFile());
		java.nio.file.Path source = directory.resolve("part.groovy");
		java.nio.file.Files.write(source, "return []".getBytes(java.nio.charset.StandardCharsets.UTF_8));
		AddFromFile operation = (AddFromFile) McpOperations.create("AddFromFile", params("path", source.toString()),
				project, new TransformNR());
		assertNotEquals(source.toFile(), operation.getFile());
		assertTrue(operation.getFile().getName().contains(operation.getName()));
		assertArrayEquals(java.nio.file.Files.readAllBytes(source),
				java.nio.file.Files.readAllBytes(operation.getFile().toPath()));
	}

	@Test
	void importsBareRelativeFilename() throws Exception {
		CaDoodleFile project = new CaDoodleFile();
		project.setSelf(java.nio.file.Files.createFile(directory.resolve("project.doodle")).toFile());
		java.nio.file.Path source = java.nio.file.Files.createTempFile(java.nio.file.Paths.get("."), "mcp-import-test-",
				".groovy");
		try {
			java.nio.file.Files.write(source, "return []".getBytes(java.nio.charset.StandardCharsets.UTF_8));
			AddFromFile operation = (AddFromFile) McpOperations.create("AddFromFile",
					params("path", source.getFileName().toString()), project, new TransformNR());
			assertEquals(directory.toRealPath(), operation.getFile().toPath().getParent().toRealPath());
			assertArrayEquals(java.nio.file.Files.readAllBytes(source),
					java.nio.file.Files.readAllBytes(operation.getFile().toPath()));
		} finally {
			java.nio.file.Files.delete(source);
		}
	}

	@Test
	void exposesAllUiModelingOperationsAndSchemas() {
		List<String> types = McpOperations.getTypes();
		assertTrue(types.containsAll(Arrays.asList("BreakUp", "Simplify", "Xor", "ConvertToBlender", "ConvertToFreeCAD",
				"ConvertToOpenSCAD", "ConvertToBowlerScript", "SetUserDefinedName", "BezierLoft", "AddFromScript",
				"AddFromFile", "Sweep")));
		assertEquals(types.size(), McpOperations.getDescriptions().size());
		for (Map<String, Object> description : McpOperations.getDescriptions()) {
			Map<?, ?> schema = (Map<?, ?>) description.get("inputSchema");
			assertEquals(false, schema.get("additionalProperties"));
			assertTrue(schema.get("properties") instanceof Map);
		}
	}

	@Test
	void constructsEverySelectionOperationWithoutProcessingGeometry() {
		for (String type : Arrays.asList("Align", "Delete", "ExtrudeSurface", "Fillet", "Group", "Hide",
				"LinearDistribution", "Lock", "Mirror", "Paste", "RadialDistribution", "Resize", "SetMaterial", "Show",
				"ToHole", "ToSolid", "UnGroup", "UnLock", "WireMeshView", "BreakUp", "Simplify", "Xor",
				"ConvertToBlender", "ConvertToFreeCAD", "ConvertToOpenSCAD", "ConvertToBowlerScript")) {
			assertNotNull(create(type, params("names", Arrays.asList("one", "two"))), type);
		}
	}

	@Test
	void configuresActualUiColorAndMeshFlags() {
		ToSolid solid = (ToSolid) create("ToSolid", params("names", "part", "color", "#123456"));
		assertEquals(Color.web("#123456"), solid.getColor());
		assertEquals(Collections.singletonList("part"), solid.getNamesAddedInThisOperation());
		assertFalse(((WireMeshView) create("WireMeshView", params("toMesh", false))).isToMesh());
		assertTrue(((WireMeshView) create("WireMeshView", params("toMesh", true))).isToMesh());
	}

	@Test
	void extrudeWorkplaneMapsToSlicePlaneAndKeepsLegacyTargetAlias() {
		ExtrudeSurface operation = (ExtrudeSurface) create("ExtrudeSurface",
				params("toFillet", Arrays.asList("part"), "workplane", params("translateZ", 42), "sweep", true, "defz",
						3, "defrad", 5, "defstep", 32, "defangle", 180, "defSpiral", 2));
		assertEquals(42, operation.getSlicePlane().getZ(), 0.0001);
		assertEquals(Collections.singleton("part"), operation.getToExtrude());
		assertEquals(3, operation.getDefz(), 0.0001);
		assertEquals(5, operation.getDefrad(), 0.0001);
		assertEquals(32, operation.getDefstep(), 0.0001);
		assertEquals(180, operation.getDefangle(), 0.0001);
		assertEquals(2, operation.getDefSpiral(), 0.0001);
	}

	@Test
	void filletUsesTargetsAndWorkplaneAndRejectsInventedSetters() {
		FilletChamfer fillet = (FilletChamfer) create("Fillet", params("names", "part", "workplane", params("z", 9)));
		assertEquals(Collections.singleton("part"), fillet.getToFillet());
		assertEquals(9, fillet.getWorkplane().getZ(), 0.0001);
		assertThrows(IllegalArgumentException.class, () -> create("Fillet", params("radius", 2)));
	}

	@Test
	void simplifyExposesKernelSettingsWithoutDatabaseOrScene() {
		Simplify simplify = (Simplify) create("Simplify",
				params("simplify", 0.2, "calculateNormals", 2, "smoothByNormals", 1, "smoothOut", 30, "smoothness", 0.5,
						"refine", 2, "refineToLength", 3, "refineToTolerance", 0.1, "normalAngle", 45));
		assertEquals(0.2, simplify.getSimplify(), 0.0001);
		assertEquals(2, simplify.getCalculateNormals());
		assertEquals(1, simplify.getSmoothByNormals());
		assertEquals(30, simplify.getSmoothOut(), 0.0001);
		assertEquals(0.5, simplify.getSmoothness(), 0.0001);
		assertEquals(2, simplify.getRefine());
		assertEquals(3, simplify.getRefineToLength(), 0.0001);
		assertEquals(0.1, simplify.getRefineToTolerance(), 0.0001);
		assertEquals(45, simplify.getNormalAngle(), 0.0001);
	}

	@Test
	void namesAndBezierContactsUseTypedKernelOperations() {
		SetUserDefinedName rename = (SetUserDefinedName) create("SetUserDefinedName",
				params("target", "part", "newUserDefinedName", "Label"));
		assertEquals("part", rename.getTarget());
		assertEquals("Label", rename.getNewUserDefinedName());
		BezierLoftOperation loft = (BezierLoftOperation) create("BezierLoft",
				params("object1", "first", "object2", "second", "contact1", params("z", 1), "contact2", params("z", 20),
						"sectionCount", 12, "handleExtensionPolicy", "DISABLED"));
		assertEquals("first", loft.getObject1());
		assertEquals("second", loft.getObject2());
		assertEquals(1, loft.getContact1().getZ(), 0.0001);
		assertEquals(20, loft.getContact2().getZ(), 0.0001);
		assertEquals(BezierLoftOperation.HandleExtensionPolicy.DISABLED, loft.getHandleExtensionPolicy());
	}

	@Test
	void moveDropUsesProjectNamesAndDoesNotSetAnIdentityLocation() {
		CaDoodleFile project = mock(CaDoodleFile.class);
		CSG shape = mock(CSG.class);
		when(shape.getName()).thenReturn("part");
		when(project.getCurrentState()).thenReturn(Collections.singletonList(shape));
		MoveCenter drop = (MoveCenter) McpOperations.create("MoveCenter", params("names", "part", "drop", true),
				project, new TransformNR(0, 0, 10));
		assertTrue(drop.isDropMode());
		assertNull(drop.getLocation());
		verify(project).getCurrentState();
		verifyNoMoreInteractions(project);
		MoveCenter move = (MoveCenter) create("MoveCenter", params("translateX", 7, "rotateZ", 90));
		assertEquals(7, move.getLocation().getX(), 0.0001);
		assertFalse(move.isDropMode());
	}

	@Test
	void scriptImportConfigurationDoesNotFetchOrRunScript() {
		AddFromScript add = (AddFromScript) create("AddFromScript", params("git", "https://example.invalid/library.git",
				"file", "shape.groovy", "location", params("x", 12), "preventBoM", true));
		assertEquals(12, add.getLocation().getX(), 0.0001);
		assertTrue(add.getPreventBoM());
	}

	@Test
	void preservesExistingAlignmentMirrorPasteAndResizeConfiguration() {
		Align align = (Align) create("Align",
				params("x", "positive", "y", "middle", "z", "negative", "bounds", "part"));
		assertEquals(Alignment.positive, align.x);
		assertEquals(Alignment.middle, align.y);
		assertEquals(Alignment.negative, align.z);
		assertEquals(MirrorOrientation.y, ((Mirror) create("Mirror", params("location", "y"))).getLocation());
		assertEquals(20, ((Paste) create("Paste", params())).getLocation().getX(), 0.0001);
		assertEquals(7, ((Paste) create("Paste", params("translateX", 7))).getLocation().getX(), 0.0001);
		TransformNR workplane = new TransformNR(0, 0, 8);
		Resize resize = (Resize) McpOperations.create("Resize",
				params("minX", 0, "minY", 0, "minZ", 0, "maxX", 10, "maxY", 20, "maxZ", 30), null, workplane);
		assertEquals(8, resize.getWorkplane().getZ(), 0.0001);
		assertNotSame(workplane, resize.getWorkplane());
	}

	@Test
	void transformRotationComponentsAndLegacyAliasesUseNamedAngles() {
		Paste named = (Paste) create("Paste",
				params("location", params("rotateAzimuth", 30, "rotateElevation", 20, "rotateTilt", 10)));
		Paste aliases = (Paste) create("Paste", params("rotateX", 30, "rotateY", 20, "rotateZ", 10));
		for (Paste operation : Arrays.asList(named, aliases)) {
			assertEquals(30, operation.getLocation().getRotation().getRotationAzimuthDegrees(), 0.0001);
			assertEquals(20, operation.getLocation().getRotation().getRotationElevationDegrees(), 0.0001);
			assertEquals(10, operation.getLocation().getRotation().getRotationTiltDegrees(), 0.0001);
		}
	}

	@Test
	void rejectsBadArgumentsRatherThanSilentlyApplyingDefaults() {
		assertThrows(IllegalArgumentException.class, () -> create("Missing", params()));
		assertThrows(IllegalArgumentException.class, () -> create("Align", params("x", "left")));
		assertThrows(IllegalArgumentException.class, () -> create("Mirror", params("mirrorPlane", "xy")));
		assertThrows(IllegalArgumentException.class, () -> create("Group", params("intersect", "garbage")));
		assertThrows(IllegalArgumentException.class, () -> create("ToSolid", params("color", "not-a-color")));
		assertThrows(IllegalArgumentException.class, () -> create("Delete", params("names", Arrays.asList("part", 7))));
		assertThrows(IllegalArgumentException.class, () -> create("Paste", params("location", params("typo", 1))));
		assertThrows(IllegalArgumentException.class, () -> create("Paste", params("translateX", Double.NaN)));
		assertThrows(IllegalArgumentException.class, () -> create("Resize", params("height", params("z", 5))));
		assertThrows(IllegalArgumentException.class,
				() -> create("Resize", params("minX", 4, "minY", 0, "minZ", 0, "maxX", 1, "maxY", 2, "maxZ", 3)));
		assertThrows(IllegalArgumentException.class, () -> create("Simplify", params("refine", 1.5)));
		assertThrows(IllegalArgumentException.class,
				() -> create("MoveCenter", params("drop", true, "location", params())));
		assertThrows(IllegalArgumentException.class, () -> create("BezierLoft", params("object1", "part")));
		assertThrows(IllegalArgumentException.class, () -> create("AddFromScript", params("git", "url")));
		assertThrows(IllegalArgumentException.class, () -> create("AddFromFile", params("path", "missing.stl")));
		assertThrows(IllegalArgumentException.class, () -> create("Sweep", params("path", "missing.svg")));
	}
}
