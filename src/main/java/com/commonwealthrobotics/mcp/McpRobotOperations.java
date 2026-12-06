package com.commonwealthrobotics.mcp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

/** Typed construction for the Robot Lab operations; execution remains with the project. */
public final class McpRobotOperations {
	private McpRobotOperations() {
	}

	interface Catalog {
		List<LimbOption> limbs() throws Exception;

		List<ControllerOption> controllers() throws Exception;
	}

	private static final Catalog UI_CATALOG = new Catalog() {
		public List<LimbOption> limbs() throws Exception {
			return LimbOption.getOptions();
		}

		public List<ControllerOption> controllers() throws Exception {
			return ControllerOption.getOptions();
		}
	};

	public static Map<String, Object> options() throws Exception {
		Map<String, Object> result = new LinkedHashMap<>();
		List<String> limbs = new ArrayList<>();
		for (LimbOption option : UI_CATALOG.limbs()) {
			limbs.add(option.getName());
		}
		List<String> controllers = new ArrayList<>();
		for (ControllerOption option : UI_CATALOG.controllers()) {
			controllers.add(option.getType());
		}
		result.put("limbs", limbs);
		result.put("controllers", controllers);
		result.put("success", true);
		return result;
	}

	public static boolean supports(String type) {
		return "MakeRobot".equals(type) || "AddRobotLimb".equals(type) || "AddRobotController".equals(type)
				|| "ModifyLimb".equals(type);
	}

	public static CaDoodleOperation create(String type, Map<String, Object> params, ActiveProject project,
			SelectionSession session) {
		return create(type, params, project, session, UI_CATALOG);
	}

	static CaDoodleOperation create(String type, Map<String, Object> params, ActiveProject project,
			SelectionSession session, Catalog catalog) {
		if (!supports(type))
			throw new IllegalArgumentException("Unsupported robot operation: " + type);
		if (params == null)
			throw new IllegalArgumentException("params must be an object");
		List<String> allowed = "MakeRobot".equals(type)
				? Arrays.asList("names")
				: "ModifyLimb".equals(type)
						? Arrays.asList("names", "base", "tip", "elbow")
						: Arrays.asList("names", "option", "location");
		checkKeys(params, allowed);
		List<String> names = names(params, session);
		if ("MakeRobot".equals(type)) {
			MakeRobot operation = new MakeRobot();
			operation.setNames(names);
			return operation;
		}
		if ("ModifyLimb".equals(type)) {
			if (!params.containsKey("base") && !params.containsKey("tip") && !params.containsKey("elbow"))
				throw new IllegalArgumentException("ModifyLimb requires base, tip, or elbow");
			ModifyLimb operation = new ModifyLimb().setNames(names);
			if (params.containsKey("base"))
				operation.setBase(pose(params.get("base")));
			if (params.containsKey("elbow"))
				operation.setElbow(pose(params.get("elbow")));
			if (params.containsKey("tip")) {
				TransformNR tip = pose(params.get("tip"));
				if (project == null || project.get() == null)
					throw new IllegalArgumentException("tip requires an active project with a selected robot limb");
				operation.setCaDoodleFile(project.get());
				String builder = operation.getBuilder(names, project.get().getCurrentState());
				String limb = operation.getLimbName(names, project.get().getCurrentState());
				if (builder == null || limb == null)
					throw new IllegalArgumentException("names must identify an existing robot limb for tip");
				operation.setLimb(project.get().getRobots().get(builder).getMobileBase().getLimbByName(limb));
				operation.setTip(tip);
				if (operation.getTip() == null)
					throw new IllegalArgumentException(
							"tip could not be solved by the selected limb's inverse kinematics");
			}
			return operation;
		}
		String option = string(params.get("option"), "option");
		TransformNR location = params.containsKey("location") ? pose(params.get("location")) : new TransformNR();
		try {
			if ("AddRobotLimb".equals(type)) {
				LimbOption match = null;
				for (LimbOption candidate : catalog.limbs()) {
					if (option.equals(candidate.getName())) {
						if (match != null)
							throw new IllegalArgumentException("Ambiguous limb option: " + option);
						match = candidate;
					}
				}
				if (match == null)
					throw new IllegalArgumentException("Unknown limb option (or catalog unavailable): " + option);
				return new AddRobotLimb().setNames(names).setLimb(match)
						.setLocation(location.times(LimbOption.LimbRotationOffset));
			}
			ControllerOption match = null;
			for (ControllerOption candidate : catalog.controllers()) {
				if (option.equals(candidate.getType())) {
					if (match != null)
						throw new IllegalArgumentException("Ambiguous controller option: " + option);
					match = candidate;
				}
			}
			if (match == null)
				throw new IllegalArgumentException("Unknown controller option (or catalog unavailable): " + option);
			return new AddRobotController().setNames(names).setController(match).setLocation(location);
		} catch (IllegalArgumentException e) {
			throw e;
		} catch (Exception e) {
			throw new IllegalArgumentException("Unable to load Robot Lab option catalog", e);
		}
	}

