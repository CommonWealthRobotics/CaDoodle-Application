package com.commonwealthrobotics.robot.gamecontroller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

/** Pure sequential capture; callers serialize access and provide raw, unmapped events. */
public final class ControllerMappingCapture {
	private static final float RELEASE_THRESHOLD = 0.1f;
	private static final float ACTIVATION_THRESHOLD = 0.5f;
	private static final long SETTLE_MILLIS = 100;

	private enum Phase {
		CAPTURING, RELEASING, COMPLETE
	}

	private final List<String> controls;
	private final LongSupplier clock;
	private final Map<String, String> mappings = new LinkedHashMap<>();
	private final Map<String, Float> baselines = new LinkedHashMap<>();
	private final Set<String> held = new HashSet<>();
	private final Set<String> blocked = new HashSet<>();
	private Phase phase = Phase.CAPTURING;
	private int index;
	private Optional<String> releasing = Optional.empty();
	private long releasedAt;
	private boolean settling;

	public ControllerMappingCapture(List<String> controls) {
		this(controls, () -> System.nanoTime() / 1_000_000L);
	}

	ControllerMappingCapture(List<String> controls, LongSupplier clock) {
		Objects.requireNonNull(controls, "controls");
		if (controls.isEmpty() || new HashSet<>(controls).size() != controls.size())
			throw new IllegalArgumentException("Controls must be nonempty and unique");
		for (String control : controls) {
			if (control == null || control.trim().isEmpty())
				throw new IllegalArgumentException("Control names must be nonempty");
		}
		this.controls = Collections.unmodifiableList(new ArrayList<>(controls));
		this.clock = Objects.requireNonNull(clock, "clock");
	}

	/** Seeds the initial neutral sample before input; unseeded controls rest at zero. */
	public void seedBaseline(String raw, float value) {
		if (valid(raw, value))
			baselines.putIfAbsent(raw, value);
	}

	private boolean valid(String raw, float value) {
		return raw != null && !raw.trim().isEmpty() && Float.isFinite(value) && Math.abs(value) <= 1;
	}

	/** Returns whether a mapping or the current capture step changed. */
	public boolean accept(String raw, float value) {
		if (!valid(raw, value))
			return false;
		float distance = Math.abs(value - baselines.getOrDefault(raw, 0f));
		boolean released = distance < RELEASE_THRESHOLD;
		if (released) {
			held.remove(raw);
			blocked.remove(raw);
		} else {
			held.add(raw);
		}
		if (phase == Phase.COMPLETE)
			return false;
		if (phase == Phase.RELEASING) {
			if (releasing.get().equals(raw) && released) {
				releasing = Optional.empty();
				index++;
				phase = index == controls.size() ? Phase.COMPLETE : Phase.CAPTURING;
				releasedAt = clock.getAsLong();
				settling = true;
				return true;
			}
			if (!released)
				blocked.add(raw);
			return false;
		}
		if (settling && clock.getAsLong() - releasedAt < SETTLE_MILLIS) {
			if (!released)
				blocked.add(raw);
			return false;
		}
		settling = false;
		// Distance from neutral avoids accumulating jitter and accepts the first button press.
		if (blocked.contains(raw) || mappings.containsValue(raw) || distance < ACTIVATION_THRESHOLD)
			return false;
		mappings.put(controls.get(index), raw);
		releasing = Optional.of(raw);
		phase = Phase.RELEASING;
		blocked.addAll(held);
		return true;
	}

	public Optional<String> currentControl() {
		return phase == Phase.COMPLETE ? Optional.empty() : Optional.of(controls.get(index));
	}

	public boolean isComplete() {
		return phase == Phase.COMPLETE;
	}

	public Map<String, String> mappings() {
		return Collections.unmodifiableMap(new LinkedHashMap<>(mappings));
	}

	public void reset() {
		mappings.clear();
		blocked.clear();
		blocked.addAll(held);
		releasing = Optional.empty();
		phase = Phase.CAPTURING;
		index = 0;
		settling = false;
	}
}
