package com.commonwealthrobotics.robot;

import java.util.List;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.creature.RobotFiducialVisualizer;

import eu.mihosoft.vrl.v3d.CSG;

/** Three pin centers define the surface frame; each pin straddles its XY plane. */
final class RobotFiducialMarker {
	private RobotFiducialMarker() {
	}

	static List<CSG> load(CaDoodleFile file) throws Exception {
		return RobotFiducialVisualizer.preview(file.getCsgDBinstance());
	}

	static List<CSG> arrange(CSG pin) {
		return RobotFiducialVisualizer.arrange(pin);
	}
}
