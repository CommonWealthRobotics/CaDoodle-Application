package com.commonwealthrobotics.mcp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

class McpProtocolTest {
	@Test
	void discoversScriptAndOperationTools() {
		McpProtocol protocol = new McpProtocol();
		JsonObject request = request("tools/list");
		Set<String> names = new HashSet<>();
		for (JsonElement tool : protocol.handleMessage(request).getAsJsonObject("result").getAsJsonArray("tools")) {
			assertTrue(names.add(tool.getAsJsonObject().get("name").getAsString()));
		}
		assertTrue(names.contains("get_operation_types"));
		assertTrue(names.contains("submit_script_file"));
		assertTrue(names.contains("list_script_files"));
		assertTrue(names.contains("read_script_file"));
		assertTrue(names.contains("update_script_file"));
		assertTrue(names.contains("undo"));
		assertTrue(names.contains("set_workplane"));
	}

	@Test
	void submitsContentsWithoutInterpretingSource() throws Exception {
		CaDoodleAPI api = mock(CaDoodleAPI.class);
		String source = "// π\nreturn new Cube(12).toCSG();\n";
		when(api.submitScriptFile("part.groovy", source)).thenReturn(Collections.singletonMap("success", true));
		JsonObject args = new JsonObject();
		args.addProperty("filename", "part.groovy");
		args.addProperty("contents", source);
		JsonObject result = call(api, "submit_script_file", args);
		assertFalse(result.has("isError"));
		verify(api).submitScriptFile("part.groovy", source);
	}

	@Test
	void emptyReplacementIsExplicitlyAllowed() throws Exception {
		CaDoodleAPI api = mock(CaDoodleAPI.class);
		when(api.updateScriptFile(2, "")).thenReturn(Collections.singletonMap("success", true));
		JsonObject args = new JsonObject();
		args.addProperty("operationIndex", 2);
		args.addProperty("contents", "");
		assertFalse(call(api, "update_script_file", args).has("isError"));
		verify(api).updateScriptFile(2, "");
	}

	@Test
	void rejectsFractionalIndexesBeforeCallingApi() {
		CaDoodleAPI api = mock(CaDoodleAPI.class);
		JsonObject args = new JsonObject();
		args.addProperty("operationIndex", 1.5);
		assertTrue(call(api, "read_script_file", args).get("isError").getAsBoolean());
		verifyZeroInteractions(api);
	}

	@Test
	void reportsFileErrorsAsToolErrors() throws Exception {
		CaDoodleAPI api = mock(CaDoodleAPI.class);
		when(api.readScriptFile(3)).thenThrow(new IllegalArgumentException("Not a script operation"));
		JsonObject args = new JsonObject();
		args.addProperty("operationIndex", 3);
		assertTrue(call(api, "read_script_file", args).get("isError").getAsBoolean());
	}

	@Test
	void operationEnvelopeIsNotPassedAsOperationParameters() {
		CaDoodleAPI api = mock(CaDoodleAPI.class);
		java.util.Map<String, Object> expected = Collections.singletonMap("toMesh", false);
		when(api.addOperation("WireMeshView", expected)).thenReturn(Collections.singletonMap("success", true));
		JsonObject args = new JsonObject();
		args.addProperty("operationType", "WireMeshView");
		JsonObject parameters = new JsonObject();
		parameters.addProperty("toMesh", false);
		args.add("params", parameters);
		assertFalse(call(api, "add_operation", args).has("isError"));
		verify(api).addOperation("WireMeshView", expected);
	}

	@Test
	void projectSwitchWaitsForScriptSubmissionToFinish() throws Exception {
		CaDoodleAPI api = mock(CaDoodleAPI.class);
		McpProtocol protocol = new McpProtocol();
		protocol.setApi(api);
		java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
		when(api.submitScriptFile("part.groovy", "return []")).thenAnswer(invocation -> {
			entered.countDown();
			release.await();
			return Collections.singletonMap("success", true);
		});
		when(api.newProject()).thenReturn(Collections.singletonMap("success", true));
		JsonObject script = new JsonObject();
		script.addProperty("filename", "part.groovy");
		script.addProperty("contents", "return []");
		java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2);
		try {
			java.util.concurrent.Future<JsonObject> submit = executor
					.submit(() -> call(protocol, "submit_script_file", script));
			assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
			java.util.concurrent.Future<JsonObject> create = executor
					.submit(() -> call(protocol, "new_project", new JsonObject()));
			assertThrows(java.util.concurrent.TimeoutException.class,
					() -> create.get(100, java.util.concurrent.TimeUnit.MILLISECONDS));
			verify(api, never()).newProject();
			release.countDown();
			submit.get(5, java.util.concurrent.TimeUnit.SECONDS);
			create.get(5, java.util.concurrent.TimeUnit.SECONDS);
			verify(api).newProject();
		} finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	private static JsonObject call(CaDoodleAPI api, String tool, JsonObject arguments) {
		McpProtocol protocol = new McpProtocol();
		protocol.setApi(api);
		return call(protocol, tool, arguments);
	}

	private static JsonObject call(McpProtocol protocol, String tool, JsonObject arguments) {
		JsonObject request = request("tools/call");
		JsonObject params = new JsonObject();
		params.addProperty("name", tool);
		params.add("arguments", arguments);
		request.add("params", params);
		return protocol.handleMessage(request).getAsJsonObject("result");
	}

	private static JsonObject request(String method) {
		JsonObject request = new JsonObject();
		request.addProperty("jsonrpc", "2.0");
		request.addProperty("id", 1);
		request.addProperty("method", method);
		return request;
	}
}
