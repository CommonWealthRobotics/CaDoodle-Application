package com.commonwealthrobotics.mcp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class McpProjectControlsTest {
	private final ActiveProject active = mock(ActiveProject.class);
	private final CaDoodleFile project = mock(CaDoodleFile.class);
	private final McpProjectControls controls = new McpProjectControls(active);

	McpProjectControlsTest() {
		when(active.get()).thenReturn(project);
		when(project.isInitialized()).thenReturn(true);
		when(project.getWorkplane()).thenReturn(new TransformNR());
	}

	@Test
	void undoAtBoundaryDoesNotInvokeKernelUndo() {
		assertThrows(IllegalStateException.class, () -> controls.timeline("undo", 0));
		verify(project, never()).back();
	}

	@Test
	void redoUsesKernelTimeline() {
		when(project.isForwardAvailable()).thenReturn(true);
		controls.timeline("redo", 0);
		verify(project).forward();
	}

	@Test
	void rejectsIndexPastLastOperation() {
		when(project.getOperations()).thenReturn(new java.util.ArrayList<>(Collections.singletonList(mock(CaDoodleOperation.class))));
		assertThrows(IllegalArgumentException.class, () -> controls.timeline("jump", 1));
		verify(project, never()).moveToOpIndex(anyInt());
		controls.timeline("jump", 0);
		verify(project).moveToOpIndex(0);
	}

	@Test
	void busyProjectRejectsMutation() {
		when(project.isRegenerating()).thenReturn(true);
		assertThrows(IllegalStateException.class, () -> controls.setWorkplane(Collections.emptyMap()));
		verify(project, never()).setWorkplane(any());
	}

	@Test
	void workplaneAppliesTranslationAndRotation() {
		Map<String, Object> coordinates = new HashMap<>();
		coordinates.put("x", 12);
		coordinates.put("z", -5);
		coordinates.put("azimuth", 30);
		controls.setWorkplane(coordinates);
		ArgumentCaptor<TransformNR> transform = ArgumentCaptor.forClass(TransformNR.class);
		verify(project).setWorkplane(transform.capture());
		assertEquals(12, transform.getValue().getX(), 0.0001);
		assertEquals(-5, transform.getValue().getZ(), 0.0001);
		assertEquals(30, transform.getValue().getRotation().getRotationAzimuthDegrees(), 0.0001);
	}

	@Test
	void rejectsInvalidWorkplaneCoordinates() {
		assertThrows(IllegalArgumentException.class,
				() -> controls.setWorkplane(Collections.singletonMap("x", Double.NaN)));
		assertThrows(IllegalArgumentException.class,
				() -> controls.setWorkplane(Collections.singletonMap("unknown", 1)));
		verify(project, never()).setWorkplane(any());
	}
}
