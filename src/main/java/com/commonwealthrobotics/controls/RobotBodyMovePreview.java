package com.commonwealthrobotics.controls;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Bounds;

/** Previews world-space body moves without baking them into selected mesh geometry. */
final class RobotBodyMovePreview {
	private final Map<String, MobileBase> targets = new LinkedHashMap<>();
	private final Map<String, TransformNR> startingPoses = new LinkedHashMap<>();
	private Optional<Bounds> startingBounds = Optional.empty();

	synchronized void select(CaDoodleFile file, List<String> names) {
		Map<String, MobileBase> selected = RobotBodyTransforms.selectedBases(file, names);
		restore();
		targets.clear();
		targets.putAll(selected);
	}

	synchronized boolean handles(CSG part) {
		for (MobileBase base : targets.values()) {
			if (RobotBodyTransforms.owns(base, part))
				return true;
		}
		return part.getMobileBaseName().filter(targets::containsKey).isPresent();
	}

	synchronized boolean hasTargets() {
		return !targets.isEmpty();
	}

	synchronized Optional<Bounds> bounds() {
		return startingBounds;
	}

	synchronized void captureBounds(Bounds bounds) {
		if (!startingBounds.isPresent())
			startingBounds = Optional.of(bounds);
	}

	synchronized void apply(TransformNR worldDelta) {
		if (startingPoses.isEmpty()
				&& worldDelta.getMatrixTransform().minus(new TransformNR().getMatrixTransform()).normF() == 0)
			return;
		if (startingPoses.isEmpty()) {
			for (Map.Entry<String, MobileBase> target : targets.entrySet())
				startingPoses.put(target.getKey(), target.getValue().getFiducialToGlobalTransform().copy());
		}
		for (Map.Entry<String, MobileBase> target : targets.entrySet())
			RobotBodyTransforms.setPose(target.getValue(), worldDelta.times(startingPoses.get(target.getKey())));
	}

	synchronized void restore() {
		for (Map.Entry<String, TransformNR> start : startingPoses.entrySet())
			RobotBodyTransforms.setPose(targets.get(start.getKey()), start.getValue());
		startingPoses.clear();
		startingBounds = Optional.empty();
	}

	synchronized void clear() {
		restore();
		targets.clear();
	}
}