	private static List<String> names(Map<String, Object> params, SelectionSession session) {
		Object value = params.containsKey("names")
				? params.get("names")
				: session == null ? Collections.emptyList() : session.selectedSnapshot();
		if (!(value instanceof List))
			throw new IllegalArgumentException("names must be a nonempty array of object names");
		List<String> result = new ArrayList<String>();
		for (Object item : (List<?>) value)
			result.add(string(item, "names entry"));
		if (result.isEmpty())
			throw new IllegalArgumentException("names or a nonempty current selection is required");
		return result;
	}

	private static String string(Object value, String field) {
		if (!(value instanceof String) || ((String) value).trim().isEmpty())
			throw new IllegalArgumentException(field + " must be a nonempty string");
		return (String) value;
	}

	private static void checkKeys(Map<?, ?> values, List<String> allowed) {
		for (Object key : values.keySet())
			if (!allowed.contains(key))
				throw new IllegalArgumentException("Unknown parameter: " + key);
	}

	private static TransformNR pose(Object value) {
		if (!(value instanceof Map))
			throw new IllegalArgumentException("pose must be an object with x/y/z and tilt/azimuth/elevation");
		Map<?, ?> fields = (Map<?, ?>) value;
		checkKeys(fields, Arrays.asList("x", "y", "z", "tilt", "azimuth", "elevation"));
		return new TransformNR(number(fields, "x"), number(fields, "y"), number(fields, "z"),
				new RotationNR(number(fields, "tilt"), number(fields, "azimuth"), number(fields, "elevation")));
	}

	private static double number(Map<?, ?> fields, String key) {
		if (!fields.containsKey(key))
			return 0;
		Object value = fields.get(key);
		if (!(value instanceof Number))
			throw new IllegalArgumentException(key + " must be a finite number");
		double result = ((Number) value).doubleValue();
		if (Double.isNaN(result) || Double.isInfinite(result))
			throw new IllegalArgumentException(key + " must be a finite number");
		return result;
	}

	public static List<Map<String, Object>> descriptions() {
		List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
		for (String type : Arrays.asList("MakeRobot", "AddRobotLimb", "AddRobotController", "ModifyLimb")) {
			Map<String, Object> properties = new LinkedHashMap<String, Object>();
			Map<String, Object> names = schema("array");
			names.put("items", schema("string"));
			names.put("minItems", 1);
			names.put("description",
					"Object names; defaults to current selection. Select robot base/limb parts for robot additions/modifications.");
			properties.put("names", names);
			Map<String, Object> input = schema("object");
			input.put("additionalProperties", false);
			input.put("properties", properties);
			String description;
			if ("MakeRobot".equals(type)) {
				description = "Make the named/selected objects a robot base.";
			} else if ("ModifyLimb".equals(type)) {
				description = "Modify a selected robot limb; requires base, tip or elbow. Tip runs inverse kinematics against the active limb.";
				List<Map<String, Object>> alternatives = new ArrayList<Map<String, Object>>();
				for (String field : Arrays.asList("base", "tip", "elbow")) {
					properties.put(field, poseSchema());
					Map<String, Object> required = new LinkedHashMap<String, Object>();
					required.put("required", Collections.singletonList(field));
					alternatives.add(required);
				}
				input.put("anyOf", alternatives);
			} else {
				boolean limb = "AddRobotLimb".equals(type);
				description = "Add a Robot Lab " + (limb ? "limb" : "controller")
						+ " from the UI Git catalog; catalog access may use the network. Execution loads CAD/scripts.";
				Map<String, Object> option = schema("string");
				option.put("minLength", 1);
				option.put("description",
						limb
								? "Exact limb name from get_robot_options"
								: "Exact controller type from get_robot_options");
				properties.put("option", option);
				Map<String, Object> location = poseSchema();
				location.put("description",
						"Absolute UI placement pose; defaults to origin. " + (limb
								? "The UI limb rotation offset is applied automatically."
								: "No rotation offset is applied."));
				properties.put("location", location);
				input.put("required", Collections.singletonList("option"));
			}
			Map<String, Object> entry = new LinkedHashMap<String, Object>();
			entry.put("type", type);
			entry.put("description", description);
			entry.put("inputSchema", input);
			result.add(entry);
		}
		return result;
	}

	private static Map<String, Object> schema(String type) {
		Map<String, Object> result = new LinkedHashMap<String, Object>();
		result.put("type", type);
		return result;
	}

	private static Map<String, Object> poseSchema() {
		Map<String, Object> result = schema("object");
		result.put("additionalProperties", false);
		result.put("description",
				"Absolute pose; x/y/z in mm, tilt/azimuth/elevation in degrees (RotationNR order); omitted components are zero.");
		Map<String, Object> properties = new LinkedHashMap<String, Object>();
		for (String field : Arrays.asList("x", "y", "z", "tilt", "azimuth", "elevation"))
			properties.put(field, schema("number"));
		result.put("properties", properties);
		return result;
	}
}
