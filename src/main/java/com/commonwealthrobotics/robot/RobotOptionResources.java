package com.commonwealthrobotics.robot;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.neuronrobotics.sdk.common.Log;

/** Keeps resource preparation independent of JavaFX tile attachment. */
final class RobotOptionResources {
	@FunctionalInterface
	interface Build {
		void run() throws Exception;
	}

	private final Set<Object> prepared = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
	private final Map<Object, RobotOptionTile> tiles = new IdentityHashMap<>();

	// Called by the serialized display worker; retain only successful builds;
	boolean prepare(Object option, Build build) {
		if (prepared.contains(option))
			return true;
		try {
			build.run();
			prepared.add(option);
			return true;
		} catch (Exception failure) {
			Log.error(new IllegalStateException("Unable to prepare robot option " + option, failure));
			return false;
		}
	}

	// Called on the FX thread; a detached tile still owns its cached resources;
	RobotOptionTile tile(Object option, Supplier<RobotOptionTile> create) {
		return tiles.computeIfAbsent(option, key -> create.get());
	}
}
