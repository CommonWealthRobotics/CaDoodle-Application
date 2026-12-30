package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.PsudoSplash;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.SplashManager.SilentScope;

import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.stage.Stage;

@Disabled("Opens a UI window")
class SplashManagerSilentUiTest {
	@Test
	void silentCallbacksCannotDismissForegroundSplashAndVisibilityStaysFactual() throws Exception {
		new JFXPanel();
		Platform.setImplicitExit(false);
		try {
			onFx(PsudoSplash::get);
			onFx(() -> {
				Stage stage = PsudoSplash.get().getPopupStage();
				assertTrue(stage.isShowing());
				try (SilentScope scope = SplashManager.suppressForCurrentThread()) {
					SplashManager.renderSplashFrame(50, "silent resource");
					SplashManager.onLogUpdate("silent log");
					SplashManager.closeSplash();
					SplashManager.closeSplashOnFailure();
					assertTrue(SplashManager.isVisibleSplash());
					assertTrue(PsudoSplash.isInitialized());
					assertSame(stage, PsudoSplash.get().getPopupStage());
				}
			});
			onFx(() -> assertTrue(SplashManager.isVisibleSplash()));
		} finally {
			onFx(SplashManager::closeSplashOnFailure);
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
