package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;

import eu.mihosoft.vrl.v3d.CSG;

class BezierParametricSourcesTest {
	private CalibrationStand stand(String... names) {
		CalibrationStand stand = mock(CalibrationStand.class);
		when(stand.getNamesAddedInThisOperation()).thenReturn(Arrays.asList(names));
		return stand;
	}

	private List<CSG> state(String name) {
		CSG shape = mock(CSG.class);
		when(shape.getName()).thenReturn(name);
		return Collections.singletonList(shape);
	}

	@Test
	void nonStandUpdateFindsAppliedStandWithAnyRemainingOutput() {
		CalibrationStand stand = stand("support", "solid", "hole");
		CaDoodleOperation event = mock(ModifyLimb.class);
		assertEquals(Collections.singletonList(stand),
				BezierParametricSources.indirectlyUpdated(Arrays.asList(stand, event), 2, state("hole"), event));
	}

	@Test
	void absentAndDeletedOutputsAreNotReconciled() {
		CalibrationStand stand = stand("solid");
		List<CaDoodleOperation> operations = Collections.singletonList(stand);
		assertTrue(BezierParametricSources.indirectlyUpdated(operations, 1, state("unrelated"), mock(ModifyLimb.class))
				.isEmpty());
		assertTrue(BezierParametricSources
				.indirectlyUpdated(operations, 1, Collections.emptyList(), mock(ModifyLimb.class)).isEmpty());
	}

	@Test
	void undoneAndFutureStandsAreExcludedEvenIfTheirNamesArePresent() {
		CalibrationStand applied = stand("solid"), future = stand("solid");
		List<CaDoodleOperation> operations = Arrays.asList(applied, future);
		CaDoodleOperation event = mock(ModifyLimb.class);
		assertEquals(Collections.singletonList(applied),
				BezierParametricSources.indirectlyUpdated(operations, 1, state("solid"), event));
		assertTrue(BezierParametricSources.indirectlyUpdated(operations, 0, state("solid"), event).isEmpty());
		assertEquals(Arrays.asList(applied, future),
				BezierParametricSources.indirectlyUpdated(operations, 10, state("solid"), event));
	}

	@Test
	void sourceIsExcludedAndRepeatedInstancesAreReconciledOnlyOnce() {
		CalibrationStand source = stand("solid"), indirect = stand("solid"), distinct = stand("solid");
		assertEquals(Arrays.asList(indirect, distinct), BezierParametricSources.indirectlyUpdated(
				Arrays.asList(source, indirect, indirect, source, distinct), 5, state("solid"), source));
	}
}
