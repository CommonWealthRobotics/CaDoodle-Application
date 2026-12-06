package com.commonwealthrobotics.controls.bezier;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import eu.mihosoft.vrl.v3d.parametrics.IParameterChanged;

/** One UI regeneration listener per shared loft parameter; other listeners retain ownership. */
public final class BezierSliceBindings {
	private static final class Binding {
		final BezierLoftOperation owner;
		final IParameterChanged listener;

		Binding(BezierLoftOperation owner, IParameterChanged listener) {
			this.owner = owner;
			this.listener = listener;
		}
	}

	private Optional<CSGDatabaseInstance> database = Optional.empty();
	private final Map<String, Binding> bindings = new HashMap<>();

	public synchronized void bind(CSGDatabaseInstance db, String key, BezierLoftOperation owner, BooleanSupplier enabled,
			Runnable regenerate) {
		if (!database.filter(current -> current == db).isPresent()) {
			clear();
			database = Optional.of(db);
		}
		Binding existing = bindings.get(key);
		if (existing != null) {
			if (existing.owner == owner)
				return;
			db.removeParameterListener(key, existing.listener);
		}
		IParameterChanged listener = (name, parameter) -> {
			if (enabled.getAsBoolean())
				regenerate.run();
		};
		db.addParameterListener(key, listener);
		bindings.put(key, new Binding(owner, listener));
	}

	public synchronized boolean owns(CSGDatabaseInstance db, String key) {
		return database.filter(current -> current == db).isPresent() && bindings.containsKey(key);
	}

	public synchronized void clear() {
		if (database.isPresent())
			for (Map.Entry<String, Binding> entry : bindings.entrySet())
				database.get().removeParameterListener(entry.getKey(), entry.getValue().listener);
		bindings.clear();
		database = Optional.empty();
	}
}
