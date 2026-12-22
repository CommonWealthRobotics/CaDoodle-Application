package com.commonwealthrobotics.robot.gamecontroller;

import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;

/** App-wide full-stick walking speed in meters per second. */
public final class WalkingSpeedSettings {
	public static final double DEFAULT_METERS_PER_SECOND = 0.1;
	private static final String CATEGORY = "CaDoodle";
	private static final String KEY = "WalkingSpeedMetersPerSecond";

	private WalkingSpeedSettings() {
	}

	public static double load() {
		return load(() -> ConfigurationDatabase.get(CATEGORY, KEY, DEFAULT_METERS_PER_SECOND));
	}

	static double load(Supplier<Object> storage) {
		Object stored = storage.get();
		if (!(stored instanceof Number) && !(stored instanceof String)) {
			return DEFAULT_METERS_PER_SECOND;
		}
		try {
			double value = Double.parseDouble(stored.toString());
			validate(value);
			return value;
		} catch (IllegalArgumentException invalid) {
			return DEFAULT_METERS_PER_SECOND;
		}
	}

	public static void save(double value) {
		save(value, speed -> ConfigurationDatabase.setObject(CATEGORY, KEY, speed), ConfigurationDatabase::save);
	}

	static void save(double value, DoubleConsumer storage, Runnable flush) {
		validate(value);
		storage.accept(value);
		flush.run();
	}

	public static void validate(double value) {
		if (!Double.isFinite(value) || value <= 0) {
			throw new IllegalArgumentException("Walking speed must be finite and greater than zero");
		}
	}
}
