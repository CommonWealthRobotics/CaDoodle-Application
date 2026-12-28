package com.commonwealthrobotics.controls;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** One-shot geometry movement scoped to a source identity and exact selection. */
final class ControllerMoveMode {
	private long generation;
	private Optional<Object> source = Optional.empty();
	private List<String> names = new ArrayList<>();

	synchronized void activate(Object source, List<String> names) {
		Objects.requireNonNull(source, "source");
		if (names.isEmpty())
			throw new IllegalArgumentException("Controller selection must not be empty");
		for (String name : names)
			Objects.requireNonNull(name, "name");
		generation++;
		this.names = new ArrayList<>(names);
		this.source = Optional.of(source);
	}

	synchronized boolean isActive(Object source) {
		return this.source.isPresent() && this.source.get() == source;
	}

	synchronized boolean isActive() {
		return source.isPresent();
	}

	synchronized boolean matches(List<String> selection) {
		return isActive() && new HashSet<>(names).equals(new HashSet<>(selection));
	}

	synchronized void selectionChanged(List<String> selection) {
		if (!matches(selection))
			cancel();
	}

	synchronized long generation() {
		return generation;
	}

	synchronized boolean isCurrent(long token) {
		return generation == token;
	}

	synchronized void cancel() {
		if (isActive())
			generation++;
		source = Optional.empty();
		names.clear();
	}
}
