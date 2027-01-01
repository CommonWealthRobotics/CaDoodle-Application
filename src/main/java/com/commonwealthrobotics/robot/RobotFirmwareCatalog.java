package com.commonwealthrobotics.robot;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;

final class RobotFirmwareCatalog {
	private RobotFirmwareCatalog() {
	}

	static Optional<File> export(CaDoodleFile project) throws Exception {
		Map<String, MobileBaseBuilder> robots = new TreeMap<>(project.getRobots());
		if (robots.isEmpty())
			return Optional.empty();
		return Optional.of(robots.values().iterator().next().getFirmware(project));
	}

	static Map<String, String> labels(CaDoodleFile project) {
		Map<String, String> labels = new LinkedHashMap<>();
		labels.put("Controller", RobotText.text("robot.type.controller"));
		for (Map.Entry<String, MobileBaseBuilder> robot : new TreeMap<>(project.getRobots()).entrySet()) {
			int index = 1;
			for (AddRobotController controller : robot.getValue().getControllers()) {
				String folder = robot.getKey() + "-" + controller.getName() + "-Robot";
				labels.put(folder, RobotText.text("robot.firmware.robot", index++,
						RobotText.controllerType(controller.getController().getType())));
			}
		}
		return Collections.unmodifiableMap(labels);
	}
}
