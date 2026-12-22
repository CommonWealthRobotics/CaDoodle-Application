package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.PsudoSplash;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.SplashManager.OpenHold;
import com.neuronrobotics.bowlerstudio.SplashManager.SilentScope;

class SplashManagerScopeTest {
	private BooleanSupplier originalOpen;
	private BooleanSupplier originalClose;
	private final BooleanSupplier allowed = () -> false;

	@BeforeEach
	void savePolicies() {
		originalOpen = SplashManager.getOpenPreventer();
		originalClose = SplashManager.getClosePreventer();
		SplashManager.setOpenPreventer(allowed);
	}

	@AfterEach
	void restorePolicies() {
		SplashManager.setOpenPreventer(originalOpen);
		SplashManager.setClosePreventer(originalClose);
	}

	@Test
	void combinesDynamicConditionsWithExistingPolicy() {
		AtomicBoolean base = new AtomicBoolean(true);
		AtomicBoolean condition = new AtomicBoolean(false);
		BooleanSupplier policy = base::get;
		SplashManager.setOpenPreventer(policy);
		try (OpenHold hold = SplashManager.preventOpening(condition::get)) {
			assertTrue(SplashManager.isOpeningPrevented());
			base.set(false);
			assertFalse(SplashManager.isOpeningPrevented());
			condition.set(true);
			assertTrue(SplashManager.isOpeningPrevented());
			condition.set(false);
			assertFalse(SplashManager.isOpeningPrevented());
		}
		assertSame(policy, SplashManager.getOpenPreventer());
	}

	@Test
	void releasesNestedHoldsInEitherOrder() {
		for (boolean outerFirst : new boolean[]{false, true}) {
			try (OpenHold outer = SplashManager.preventOpening(() -> true);
					OpenHold inner = SplashManager.preventOpening(() -> true)) {
				OpenHold first = outerFirst ? outer : inner;
				OpenHold last = outerFirst ? inner : outer;
				first.close();
				first.close();
				assertTrue(SplashManager.isOpeningPrevented());
				last.close();
				assertFalse(SplashManager.isOpeningPrevented());
				assertSame(allowed, SplashManager.getOpenPreventer());
			}
		}
	}

	@Test
	void closingUnderDialogOverrideDoesNotResurrectReleasedHolds() {
		try (OpenHold outer = SplashManager.preventOpening(() -> true);
				OpenHold inner = SplashManager.preventOpening(() -> true)) {
			try (DialogSplashState dialog = new DialogSplashState(false, () -> {
			}, () -> {
			})) {
				BooleanSupplier override = SplashManager.getOpenPreventer();
				outer.close();
				inner.close();
				assertSame(override, SplashManager.getOpenPreventer());
				assertTrue(SplashManager.isOpeningPrevented());
			}
			assertSame(allowed, SplashManager.getOpenPreventer());
		}
	}

	@Test
	void dialogRestoresStillActiveHoldByIdentity() {
		try (OpenHold hold = SplashManager.preventOpening(() -> false)) {
			try (DialogSplashState dialog = new DialogSplashState(false, () -> {
			}, () -> {
			})) {
				assertTrue(SplashManager.isOpeningPrevented());
			}
			assertSame(hold, SplashManager.getOpenPreventer());
			assertFalse(SplashManager.isOpeningPrevented());
		}
	}

	@Test
	void rejectsNullWithoutChangingPolicy() {
		assertThrows(NullPointerException.class, () -> SplashManager.preventOpening(null));
		assertThrows(NullPointerException.class, () -> SplashManager.setOpenPreventer(null));
		assertSame(allowed, SplashManager.getOpenPreventer());
	}

	@Test
	void silentScopesNestAndCloseInEitherOrderWithoutChangingPolicies() {
		for (boolean outerFirst : new boolean[]{false, true}) {
			try (SilentScope outer = SplashManager.suppressForCurrentThread();
					SilentScope inner = SplashManager.suppressForCurrentThread()) {
				SilentScope first = outerFirst ? outer : inner;
				SilentScope last = outerFirst ? inner : outer;
				assertTrue(SplashManager.isOpeningPrevented());
				assertSame(allowed, SplashManager.getOpenPreventer());
				assertSame(originalClose, SplashManager.getClosePreventer());
				first.close();
				first.close();
				assertTrue(SplashManager.isOpeningPrevented());
				last.close();
				assertFalse(SplashManager.isOpeningPrevented());
			}
		}
	}

	@Test
	void silenceDoesNotLeakToOtherThreadsAndRejectsForeignClose() throws Exception {
		try (SilentScope scope = SplashManager.suppressForCurrentThread()) {
			onWorker(() -> {
				assertFalse(SplashManager.isOpeningPrevented());
				assertThrows(IllegalStateException.class, scope::close);
				try (SilentScope workerScope = SplashManager.suppressForCurrentThread()) {
					assertTrue(SplashManager.isOpeningPrevented());
				}
				assertFalse(SplashManager.isOpeningPrevented());
			});
			assertTrue(SplashManager.isOpeningPrevented());
		}
		assertFalse(SplashManager.isOpeningPrevented());
	}

	@Test
	void openingHoldsCanBeReleasedFromAnotherThread() throws Exception {
		try (OpenHold hold = SplashManager.preventOpening(() -> true)) {
			onWorker(hold::close);
			assertSame(allowed, SplashManager.getOpenPreventer());
		}
	}

	@Test
	void exceptionUnwindsSilence() {
		assertThrows(IllegalArgumentException.class, () -> {
			try (SilentScope scope = SplashManager.suppressForCurrentThread()) {
				throw new IllegalArgumentException("test failure");
			}
		});
		assertFalse(SplashManager.isOpeningPrevented());
	}

	@Test
	void suppressedEmissionsDoNotInitializeSplashOrEvaluateGlobalPolicies() {
		boolean initialized = PsudoSplash.isInitialized();
		BooleanSupplier unexpected = () -> {
			throw new AssertionError("global policy evaluated");
		};
		SplashManager.setOpenPreventer(unexpected);
		SplashManager.setClosePreventer(unexpected);
		try (SilentScope scope = SplashManager.suppressForCurrentThread()) {
			SplashManager.renderSplashFrame(10, "silent resource");
			SplashManager.onLogUpdate("silent log");
			SplashManager.closeSplash();
			SplashManager.closeSplashOnFailure();
			assertEquals(initialized, PsudoSplash.isInitialized());
		}
	}

	private static void onWorker(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Thread worker = new Thread(task, "splash-scope-test");
		worker.start();
		task.get(10, TimeUnit.SECONDS);
		worker.join();
	}
}
