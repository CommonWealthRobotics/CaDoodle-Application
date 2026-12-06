package com.commonwealthrobotics.controls.bezier;

import java.math.BigDecimal;
import java.util.TreeSet;

import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.parametrics.Parameter;
import javafx.scene.control.ComboBox;
import javafx.util.StringConverter;

/** Integer presets remain suggestions; typed slice counts use the operation's validation. */
public final class BezierSliceControl {
	private final Parameter parameter;
	private final ComboBox<Integer> control = new ComboBox<>();
	private boolean updating;

	private BezierSliceControl(Parameter parameter, Runnable focus) {
		this.parameter = parameter;
		TreeSet<Integer> choices = new TreeSet<>();
		for (String option : parameter.getOptions())
			choices.add(new BigDecimal(option).intValueExact());
		choices.add(current());
		control.getItems().addAll(choices);
		control.setEditable(true);
		control.setConverter(new StringConverter<Integer>() {
			@Override
			public String toString(Integer value) {
				return Integer.toString(value == null ? current() : value);
			}

			@Override
			public Integer fromString(String text) {
				try {
					int value = Integer.parseInt(text.trim());
					if (value < 2)
						throw new IllegalArgumentException("At least two slices are required");
					return value;
				} catch (IllegalArgumentException failure) {
					control.getEditor().setText(Integer.toString(current()));
					return current();
				}
			}
		});
		refresh();
		control.setOnAction(event -> {
			if (updating)
				return;
			try {
				Integer value = control.getValue();
				if (value != null && value != current())
					parameter.setMM(value);
			} catch (IllegalArgumentException failure) {
				Log.error(failure);
			} finally {
				refresh();
			}
			focus.run();
		});
	}

	public static ComboBox<Integer> create(Parameter parameter, Runnable focus) {
		return new BezierSliceControl(parameter, focus).control;
	}

	private int current() {
		return new BigDecimal(parameter.getValue()).divide(BigDecimal.valueOf(1000)).intValueExact();
	}

	private void refresh() {
		updating = true;
		try {
			int value = current();
			if (!control.getItems().contains(value))
				control.getItems().add(value);
			control.setValue(value);
			control.getEditor().setText(Integer.toString(value));
		} finally {
			updating = false;
		}
	}
}
