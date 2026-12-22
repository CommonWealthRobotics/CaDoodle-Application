package com.commonwealthrobotics.robot;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

/** Replays the actual builder timeline; no synthetic home operation is added. */
final class RobotBuilderRestoration {
	private RobotBuilderRestoration() {
	}

	static void restore(CaDoodleFile file, List<MobileBaseBuilder> builders, BooleanSupplier valid,
			Consumer<Exception> failure) {
		for (MobileBaseBuilder builder : builders) {
			if (!valid.getAsBoolean())
				return;
			if (builder == null || !file.getRobots().containsValue(builder))
				continue;
			try {
				builder.build(file.getCsgDBinstance());
			} catch (Exception error) {
				failure.accept(error);
			}
		}
	}
}
