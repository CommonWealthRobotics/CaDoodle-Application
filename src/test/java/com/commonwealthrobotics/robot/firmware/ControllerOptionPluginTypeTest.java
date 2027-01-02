package com.commonwealthrobotics.robot.firmware;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;

class ControllerOptionPluginTypeTest {
	private final Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@Test
	void pythonControllerDeclaresJythonOnceForItsFirmwareSet() {
		ControllerOption option = gson.fromJson("{\"type\":\"Micro:BIT ElecFreak\",\"pluginType\":\"Jython\","
				+ "\"firmwareDirectories\":[{\"name\":\"Controller\",\"git\":\"repo.git\",\"directory\":\"Controller\",\"scope\":\"SHARED\"},"
				+ "{\"name\":\"Robot\",\"git\":\"repo.git\",\"directory\":\"Robot\"}]}", ControllerOption.class);
		assertEquals("Jython", option.getPluginType());
		assertEquals(2, option.getFirmwareDirectories().size());
		JsonObject serialized = gson.toJsonTree(option).getAsJsonObject();
		assertEquals("Jython", serialized.get("pluginType").getAsString());
		assertEquals("Jython", gson.fromJson(serialized, ControllerOption.class).getPluginType());
	}

	@Test
	void legacyPythonControllersDefaultToJython() {
		assertEquals("Jython", new ControllerOption().getPluginType());
		assertEquals("Jython",
				gson.fromJson("{\"type\":\"Micro:BIT ElecFreak\"}", ControllerOption.class).getPluginType());
	}

	@Test
	void explicitPluginIdentifierSurvivesSerialization() {
		ControllerOption option = gson.fromJson("{\"pluginType\":\"Groovy\"}", ControllerOption.class);
		assertEquals("Groovy", gson.fromJson(gson.toJson(option), ControllerOption.class).getPluginType());
	}
}
