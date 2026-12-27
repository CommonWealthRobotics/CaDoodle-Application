package com.commonwealthrobotics.robot.gamecontroller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import eu.mihosoft.vrl.v3d.parametrics.Parameter;
import eu.mihosoft.vrl.v3d.parametrics.StringParameter;

/** Hardware configuration stored in the project's CSG database, never the global controller map. */
public final class ProjectControllerSettings {
	static final String KEY = "CaDoodle.hardwareController.v1";
	private final CSGDatabaseInstance database;

	public ProjectControllerSettings(CaDoodleFile project) {
		this(Objects.requireNonNull(project, "project").getCsgDBinstance());
	}

	ProjectControllerSettings(CSGDatabaseInstance database) {
		this.database = Objects.requireNonNull(database, "database");
	}

	public Optional<Selection> load() {
		Parameter parameter = database.get(KEY);
		if (parameter == null || parameter.getStrValue() == null)
			return Optional.empty();
		try {
			JsonObject json = JsonParser.parseString(parameter.getStrValue()).getAsJsonObject();
			String name = string(json.get("name"));
			String indexText = string(json.get("index"));
			int index = Integer.parseInt(indexText);
			Map<String, String> mapping = new LinkedHashMap<>();
			JsonElement storedMapping = json.get("mapping");
			if (storedMapping == null || !storedMapping.isJsonObject())
				return Optional.empty();
			for (Map.Entry<String, JsonElement> entry : storedMapping.getAsJsonObject().entrySet())
				mapping.put(entry.getKey(), string(entry.getValue()));
			return Optional.of(new Selection(name, index, mapping));
		} catch (JsonParseException | IllegalArgumentException | IllegalStateException
				| NullPointerException malformed) {
			return Optional.empty();
		}
	}

	private static String string(JsonElement element) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
			throw new IllegalArgumentException("Expected a string");
		return element.getAsString();
	}

	public void save(Selection selection) {
		Objects.requireNonNull(selection, "selection");
		JsonObject json = new JsonObject();
		json.addProperty("name", selection.getDeviceName());
		json.addProperty("index", Integer.toString(selection.getDeviceIndex()));
		json.add("mapping", new Gson().toJsonTree(selection.getMapping()));
		String serialized = json.toString();
		Parameter parameter = database.get(KEY);
		if (parameter == null || parameter.getStrValue() == null) {
			database.delete(KEY);
			new StringParameter(database, KEY, serialized, new ArrayList<String>());
		} else {
			// Deserialized parameters do not retain their database reference.
			parameter.setInstance(database);
			parameter.setStrValue(serialized);
		}
		try {
			database.saveDatabase();
		} catch (Exception failure) {
			Log.error(failure);
			throw new IllegalStateException("Unable to save project controller settings", failure);
		}
	}

	public static final class Selection {
		private final String deviceName;
		private final int deviceIndex;
		private final Map<String, String> mapping;

		public Selection(String deviceName, int deviceIndex, Map<String, String> mapping) {
			if (Objects.requireNonNull(deviceName, "deviceName").trim().isEmpty() || deviceIndex < 0)
				throw new IllegalArgumentException("A device name and nonnegative index are required");
			this.deviceName = deviceName;
			this.deviceIndex = deviceIndex;
			Map<String, String> copy = new LinkedHashMap<>();
			HashSet<String> rawNames = new HashSet<>();
			for (Map.Entry<String, String> entry : Objects.requireNonNull(mapping, "mapping").entrySet()) {
				String raw = entry.getValue();
				if (!PersistantControllerMap.getDefaultMaps().contains(entry.getKey()) || raw == null
						|| raw.trim().isEmpty() || !rawNames.add(raw))
					throw new IllegalArgumentException("Mappings require canonical controls and unique raw inputs");
				copy.put(entry.getKey(), raw);
			}
			this.mapping = Collections.unmodifiableMap(copy);
		}

		public String getDeviceName() {
			return deviceName;
		}

		public int getDeviceIndex() {
			return deviceIndex;
		}

		public Map<String, String> getMapping() {
			return mapping;
		}
	}
}
