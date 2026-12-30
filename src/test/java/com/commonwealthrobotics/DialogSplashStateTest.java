package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.PsudoSplash;

import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.stage.Stage;

class DialogSplashStateTest {
	@Test
	@Disabled("Opens a splash window")
	void staysHiddenWhileModalDialogProcessesQueuedEvents() throws Exception {
		new JFXPanel();
		Platform.setImplicitExit(false);
		AtomicReference<DialogSplashState> suspension = new AtomicReference<>();
		try {
			onFx(PsudoSplash::get);
			onFx(() -> {
				assertTrue(PsudoSplash.isVisibleSplash());
				suspension.set(DialogSplashState.suspend());
			});
			onFx(() -> assertFalse(PsudoSplash.isVisibleSplash()));
		} finally {
			onFx(() -> {
				if (suspension.get() != null)
					suspension.get().close();
				SplashManager.closeSplashOnFailure();
			});
		}
	}

	@Test
	@Disabled("Opens a splash window")
	void doesNotRestoreSplashDestroyedWhileDialogWasOpen() throws Exception {
		new JFXPanel();
		Platform.setImplicitExit(false);
		BooleanSupplier originalOpen = SplashManager.getOpenPreventer();
		BooleanSupplier originalClose = SplashManager.getClosePreventer();
		try {
			onFx(PsudoSplash::get);
			onFx(() -> {
				Stage splash = PsudoSplash.get().getPopupStage();
				assertTrue(splash.isShowing());
				try (DialogSplashState state = DialogSplashState.suspend()) {
					assertFalse(splash.isShowing());
					SplashManager.closeSplashOnFailure();
				}
				assertFalse(splash.isShowing());
				assertFalse(PsudoSplash.isInitialized());
				assertSame(originalOpen, SplashManager.getOpenPreventer());
				assertSame(originalClose, SplashManager.getClosePreventer());
			});
		} finally {
			onFx(SplashManager::closeSplashOnFailure);
			SplashManager.setOpenPreventer(originalOpen);
			SplashManager.setClosePreventer(originalClose);
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}

	@Test
	void restoresVisibleSplashAndPoliciesAfterEveryDialogOutcome() {
		for (boolean initiallyVisible : new boolean[]{true, false}) {
			for (boolean failure : new boolean[]{true, false}) {
				BooleanSupplier originalOpen = SplashManager.getOpenPreventer();
				BooleanSupplier originalClose = SplashManager.getClosePreventer();
				AtomicBoolean visible = new AtomicBoolean(initiallyVisible);
				try {
					try (DialogSplashState state = new DialogSplashState(initiallyVisible, () -> visible.set(false),
							() -> visible.set(true))) {
						assertFalse(visible.get());
						assertTrue(SplashManager.getOpenPreventer().getAsBoolean());
						assertTrue(SplashManager.getClosePreventer().getAsBoolean());
						if (failure)
							throw new IllegalStateException("dialog failure");
					} catch (IllegalStateException expected) {
						assertTrue(failure);
					}
					assertEquals(initiallyVisible, visible.get());
					assertSame(originalOpen, SplashManager.getOpenPreventer());
					assertSame(originalClose, SplashManager.getClosePreventer());
				} finally {
					SplashManager.setOpenPreventer(originalOpen);
					SplashManager.setClosePreventer(originalClose);
				}
			}
		}
	}
}
