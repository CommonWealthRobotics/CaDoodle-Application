package com.commonwealthrobotics.mcp;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class McpRobotOperationsTest {
	private final LimbOption limb = new LimbOption() {
		@Override
		public String getName() {
			return "Test arm";
		}
	};
	private final ControllerOption controller = new ControllerOption() {
		@Override
		public String getType() {
			return "Test controller";
		}
	};
	private final McpRobotOperations.Catalog catalog = new McpRobotOperations.Catalog() {
		public List<LimbOption> limbs() {
			return Collections.singletonList(limb);
		}

		public List<ControllerOption> controllers() {
			return Collections.singletonList(controller);
		}
	};

	private CaDoodleOperation create(String type, Map<String, Object> params) {
		return McpRobotOperations.create(type, params, null, null, catalog);
	}

	private Map<String, Object> params() {
		Map<String, Object> result = new LinkedHashMap<String, Object>();
		result.put("names", new ArrayList<String>(Arrays.asList("base-part")));
		return result;
	}

	@Test
	void makeRobotCopiesNamesWithoutBuildingOrOpeningUi() {
		Map<String, Object> params = params();
		MakeRobot robot = (MakeRobot) create("MakeRobot", params);
		((List<?>) params.get("names")).clear();
		assertEquals(Collections.singletonList("base-part"), robot.getNames());
	}

	@Test
	void limbUsesUiCatalogAndPlacementRotationOffset() {
		Map<String, Object> params = params();
		params.put("option", "Test arm");
		AddRobotLimb operation = (AddRobotLimb) create("AddRobotLimb", params);
		assertSame(limb, operation.getLimbOption());
		assertPose(LimbOption.LimbRotationOffset, operation.getLocation());
		Map<String, Object> pose = new LinkedHashMap<String, Object>();
		pose.put("x", 42);
		pose.put("azimuth", 37);
		params.put("location", pose);
		operation = (AddRobotLimb) create("AddRobotLimb", params);
		assertPose(new TransformNR(42, 0, 0, new RotationNR(0, 37, 0)).times(LimbOption.LimbRotationOffset),
				operation.getLocation());
	}

	@Test
	void controllerUsesCatalogAndUnrotatedPlacement() {
		Map<String, Object> params = params();
		params.put("option", "Test controller");
		AddRobotController operation = (AddRobotController) create("AddRobotController", params);
		assertSame(controller, operation.getController());
		assertPose(new TransformNR(), operation.getLocation());
		params.put("location", Collections.singletonMap("z", 12));
		assertEquals(12, ((AddRobotController) create("AddRobotController", params)).getLocation().getZ(), 1e-9);
	}

	@Test
	void modificationConstructsBaseAndElbowWithoutKinematics() {
		Map<String, Object> params = params();
		params.put("base", Collections.singletonMap("x", 21));
		params.put("elbow", Collections.singletonMap("z", 15));
		ModifyLimb operation = (ModifyLimb) create("ModifyLimb", params);
		assertEquals(21, operation.getBase().getX(), 1e-9);
		assertEquals(15, operation.getElbow().getZ(), 1e-9);
		assertEquals(Collections.singletonList("base-part"), operation.getNames());
		params.put("tip", Collections.emptyMap());
		assertThrows(IllegalArgumentException.class, () -> create("ModifyLimb", params));
	}

	@Test
	void rejectsMissingOrMalformedNamesAndUnknownParameters() {
		for (Object value : Arrays.asList(null, "part", Collections.emptyList(), Arrays.asList(" "),
				Arrays.asList(1))) {
			Map<String, Object> params = params();
			params.put("names", value);
			assertThrows(IllegalArgumentException.class, () -> create("MakeRobot", params));
		}
		assertThrows(IllegalArgumentException.class, () -> create("MakeRobot", Collections.emptyMap()));
		Map<String, Object> params = params();
		params.put("bogus", true);
		assertThrows(IllegalArgumentException.class, () -> create("MakeRobot", params));
		assertThrows(IllegalArgumentException.class, () -> create("ModifyLimb", params()));
		assertThrows(IllegalArgumentException.class, () -> create("unknown", params()));
		assertThrows(IllegalArgumentException.class, () -> create("MakeRobot", null));
	}

	@Test
	void rejectsBadOptionsAndPoses() {
		Map<String, Object> params = params();
		for (String type : Arrays.asList("AddRobotLimb", "AddRobotController")) {
			assertThrows(IllegalArgumentException.class, () -> create(type, params));
			params.put("option", "unknown");
			assertThrows(IllegalArgumentException.class, () -> create(type, params));
		}
		params.put("option", "Test arm");
		for (Object value : Arrays.asList(null, "pose", Collections.singletonMap("yaw", 1),
				Collections.singletonMap("x", "1"), Collections.singletonMap("x", null),
				Collections.singletonMap("x", Double.NaN), Collections.singletonMap("z", Double.POSITIVE_INFINITY))) {
			params.put("location", value);
			assertThrows(IllegalArgumentException.class, () -> create("AddRobotLimb", params));
		}
	}

	@Test
	void rejectsAmbiguousCatalogOptions() {
		Map<String, Object> params = params();
		params.put("option", "Test arm");
		McpRobotOperations.Catalog duplicates = new McpRobotOperations.Catalog() {
			public List<LimbOption> limbs() {
				return Arrays.asList(limb, limb);
			}

			public List<ControllerOption> controllers() {
				return Arrays.asList(controller, controller);
			}
		};
		assertThrows(IllegalArgumentException.class,
				() -> McpRobotOperations.create("AddRobotLimb", params, null, null, duplicates));
		params.put("option", "Test controller");
		assertThrows(IllegalArgumentException.class,
				() -> McpRobotOperations.create("AddRobotController", params, null, null, duplicates));
	}

	@Test
	void descriptionsCoverOnlySupportedTypesAndAreIndependent() {
		List<Map<String, Object>> descriptions = McpRobotOperations.descriptions();
		assertEquals(4, descriptions.size());
		for (Map<String, Object> description : descriptions) {
			assertTrue(McpRobotOperations.supports((String) description.get("type")));
			assertTrue(description.get("inputSchema") instanceof Map);
		}
		descriptions.clear();
		assertEquals(4, McpRobotOperations.descriptions().size());
		assertFalse(McpRobotOperations.supports(null));
		assertFalse(McpRobotOperations.supports("makerobot"));
	}

	private static void assertPose(TransformNR expected, TransformNR actual) {
		assertEquals(expected.getX(), actual.getX(), 1e-9);
		assertEquals(expected.getY(), actual.getY(), 1e-9);
		assertEquals(expected.getZ(), actual.getZ(), 1e-9);
		for (int row = 0; row < 3; row++)
			for (int col = 0; col < 3; col++)
				assertEquals(expected.getRotationMatrixArray()[row][col], actual.getRotationMatrixArray()[row][col],
						1e-9);
	}
}
