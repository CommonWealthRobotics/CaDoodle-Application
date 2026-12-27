package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.FailedToApplyOperation;

class ActiveProjectCadReplayTest {
	@Test
	void staleProjectCannotDispatchAReplayIntoTheNewProject() throws Exception {
		ActiveProject active = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile previous = mock(CaDoodleFile.class), current = mock(CaDoodleFile.class);
		CaDoodleOperation source = mock(CaDoodleOperation.class);
		doReturn(current).when(active).get();
		assertNull(active.regenerateFrom(previous, source));
		verify(previous, never()).regenerateFrom(any());
		verify(current, never()).regenerateFrom(any());
		assertFalse(MainController.isSuppressionMode());
	}

	@Test
	void dispatchKeepsTheCapturedProjectIfTheActiveProjectChangesDuringValidation() throws Exception {
		ActiveProject active = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile previous = mock(CaDoodleFile.class), current = mock(CaDoodleFile.class);
		CaDoodleOperation source = mock(CaDoodleOperation.class);
		doReturn(previous).when(active).get();
		when(previous.getOperations()).thenAnswer(call -> {
			doReturn(current).when(active).get();
			return new ArrayList<>(Collections.singletonList(source));
		});
		when(previous.regenerateFrom(source)).thenReturn(new Thread());
		Thread completion = active.regenerateFrom(previous, source);
		assertNotNull(completion);
		completion.join(10000);
		assertFalse(completion.isAlive());
		verify(previous).regenerateFrom(source);
		verify(current, never()).regenerateFrom(any());
		assertFalse(MainController.isSuppressionMode());
	}

	@Test
	void removedSourceIsRejectedBeforeNativeTimelineReplay() throws Exception {
		ActiveProject active = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile file = mock(CaDoodleFile.class);
		doReturn(file).when(active).get();
		assertThrows(FailedToApplyOperation.class, () -> active.regenerateFrom(file, mock(CaDoodleOperation.class)));
		verify(file, never()).regenerateFrom(any());
		assertFalse(MainController.isSuppressionMode());
	}
}
