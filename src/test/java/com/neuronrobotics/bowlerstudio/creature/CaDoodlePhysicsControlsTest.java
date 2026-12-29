package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ListResourceBundle;
import java.util.ResourceBundle;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsManager;
import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsManager.State;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;

class CaDoodlePhysicsControlsTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void buttonsFollowLifecycleAndStepOnlyWhilePaused() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			assertFalse(f.start.isDisabled());
			assertTrue(f.pause.isDisabled());
			assertTrue(f.step.isDisabled());
			assertTrue(f.stop.isDisabled());
			f.step.fire();
			verify(f.manager, never()).step();
			f.start.fire();
			verify(f.manager).start();
			f.state(State.STARTING);
			assertTrue(f.start.isDisabled());
			assertFalse(f.stop.isDisabled());
			f.state(State.RUNNING);
			assertFalse(f.pause.isDisabled());
			assertTrue(f.step.isDisabled());
			f.pause.fire();
			verify(f.manager).pause();
			f.state(State.PAUSED);
			assertFalse(f.start.isDisabled());
			assertFalse(f.step.isDisabled());
			assertTrue(f.pause.isDisabled());
			f.step.fire();
			verify(f.manager).step();
			f.start.fire();
			verify(f.manager).resume();
			f.stop.fire();
			verify(f.manager).stop();
			f.controls.close();
		});
	}

	@Test
	void startupFailureResetsAllButtonsAndAllowsRetryWithoutStop() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			doAnswer(invocation -> {
				f.state(State.ERROR);
				f.listener.onError(new IllegalStateException("engine creation failed"));
				return null;
			}).when(f.manager).start();
			f.start.fire();
			assertButtons(f, false, true, true, true);
			assertTrue(f.error.isVisible());
			assertRetryLifecycle(f);
			f.controls.close();
		});
	}

	@Test
	void initializationAndRuntimeFailureWaitForCleanupThenAllowRetry() throws Exception {
		for (State failingState : new State[]{State.STARTING, State.RUNNING}) {
			AtomicReference<Fixture> fixture = new AtomicReference<>();
			CompletableFuture<Void> cleanup = new CompletableFuture<>();
			AtomicReference<Boolean> sessionActive = new AtomicReference<>(false);
			onFx(() -> {
				Fixture f = new Fixture();
				fixture.set(f);
				f.controls.setSessionActiveListener(sessionActive::set);
				doAnswer(invocation -> {
					when(f.manager.getCleanupCompletion()).thenReturn(cleanup);
					f.state(failingState);
					return null;
				}).when(f.manager).start();
				f.start.fire();
				assertButtons(f, true, failingState != State.RUNNING, true, false);
			});
			Fixture f = fixture.get();
			onWorker(() -> {
				f.state(State.ERROR);
				f.listener.onError(new IllegalStateException("simulation failed"));
			});
			onFx(() -> {
				assertButtons(f, true, true, true, false);
				assertTrue(sessionActive.get());
				f.start.fire();
				verify(f.manager).start();
			});
			onWorker(() -> cleanup.complete(null));
			onFx(() -> {
				assertButtons(f, false, true, true, true);
				assertFalse(sessionActive.get());
				assertTrue(f.error.isVisible());
				assertRetryLifecycle(f);
				f.controls.close();
			});
		}
	}

	private static void assertRetryLifecycle(Fixture f) {
		verify(f.manager, never()).stop();
		doAnswer(invocation -> {
			f.state(State.STARTING);
			return null;
		}).when(f.manager).start();
		f.start.fire();
		verify(f.manager, times(2)).start();
		assertButtons(f, true, true, true, false);
		assertFalse(f.error.isVisible());
		f.state(State.RUNNING);
		assertButtons(f, true, false, true, false);
		f.pause.fire();
		verify(f.manager).pause();
		f.state(State.PAUSED);
		assertButtons(f, false, true, false, false);
		f.step.fire();
		verify(f.manager).step();
		f.start.fire();
		verify(f.manager).resume();
		f.state(State.RUNNING);
		assertButtons(f, true, false, true, false);
		f.stop.fire();
		verify(f.manager).stop();
		f.state(State.STOPPED);
		assertButtons(f, false, true, true, true);
	}

	private static void assertButtons(Fixture f, boolean startDisabled, boolean pauseDisabled, boolean stepDisabled,
			boolean stopDisabled) {
		assertEquals(startDisabled, f.start.isDisabled(), "Start availability");
		assertEquals(pauseDisabled, f.pause.isDisabled(), "Pause availability");
		assertEquals(stepDisabled, f.step.isDisabled(), "Step availability");
		assertEquals(stopDisabled, f.stop.isDisabled(), "Stop availability");
	}

	@Test
	void workerCallbacksUpdateFxAndShowLocalizedErrorWithoutExceptionDetails() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> fixture.set(new Fixture()));
		Fixture f = fixture.get();
		AtomicReference<Boolean> callbackOnFx = new AtomicReference<>(false);
		onFx(() -> f.status.textProperty()
				.addListener((observable, previous, next) -> callbackOnFx.set(Platform.isFxApplicationThread())));
		f.state(State.ERROR);
		f.listener.onError(new IllegalStateException("native implementation detail"));
		onFx(() -> {
			assertTrue(callbackOnFx.get());
			assertTrue(f.error.isVisible());
			assertEquals("translated failure", f.error.getText());
			assertFalse(f.start.isDisabled());
			f.state(State.STARTING);
			assertFalse(f.error.isVisible());
			f.controls.close();
		});
	}

	@Test
	void queuedRunningCallbackCannotOverwriteStoppedControls() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> {
			Fixture f = new Fixture();
			fixture.set(f);
			onWorker(() -> f.state(State.RUNNING));
			f.state(State.STOPPED);
		});
		onFx(() -> {
			Fixture f = fixture.get();
			assertFalse(f.start.isDisabled());
			assertTrue(f.pause.isDisabled());
			assertTrue(f.step.isDisabled());
			assertTrue(f.stop.isDisabled());
			assertEquals("stopped", f.status.getText());
			f.controls.close();
		});
	}

	@Test
	void queuedManagerErrorCannotReappearAfterRestart() throws Exception {
		for (State restartedState : new State[]{State.STARTING, State.RUNNING}) {
			AtomicReference<Fixture> fixture = new AtomicReference<>();
			onFx(() -> {
				Fixture f = new Fixture();
				fixture.set(f);
				f.state(State.ERROR);
				onWorker(() -> f.listener.onError(new IllegalStateException("previous session failed")));
				f.state(restartedState);
			});
			onFx(() -> {
				Fixture f = fixture.get();
				assertFalse(f.error.isVisible());
				assertFalse(f.error.isManaged());
				assertTrue(f.start.isDisabled());
				assertEquals(restartedState != State.RUNNING, f.pause.isDisabled());
				f.controls.close();
			});
		}
	}

	@Test
	void directActionFailureIsShownWithoutManagerErrorState() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			doThrow(new IllegalStateException("start failed")).when(f.manager).start();
			f.start.fire();
			assertTrue(f.error.isVisible());
			assertTrue(f.error.isManaged());
			assertEquals("translated failure", f.error.getText());
			f.controls.close();
		});
	}

	@Test
	void closeDetachesOnceAndIgnoresQueuedCallbacksAndFurtherCommands() throws Exception {
		AtomicReference<Fixture> fixture = new AtomicReference<>();
		onFx(() -> fixture.set(new Fixture()));
		Fixture f = fixture.get();
		f.controls.close();
		f.controls.close();
		f.controls.stop();
		f.listener.onStateChanged(State.RUNNING);
		onFx(() -> {
			verify(f.manager).removeListener(f.listener);
			verify(f.manager).close();
			verify(f.manager, never()).stop();
			assertTrue(f.controls.isDisabled());
			assertEquals("stopped", f.status.getText());
		});
	}

	@Test
	void iconsAreCssDrivenWithoutLegacyAssets() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			String[] actions = {"start", "pause", "step", "stop"};
			for (int index = 0; index < actions.length; index++) {
				Button button = (Button) f.controls.getChildren().get(index);
				ImageView icon = (ImageView) button.getGraphic();
				assertTrue(icon.getStyleClass().contains("physics-" + actions[index] + "-icon"));
				assertNull(icon.getImage());
			}
			f.controls.close();
		});
	}

	@Test
	void applicationStylesheetLoadsEveryControlImage() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			Scene scene = new Scene(f.controls);
			scene.getStylesheets()
					.add(getClass().getResource("/com/commonwealthrobotics/stylesheet.css").toExternalForm());
			f.controls.applyCss();
			for (Button button : new Button[]{f.start, f.pause, f.step, f.stop}) {
				ImageView icon = (ImageView) button.getGraphic();
				assertNotNull(icon.getImage());
				assertFalse(icon.getImage().isError());
			}
			f.controls.close();
		});
	}

	private static final class Fixture {
		final CaDoodlePhysicsManager manager = mock(CaDoodlePhysicsManager.class);
		final CaDoodlePhysicsControls controls;
		final CaDoodlePhysicsManager.Listener listener;
		final Button start;
		final Button pause;
		final Button step;
		final Button stop;
		final Label status;
		final Label error;

		Fixture() {
			when(manager.getCleanupCompletion()).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(null));
			when(manager.getState()).thenReturn(State.STOPPED);
			ResourceBundle resources = new ListResourceBundle() {
				@Override
				protected Object[][] getContents() {
					return new Object[][]{{"physics.start", "start"}, {"physics.resume", "resume"},
							{"physics.pause", "pause"}, {"physics.step", "step"}, {"physics.stop", "stop"},
							{"physics.status.stopped", "stopped"}, {"physics.status.starting", "starting"},
							{"physics.status.running", "running"}, {"physics.status.paused", "paused"},
							{"physics.status.error", "failed"}, {"physics.error", "translated failure"}};
				}
			};
			controls = new CaDoodlePhysicsControls(manager, resources, new DirectExecutor());
			ArgumentCaptor<CaDoodlePhysicsManager.Listener> captor = ArgumentCaptor.forClass(CaDoodlePhysicsManager.Listener.class);
			verify(manager).addListener(captor.capture());
			listener = captor.getValue();
			start = (Button) controls.getChildren().get(0);
			pause = (Button) controls.getChildren().get(1);
			step = (Button) controls.getChildren().get(2);
			stop = (Button) controls.getChildren().get(3);
			status = (Label) controls.getChildren().get(4);
			error = (Label) controls.getChildren().get(5);
		}

		void state(State state) {
			when(manager.getState()).thenReturn(state);
			listener.onStateChanged(state);
		}
	}

	private static final class DirectExecutor extends AbstractExecutorService {
		private boolean shutdown;

		@Override
		public void execute(Runnable action) {
			if (shutdown) {
				throw new java.util.concurrent.RejectedExecutionException();
			}
			action.run();
		}

		@Override
		public void shutdown() {
			shutdown = true;
		}

		@Override
		public List<Runnable> shutdownNow() {
			shutdown();
			return Collections.emptyList();
		}

		@Override
		public boolean isShutdown() {
			return shutdown;
		}

		@Override
		public boolean isTerminated() {
			return shutdown;
		}

		@Override
		public boolean awaitTermination(long timeout, TimeUnit unit) {
			return shutdown;
		}
	}

	private static void onWorker(Runnable action) {
		FutureTask<Void> task = new FutureTask<>(action, null);
		new Thread(task).start();
		try {
			task.get(10, TimeUnit.SECONDS);
		} catch (Exception failure) {
			throw new AssertionError("Worker callback failed", failure);
		}
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(10, TimeUnit.SECONDS);
	}
}
