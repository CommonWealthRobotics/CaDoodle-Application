package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;

class BezierHandleControllersTest {
	private final BezierHandleControllers controllers = new BezierHandleControllers();

	private BezierHandleController add(String... names) {
		BezierLoftOperation operation = mock(BezierLoftOperation.class);
		when(operation.getNamesAddedInThisOperation()).thenReturn(Arrays.asList(names));
		BezierHandleController controller = mock(BezierHandleController.class);
		when(controller.getOperation()).thenReturn(operation);
		controllers.register(operation, () -> controller);
		return controller;
	}

	@Test
	void repeatedOperationUpdatesRefreshOneController() {
		BezierHandleController controller = add("solid", "hole");
		@SuppressWarnings("unchecked")
		Supplier<BezierHandleController> factory = mock(Supplier.class);
		controllers.register(controller.getOperation(), factory);
		verify(factory, never()).get();
		verify(controller).refresh();
		assertEquals(1, controllers.getControllers().size());
	}

	@Test
	void exactlyOneObjectSelectsOnlyItsOwningControllerIncludingHoleOutputs() {
		BezierHandleController first = add("solid", "hole"), second = add("other");
		List<CaDoodleOperation> applied = Arrays.asList(first.getOperation(), second.getOperation());
		controllers.select(Collections.singletonList("hole"), applied);
		verify(first).setDisplayObject("hole");
		verify(first).setSelected(true);
		verify(second).setSelected(false);
	}

	@Test
	void switchingContoursUpdatesTheDisplayedOutputWithoutChangingTheController() {
		BezierHandleController controller = add("solid", "hole");
		List<CaDoodleOperation> applied = Collections.singletonList(controller.getOperation());
		controllers.select(Collections.singletonList("solid"), applied);
		controllers.select(Collections.singletonList("hole"), applied);
		verify(controller).setDisplayObject("solid");
		verify(controller).setDisplayObject("hole");
		verify(controller, times(2)).setSelected(true);
	}

	@Test
	void multipleObjectsFromSameOperationStillHideAllControls() {
		BezierHandleController controller = add("solid", "hole");
		controllers.select(Arrays.asList("solid", "hole"), Collections.singletonList(controller.getOperation()));
		verify(controller).setSelected(false);
	}

	@Test
	void emptyUnrelatedAndUndoneSelectionsDoNotShowHandles() {
		BezierHandleController controller = add("solid");
		controllers.select(Collections.emptyList(), Collections.singletonList(controller.getOperation()));
		controllers.select(Collections.singletonList("box"), Collections.singletonList(controller.getOperation()));
		controllers.select(Collections.singletonList("solid"), Collections.emptyList());
		verify(controller, times(3)).setSelected(false);
		verify(controller, never()).setSelected(true);
	}

	@Test
	void ambiguousOwnershipNeverSelectsTwoControllers() {
		BezierHandleController first = add("shared"), second = add("shared");
		controllers.select(Collections.singletonList("shared"),
				Arrays.asList(first.getOperation(), second.getOperation()));
		verify(first).setSelected(false);
		verify(second).setSelected(false);
		verify(first, never()).setSelected(true);
		verify(second, never()).setSelected(true);
	}

	@Test
	void calibrationStandSelectsOnlyTheChildOwningTheOutput() {
		BezierHandleController first = add("firstSolid", "firstHole"), second = add("secondSolid");
		CalibrationStand stand = mock(CalibrationStand.class);
		doReturn(Arrays.asList(first.getOperation(), second.getOperation())).when(stand).getLofts();
		List<CaDoodleOperation> operations = Collections.singletonList(stand);
		assertSame(stand, BezierOperationOwnership.ownerOf(operations, first.getOperation()).get());
		assertSame(stand, BezierOperationOwnership.ownerOf(operations, second.getOperation()).get());
		controllers.retainOperations(operations);
		verify(first, never()).dispose();
		verify(second, never()).dispose();
		controllers.select(Collections.singletonList("firstHole"), operations);
		verify(first).setDisplayObject("firstHole");
		verify(first).setSelected(true);
		verify(second).setSelected(false);
		controllers.select(Collections.singletonList("firstHole"), Collections.emptyList());
		verify(first).setSelected(false);
	}

	@Test
	void removedOrReplacedCalibrationChildrenLoseOwnership() {
		BezierHandleController first = add("first"), second = add("second");
		CalibrationStand stand = mock(CalibrationStand.class);
		doReturn(Collections.singletonList(second.getOperation())).when(stand).getLofts();
		List<CaDoodleOperation> operations = Collections.singletonList(stand);
		assertFalse(BezierOperationOwnership.ownerOf(operations, first.getOperation()).isPresent());
		controllers.retainOperations(operations);
		verify(first).dispose();
		verify(second, never()).dispose();
		controllers.retainOperations(Collections.emptyList());
		verify(second).dispose();
	}

	@Test
	void deletedOperationsAndProjectChangesDisposeOwnedControllers() {
		BezierHandleController first = add("first"), second = add("second");
		controllers.retainOperations(Collections.singletonList(second.getOperation()));
		verify(first).dispose();
		verify(second, never()).dispose();
		assertEquals(Collections.singletonList(second), controllers.getControllers());
		controllers.clear();
		verify(second).dispose();
		assertTrue(controllers.getControllers().isEmpty());
	}
}
