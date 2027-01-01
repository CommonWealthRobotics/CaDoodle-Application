package com.commonwealthrobotics.robot;

import java.io.File;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

final class RobotFirmwareCatalog {
	private RobotFirmwareCatalog() {
	}

	static Optional<File> export(CaDoodleFile project) throws Exception {
		Map<String, MobileBaseBuilder> robots = new TreeMap<>(project.getRobots());
		if (robots.isEmpty())
			return Optional.empty();
		for (MobileBaseBuilder builder : robots.values())
			builder.getFirmware(project);
		return Optional.of(new File(project.getSelf().getAbsoluteFile().getParentFile(), "Firmware"));
	}
}
