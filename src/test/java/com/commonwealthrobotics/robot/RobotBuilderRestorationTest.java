package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class RobotBuilderRestorationTest {
	@Test
	void runsEveryDocumentBuilderWithTheDocumentDatabaseDespiteIndividualFailure() throws Exception {
		CaDoodleFile file = mock(CaDoodleFile.class);
		CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
		MobileBaseBuilder first = mock(MobileBaseBuilder.class);
		MobileBaseBuilder second = mock(MobileBaseBuilder.class);
		HashMap<String, MobileBaseBuilder> builders = new HashMap<>();
		builders.put("first", first);
		builders.put("second", second);
		when(file.getRobots()).thenReturn(builders);
		when(file.getCsgDBinstance()).thenReturn(database);
		Exception failure = new Exception("builder failed");
		when(first.build(database)).thenThrow(failure);
		List<Exception> failures = new ArrayList<>();
		RobotBuilderRestoration.restore(file, Arrays.asList(first, second), () -> true, failures::add);
		verify(first).build(database);
		verify(second).build(database);
		assertEquals(Arrays.asList(failure), failures);
		verifyNoMoreInteractions(first, second);
	}

	@Test
	void selectionRestoreBuildsOnlyRequestedBuilderAndInvalidationStopsRemainingWork() throws Exception {
		CaDoodleFile file = mock(CaDoodleFile.class);
		MobileBaseBuilder first = mock(MobileBaseBuilder.class);
		MobileBaseBuilder second = mock(MobileBaseBuilder.class);
		HashMap<String, MobileBaseBuilder> builders = new HashMap<>();
		builders.put("first", first);
		builders.put("second", second);
		when(file.getRobots()).thenReturn(builders);
		AtomicBoolean valid = new AtomicBoolean(true);
		when(first.build(file.getCsgDBinstance())).thenAnswer(call -> {
			valid.set(false);
			return null;
		});
		RobotBuilderRestoration.restore(file, Arrays.asList(first, second), valid::get, error -> fail(error));
		verify(first).build(file.getCsgDBinstance());
		verifyZeroInteractions(second);
	}
}
