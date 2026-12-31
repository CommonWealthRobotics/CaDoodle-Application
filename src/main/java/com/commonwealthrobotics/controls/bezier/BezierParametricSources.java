package com.commonwealthrobotics.controls.bezier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;

import eu.mihosoft.vrl.v3d.CSG;

/** Finds applied composite operations regenerated indirectly by another timeline operation. */
public final class BezierParametricSources {
	private BezierParametricSources() {
	}

	public static List<CalibrationStand> indirectlyUpdated(List<CaDoodleOperation> operations, int currentIndex,
			List<CSG> currentState, CaDoodleOperation source) {
		Set<String> present = new HashSet<>();
		for (CSG shape : currentState)
			present.add(shape.getName());
		Set<CalibrationStand> seen = Collections.newSetFromMap(new IdentityHashMap<CalibrationStand, Boolean>());
		List<CalibrationStand> result = new ArrayList<>();
		int applied = Math.min(currentIndex, operations.size());
		for (int index = 0; index < applied; index++) {
			CaDoodleOperation operation = operations.get(index);
			if (!(operation instanceof CalibrationStand) || operation == source)
				continue;
			CalibrationStand stand = (CalibrationStand) operation;
			if (seen.add(stand) && !Collections.disjoint(present, stand.getNamesAddedInThisOperation()))
				result.add(stand);
		}
		return result;
	}
}
