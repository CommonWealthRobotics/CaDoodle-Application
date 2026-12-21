package com.commonwealthrobotics.robot;

import java.text.MessageFormat;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Collections;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.creature.LimbType;

public final class RobotText {
	private static final Map<String, String> CONTROLLER_TYPES = Collections.singletonMap("Micro:BIT ElecFreak",
			"robot.controller.microbitElecfreak");

	private RobotText() {
	}

	public static ResourceBundle bundle() {
		Locale locale = ActiveProject.getCurrentLocale();
		try {
			return ResourceBundle.getBundle("lang.Messages", locale == null ? Locale.getDefault() : locale);
		} catch (MissingResourceException unavailableLocale) {
			return ResourceBundle.getBundle("lang.Messages", Locale.ENGLISH);
		}
	}

	static String text(String key, Object... arguments) {
		return text(bundle(), key, arguments);
	}

	static String text(ResourceBundle bundle, String key, Object... arguments) {
		String pattern = bundle.getString(key);
		return arguments.length == 0 ? pattern : new MessageFormat(pattern, bundle.getLocale()).format(arguments);
	}

	static String number(double value, int fractionDigits) {
		NumberFormat format = NumberFormat.getNumberInstance(bundle().getLocale());
		format.setGroupingUsed(false);
		format.setMinimumFractionDigits(fractionDigits);
		format.setMaximumFractionDigits(fractionDigits);
		return format.format(value);
	}

	static String limbType(LimbType type) {
		return text("robot.limb." + type.name());
	}

	static String controllerType(String configuredType) {
		String key = CONTROLLER_TYPES.get(configuredType);
		return key == null ? configuredType : text(key);
	}
}
