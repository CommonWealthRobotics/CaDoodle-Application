package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class RobotBomViewModelTest {
	@TempDir
	Path directory;

	@Test
	void groupsByTypeSizeAndScriptAndCalculatesExactDecimalTotals() throws Exception {
		VitaminBomManager manager = mock(VitaminBomManager.class);
		when(manager.getVitamins()).thenReturn(Arrays.asList(vitamin("a", "motor", "small", false),
				vitamin("b", "motor", "small", false), vitamin("c", "bearing", "large", false)));
		when(manager.getConfiguration("a")).thenReturn(Collections.singletonMap("price", "0.10"));
		when(manager.getConfiguration("c")).thenReturn(Collections.singletonMap("price", 1.005));
		RobotBomViewModel model = RobotBomViewModel.load(manager, failure -> fail(failure));
		assertEquals(2, model.rows.size());
		assertEquals("bearing", model.rows.get(0).type);
		assertEquals(2, model.rows.get(1).quantity);
		assertEquals(new BigDecimal("0.20"), model.rows.get(1).lineTotal.get());
		assertEquals(new BigDecimal("1.205"), model.grandTotal.get());
		verify(manager, times(1)).getConfiguration("a");
		verify(manager, never()).getConfiguration("b");
		assertThrows(UnsupportedOperationException.class, () -> model.rows.clear());
	}

	@Test
	void structuredGroupingAvoidsDelimiterCollisionsAndSeparatesScripts() throws Exception {
		VitaminBomManager manager = mock(VitaminBomManager.class);
		when(manager.getVitamins()).thenReturn(Arrays.asList(vitamin("a", "a:b", "c", false),
				vitamin("b", "a", "b:c", false), vitamin("script", "a", "b:c", true)));
		when(manager.getConfiguration("a")).thenReturn(Collections.singletonMap("price", BigDecimal.ZERO));
		when(manager.getConfiguration("b")).thenReturn(Collections.singletonMap("price", 2));
		RobotBomViewModel model = RobotBomViewModel.load(manager, failure -> fail(failure));
		assertEquals(3, model.rows.size());
		assertEquals(new BigDecimal("2"), model.knownSubtotal);
		assertFalse(model.grandTotal.isPresent());
		verify(manager, never()).getConfiguration("script");
	}

	@Test
	void missingAndFailedPricesKeepRowsAndMarkTotalIncompleteInsteadOfInventingPrices() throws Exception {
		VitaminBomManager manager = mock(VitaminBomManager.class);
		when(manager.getVitamins()).thenReturn(Arrays.asList(vitamin("missing", "a", "x", false),
				vitamin("failed", "b", "x", false), vitamin("priced", "c", "x", false)));
		when(manager.getConfiguration("missing")).thenReturn(Collections.emptyMap());
		when(manager.getConfiguration("failed")).thenThrow(new IllegalStateException("Offline"));
		when(manager.getConfiguration("priced")).thenReturn(Collections.singletonMap("price", "5.25"));
		List<Exception> failures = new ArrayList<>();
		RobotBomViewModel model = RobotBomViewModel.load(manager, failures::add);
		assertEquals(3, model.rows.size());
		assertFalse(model.rows.get(0).unitPrice.isPresent());
		assertFalse(model.rows.get(1).lineTotal.isPresent());
		assertEquals(1, failures.size());
		assertFalse(model.grandTotal.isPresent());
		assertEquals(new BigDecimal("5.25"), model.knownSubtotal);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "NaN", "Infinity", "-0.01", "$2.00", "1,25", "free"})
	void invalidPriceIsExplicitlyMissing(String price) {
		assertFalse(RobotBomViewModel.price(price).isPresent());
	}

	@Test
	void acceptsDecimalNumberFormsAndZeroButRejectsNonNumericValues() {
		assertEquals(Optional.of(new BigDecimal("0.1")), RobotBomViewModel.price(0.1));
		assertEquals(Optional.of(new BigDecimal("0.0005")), RobotBomViewModel.price(" 5e-4 "));
		assertEquals(Optional.of(BigDecimal.ZERO), RobotBomViewModel.price(0));
		assertFalse(RobotBomViewModel.price(null).isPresent());
		assertFalse(RobotBomViewModel.price(true).isPresent());
		assertFalse(RobotBomViewModel.price(Double.NaN).isPresent());
		assertFalse(RobotBomViewModel.price(Double.POSITIVE_INFINITY).isPresent());
	}

	@Test
	void emptyBomHasZeroTotal() {
		RobotBomViewModel model = new RobotBomViewModel(Collections.emptyList());
		assertTrue(model.rows.isEmpty());
		assertEquals(Optional.of(BigDecimal.ZERO), model.grandTotal);
	}

	@Test
	void managerSnapshotIsDetachedAndCannotMutateStoredVitamins() {
		VitaminBomManager manager = new VitaminBomManager(directory.toFile());
		VitaminLocation original = vitamin("one", "motor", "small", false);
		manager.addVitamin(original, false);
		List<VitaminLocation> snapshot = manager.getVitamins();
		assertThrows(UnsupportedOperationException.class, snapshot::clear);
		snapshot.get(0).setName("changed");
		snapshot.get(0).getLocation().translateX(12);
		assertEquals("one", manager.getVitamins().get(0).getName());
		assertEquals(0, original.getLocation().getX(), 0.0);
		manager.clear();
		assertEquals(1, snapshot.size());
		assertTrue(manager.getVitamins().isEmpty());
	}

	private static VitaminLocation vitamin(String name, String type, String size, boolean script) {
		return new VitaminLocation(script, name, type, size, new TransformNR());
	}
}
