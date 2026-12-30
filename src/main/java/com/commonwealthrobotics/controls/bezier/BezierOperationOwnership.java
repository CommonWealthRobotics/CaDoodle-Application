package com.commonwealthrobotics.controls.bezier;

import java.util.List;
import java.util.Optional;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;

/** Resolves editable lofts to their document timeline operation. */
public final class BezierOperationOwnership {
	private BezierOperationOwnership() {
	}

	public static Optional<CaDoodleOperation> ownerOf(List<CaDoodleOperation> operations, BezierLoftOperation loft) {
		for (CaDoodleOperation operation : operations) {
			if (operation == loft)
				return Optional.of(operation);
			if (operation instanceof CalibrationStand)
				for (BezierLoftOperation child : ((CalibrationStand) operation).getLofts())
					if (child == loft)
						return Optional.of(operation);
		}
		return Optional.empty();
	}
}
