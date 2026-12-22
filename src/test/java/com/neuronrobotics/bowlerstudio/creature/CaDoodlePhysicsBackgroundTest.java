package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.ResourceBundle;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsManager;
import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsManager.State;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

class CaDoodlePhysicsBackgroundTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void startReturnsToFxWhileManagerIsBlocked() throws Exception {
		CaDoodlePhysicsManager manager = mock(CaDoodlePhysicsManager.class);
		when(manager.getCleanupCompletion()).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(null));
		when(manager.getState()).thenReturn(State.STOPPED);
		Gate startup = new Gate();
		doAnswer(invocation -> {
			startup.block();
			return null;
		}).when(manager).start();
		CaDoodlePhysicsControls controls = callOnFx(() -> new CaDoodlePhysicsControls(manager, resources()));
		FutureTask<Void> fire = new FutureTask<>(() -> ((Button) controls.getChildren().get(0)).fire(), null);
		Platform.runLater(fire);
		try {
			startup.awaitEntered();
			fire.get(2, TimeUnit.SECONDS);
		} finally {
			startup.release();
			controls.close();
		}
	}

	@Test
	void queuedStartIsBusyImmediatelyAndStopRetainsOwnershipUntilItReturns() throws Exception {
		Fixture f = new Fixture();
		Gate queue = new Gate();
		Gate startup = new Gate();
		Gate stopping = new Gate();
		f.commands.execute(queue::block);
		queue.awaitEntered();
		doAnswer(invocation -> {
			f.record("start");
			startup.block();
			f.state(State.RUNNING);
			return null;
		}).when(f.manager).start();
		doAnswer(invocation -> {
			f.record("stop");
			f.state(State.STOPPED);
			stopping.block();
			return null;
		}).when(f.manager).stop();
		try {
			onFx(() -> {
				assertTrue(f.activeEvents.isEmpty());
				f.start.fire();
				assertEquals(Arrays.asList(true), f.activeEvents);
				assertTrue(f.start.isDisabled());
				assertFalse(f.stop.isDisabled());
				verify(f.manager, never()).start();
			});
			queue.release();
			startup.awaitEntered();
			onFx(() -> {
				f.stop.fire();
				assertTrue(f.start.isDisabled());
				assertTrue(f.stop.isDisabled());
				assertEquals(Arrays.asList(true), f.activeEvents);
			});
			verify(f.manager, never()).stop();
			startup.release();
			stopping.awaitEntered();
			onFx(() -> {
				assertEquals(Arrays.asList(true), f.activeEvents);
				assertTrue(f.start.isDisabled());
				assertTrue(f.stop.isDisabled());
			});
			stopping.release();
			f.drain();
			onFx(() -> {
				assertEquals(Arrays.asList(true, false), f.activeEvents);
				assertFalse(f.start.isDisabled());
				assertTrue(f.stop.isDisabled());
			});
			assertEquals(Arrays.asList("start", "stop"), f.actions);
		} finally {
			queue.release();
			startup.release();
			stopping.release();
			f.close();
		}
	}

	@Test
	void pauseStepResumeAndStopRunOffFxInOrderOnOneWorker() throws Exception {
		Fixture f = new Fixture();
		f.action("start", State.RUNNING);
		f.action("pause", State.PAUSED);
		f.action("step", State.PAUSED);
		f.action("resume", State.RUNNING);
		f.action("stop", State.STOPPED);
		try {
			f.fireAndDrain(f.start);
			f.fireAndDrain(f.pause);
			onFx(() -> {
				assertFalse(f.step.isDisabled());
				assertFalse(f.start.isDisabled());
				assertEquals(Arrays.asList(true), f.activeEvents);
			});
			f.fireAndDrain(f.step);
			f.fireAndDrain(f.start);
			f.fireAndDrain(f.stop);
			assertEquals(Arrays.asList("start", "pause", "step", "resume", "stop"), f.actions);
			onFx(() -> assertEquals(Arrays.asList(true, false), f.activeEvents));
		} finally {
			f.close();
		}
	}

	@Test
	void closeQueuesBehindBlockedStartWithoutUnlockingOrLeakingExecutor() throws Exception {
		Fixture f = new Fixture();
		Gate startup = new Gate();
		Gate closing = new Gate();
		doAnswer(invocation -> {
			f.record("start");
			startup.block();
			f.state(State.RUNNING);
			return null;
		}).when(f.manager).start();
		doAnswer(invocation -> {
			f.record("close");
			closing.block();
			return null;
		}).when(f.manager).close();
		try {
			onFx(f.start::fire);
			startup.awaitEntered();
			onFx(() -> {
				f.controls.close();
				f.controls.close();
				f.controls.stop();
				assertTrue(f.controls.isDisabled());
				assertEquals(Arrays.asList(true), f.activeEvents);
			});
			verify(f.manager, never()).close();
			startup.release();
			closing.awaitEntered();
			onFx(() -> assertEquals(Arrays.asList(true), f.activeEvents));
			closing.release();
			assertTrue(f.commands.awaitTermination(10, TimeUnit.SECONDS));
			onFx(() -> assertEquals(Arrays.asList(true, false), f.activeEvents));
			verify(f.manager).removeListener(f.listener.get());
			verify(f.manager).close();
			verify(f.manager, never()).stop();
			assertEquals(Arrays.asList("start", "close"), f.actions);
		} finally {
			startup.release();
			closing.release();
			f.close();
		}
	}

	@Test
	void oldErrorCallbackCannotUnlockOrShowFailureDuringRestart() throws Exception {
		Fixture f = new Fixture();
		Gate startup = new Gate();
		doAnswer(invocation -> {
			startup.block();
			f.state(State.RUNNING);
			return null;
		}).when(f.manager).start();
		try {
			onFx(() -> f.state(State.ERROR));
			onFx(() -> {
				FutureTask<Void> oldCallback = new FutureTask<>(() -> {
					f.listener.get().onStateChanged(State.ERROR);
					f.listener.get().onError(new IllegalStateException("previous session"));
				}, null);
				Thread callback = new Thread(oldCallback);
				callback.start();
				try {
					oldCallback.get(10, TimeUnit.SECONDS);
				} catch (Exception failure) {
					throw new AssertionError(failure);
				}
				f.start.fire();
			});
			startup.awaitEntered();
			onFx(() -> {
				assertEquals(Arrays.asList(true), f.activeEvents);
				assertFalse(f.error.isVisible());
				assertTrue(f.start.isDisabled());
				assertFalse(f.stop.isDisabled());
			});
			startup.release();
			f.drain();
			onFx(() -> {
				assertEquals(Arrays.asList(true), f.activeEvents);
				assertFalse(f.error.isVisible());
				assertFalse(f.pause.isDisabled());
			});
		} finally {
			startup.release();
			f.close();
		}
	}

	private static final class Gate {
		private final CountDownLatch entered = new CountDownLatch(1);
		private final CountDownLatch released = new CountDownLatch(1);

		void block() {
			entered.countDown();
			try {
				assertTrue(released.await(10, TimeUnit.SECONDS));
			} catch (InterruptedException failure) {
				Thread.currentThread().interrupt();
				throw new AssertionError(failure);
			}
		}

		void awaitEntered() throws Exception {
			assertTrue(entered.await(10, TimeUnit.SECONDS));
		}

		void release() {
			released.countDown();
		}
	}

	private static final class Fixture implements AutoCloseable {
		final CaDoodlePhysicsManager manager = mock(CaDoodlePhysicsManager.class);
		final AtomicReference<State> state = new AtomicReference<>(State.STOPPED);
		final AtomicReference<CaDoodlePhysicsManager.Listener> listener = new AtomicReference<>();
		final AtomicReference<Thread> worker = new AtomicReference<>();
		final ExecutorService commands = Executors.newSingleThreadExecutor(action -> {
			Thread thread = new Thread(action, "physics-controls-test");
			thread.setDaemon(true);
			return thread;
		});
		final List<Boolean> activeEvents = new ArrayList<>();
		final List<String> actions = Collections.synchronizedList(new ArrayList<>());
		final CaDoodlePhysicsControls controls;
		final Button start;
		final Button pause;
		final Button step;
		final Button stop;
		final Label error;

		Fixture() throws Exception {
			when(manager.getCleanupCompletion()).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(null));
            when(manager.getState()).thenAnswer(invocation -> state.get());
            doAnswer(invocation -> {
                listener.set((CaDoodlePhysicsManager.Listener) invocation.getArguments()[0]);
                return null;
            }).when(manager).addListener(any(CaDoodlePhysicsManager.Listener.class));
            controls = callOnFx(() -> new CaDoodlePhysicsControls(manager, resources(), commands));
            start = (Button) controls.getChildren().get(0);
            pause = (Button) controls.getChildren().get(1);
            step = (Button) controls.getChildren().get(2);
            stop = (Button) controls.getChildren().get(3);
            error = (Label) controls.getChildren().get(5);
            onFx(() -> controls.setSessionActiveListener(active -> {
                assertTrue(Platform.isFxApplicationThread());
                activeEvents.add(active);
            }));
        }

		void state(State next) {
			state.set(next);
			listener.get().onStateChanged(next);
		}

		void record(String action) {
			assertFalse(Platform.isFxApplicationThread());
			worker.compareAndSet(null, Thread.currentThread());
			assertSame(worker.get(), Thread.currentThread());
			actions.add(action);
		}

		void action(String name, State next) {
			org.mockito.stubbing.Answer<Object> answer = invocation -> {
				record(name);
				state(next);
				return null;
			};
			switch (name) {
				case "start" :
					doAnswer(answer).when(manager).start();
					break;
				case "pause" :
					doAnswer(answer).when(manager).pause();
					break;
				case "step" :
					doAnswer(answer).when(manager).step();
					break;
				case "resume" :
					doAnswer(answer).when(manager).resume();
					break;
				case "stop" :
					doAnswer(answer).when(manager).stop();
					break;
				default :
					throw new IllegalArgumentException(name);
			}
		}

		void fireAndDrain(Button button) throws Exception {
			onFx(button::fire);
			drain();
		}

		void drain() throws Exception {
			commands.submit(() -> {
			}).get(10, TimeUnit.SECONDS);
			onFx(() -> {
			});
		}

		@Override
		public void close() throws Exception {
			onFx(controls::close);
			assertTrue(commands.awaitTermination(10, TimeUnit.SECONDS));
			onFx(() -> {
			});
		}
	}

	private static ResourceBundle resources() {
		return new ListResourceBundle() {
			@Override
			protected Object[][] getContents() {
				return new Object[][]{{"physics.start", "start"}, {"physics.resume", "resume"},
						{"physics.pause", "pause"}, {"physics.step", "step"}, {"physics.stop", "stop"},
						{"physics.status.stopped", "stopped"}, {"physics.status.starting", "starting"},
						{"physics.status.running", "running"}, {"physics.status.paused", "paused"},
						{"physics.status.error", "error"}, {"physics.error", "failure"}};
			}
		};
	}

	private static <T> T callOnFx(Callable<T> action) throws Exception {
		FutureTask<T> task = new FutureTask<>(action);
		Platform.runLater(task);
		return task.get(10, TimeUnit.SECONDS);
	}

	private static void onFx(Runnable action) throws Exception {
		callOnFx(() -> {
			action.run();
			return Boolean.TRUE;
		});
	}
}
