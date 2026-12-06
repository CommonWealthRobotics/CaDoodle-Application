package com.commonwealthrobotics.mcp;

import java.util.HashMap;
import java.util.Map;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

/** Project controls that do not append modeling operations. */
public final class McpProjectControls {
	private final ActiveProject activeProject;

	public McpProjectControls(ActiveProject activeProject) {
		this.activeProject = activeProject;
	}

	private CaDoodleFile project() {
		CaDoodleFile project = activeProject.get();
		if (project == null || !project.isInitialized()) {
			throw new IllegalStateException("Project not initialized");
		}
		if (project.isOperationRunning() || project.isRegenerating()) {
			throw new IllegalStateException("Project is busy");
		}
		return project;
	}

	public Map<String, Object> timeline(String action, int index) {
		CaDoodleFile project = project();
		switch (action) {
			case "undo" :
				if (!project.isBackAvailable()) {
					throw new IllegalStateException("No operation to undo");
				}
				project.back();
				break;
			case "redo" :
				if (!project.isForwardAvailable()) {
					throw new IllegalStateException("No operation to redo");
				}
				project.forward();
				break;
			case "jump" :
				if (index < 0 || index >= project.getOperations().size()) {
					throw new IllegalArgumentException("Operation index out of range: " + index);
				}
				project.moveToOpIndex(index);
				break;
			default :
				throw new IllegalArgumentException("Unknown timeline action: " + action);
		}
		Map<String, Object> result = success();
		result.put("currentOperationIndex", project.getCurrentIndex());
		return result;
	}

	public Map<String, Object> getWorkplane() {
		TransformNR transform = project().getWorkplane();
		Map<String, Object> result = success();
		result.put("x", transform.getX());
		result.put("y", transform.getY());
		result.put("z", transform.getZ());
		result.put("azimuth", transform.getRotation().getRotationAzimuthDegrees());
		result.put("elevation", transform.getRotation().getRotationElevationDegrees());
		result.put("tilt", transform.getRotation().getRotationTiltDegrees());
		return result;
	}

	public Map<String, Object> setWorkplane(Map<String, Object> coordinates) {
		CaDoodleFile project = project();
		for (String key : coordinates.keySet()) {
			if (!java.util.Arrays.asList("x", "y", "z", "azimuth", "elevation", "tilt").contains(key)) {
				throw new IllegalArgumentException("Unknown workplane coordinate: " + key);
			}
		}
		project.setWorkplane(new TransformNR(number(coordinates, "x"), number(coordinates, "y"),
				number(coordinates, "z"), new RotationNR(number(coordinates, "tilt"), number(coordinates, "azimuth"),
						number(coordinates, "elevation"))));
		return getWorkplane();
	}

	public Map<String, Object> unfreeze(int index) throws Exception {
		CaDoodleFile project = project();
		if (index < 0 || index >= project.getOperations().size()) {
			throw new IllegalArgumentException("Operation index out of range: " + index);
		}
		activeProject.unfreezeTimeline(index);
		return success();
	}

	public Map<String, Object> save() throws Exception {
		Map<String, Object> result = success();
		result.put("path", project().save().getAbsolutePath());
		return result;
	}

	private static double number(Map<String, Object> values, String key) {
		if (!values.containsKey(key)) {
			return 0;
		}
		Object value = values.get(key);
		if (!(value instanceof Number) || !Double.isFinite(((Number) value).doubleValue())) {
			throw new IllegalArgumentException("Expected finite numeric coordinate: " + key);
		}
		return ((Number) value).doubleValue();
	}

	private static Map<String, Object> success() {
		Map<String, Object> result = new HashMap<>();
		result.put("success", true);
		return result;
	}
}
