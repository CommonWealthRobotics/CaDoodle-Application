package com.commonwealthrobotics;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.GridPane;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;

import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.OperationResult;


/**
 * Controller for ChangeOptionsDialog.fxml.
 *
 * Usage: OperationResult result = ChangeOptionsController.show(ownerStage);
 */
public class ChangeOptionsController {

	// ── FXML-injected controls ────────────────────────────────────────────────

	@FXML
	private Button continueButton;
	@FXML
	private Button insertButton;
	@FXML
	private Button abortButton;
	@FXML
	private GridPane topLevel;
	// ── Internal state ────────────────────────────────────────────────────────

	/** Result written by button handlers; read back by show() after close. */
	private static OperationResult result = OperationResult.ABORT;

	/** The Stage that owns this controller – set by show() after load. */
	private static Stage stage;

	@FXML // This method is called by the FXMLLoader when initialization is complete
	void initialize() {
		ActiveProject.setStyleSheet(topLevel);

	}
	// ── FXML action handlers ──────────────────────────────────────────────────

	@FXML
	private void onContinue() {
		result = OperationResult.PRUNE;
		stage.close();
	}

	@FXML
	private void onInsert() {
		result = OperationResult.INSERT;
		stage.close();
	}

	@FXML
	private void onAbort() {
		result = OperationResult.ABORT;
		stage.close();
	}

	public static OperationResult launch() {
		AtomicReference<OperationResult> result = new AtomicReference<>(OperationResult.ABORT);
		CountDownLatch latch = new CountDownLatch(1);
		AtomicBoolean cancelled = new AtomicBoolean(false);
		AtomicReference<Stage> dialogStage = new AtomicReference<>();
		boolean completed = false;
		try {
			BowlerStudio.runLater(() -> {
				boolean dialogCompleted = false;
				try {
					if (cancelled.get())
						return;
					try (DialogSplashState splashState = DialogSplashState.suspend()) {
						ChangeOptionsController.result = OperationResult.ABORT;
						com.neuronrobotics.sdk.common.Log
								.debug("Resource URL: " + ProjectManager.class.getResource("ChangeOptionsDialog.fxml"));
						FXMLLoader loader = new FXMLLoader(
								SettingsManager.class.getClassLoader()
										.getResource("com/commonwealthrobotics/ChangeOptionsDialog.fxml"),
								ActiveProject.getLangaugePack());
						Parent root = loader.load();
						ChangeOptionsController controller = loader.getController();
						Stage stage = new Stage();
						dialogStage.set(stage);
						ChangeOptionsController.stage = stage;
						stage.setTitle("CaDoodle Settings");
						Scene scene = new Scene(root);
						stage.setScene(scene);
						stage.initModality(Modality.APPLICATION_MODAL);
						scene.setOnKeyPressed(event -> {
							switch (event.getCode()) {
								case C :
									controller.onContinue();
									break;
								case I :
									controller.onInsert();
									break;
								case A :
									controller.onAbort();
									break;
								default :
									break;
							}
						});
						stage.setOnShown(event -> {
							BowlerStudio.runLater(200, () -> {
								if (cancelled.get() || !stage.isShowing())
									return;
								stage.toFront();
								stage.requestFocus();
								controller.topLevel.requestFocus();
							});
						});
						if (cancelled.get())
							return;
						stage.showAndWait();
						result.set(ChangeOptionsController.result);
					}
					dialogCompleted = !cancelled.get();
				} catch (Exception e) {
					result.set(OperationResult.ABORT);
					com.neuronrobotics.sdk.common.Log.error(e);
				} finally {
					try {
						// Restore the helper first; it may reopen the splash.
						if (!dialogCompleted || cancelled.get())
							SplashManager.closeSplashOnFailure();
					} finally {
						latch.countDown();
					}
				}
			});
			latch.await();
			completed = true;
		} catch (InterruptedException e) {
			cancelled.set(true);
			Thread.currentThread().interrupt();
			BowlerStudio.runLater(() -> {
				Stage stage = dialogStage.get();
				if (stage != null)
					stage.close();
				if (latch.getCount() == 0)
					SplashManager.closeSplashOnFailure();
			});
		} finally {
			if (!completed && !cancelled.get())
				SplashManager.closeSplashOnFailure();
		}
		return cancelled.get() ? OperationResult.ABORT : result.get();
	}

}
