package com.neuronrobotics.bowlerstudio.physics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class PhysicsCleanupCompletionTest {
	@Test
	void canceledStartupReturnsImmediatelyButCleanupFutureWaitsForNativeClose() throws Exception {
		Engine engine = new Engine();
		Manager manager = new Manager(engine);
		try {
			assertTrue(manager.getCleanupCompletion().isDone());
			manager.start();
			assertTrue(engine.entered.await(5, TimeUnit.SECONDS));
			manager.stop();
			assertEquals(CaDoodlePhysicsManager.State.STOPPED, manager.getState());
			assertTrue(engine.restored.get());
			assertFalse(engine.closed.get());
			assertFalse(manager.getCleanupCompletion().isDone());
			engine.release.countDown();
			manager.getCleanupCompletion().get(5, TimeUnit.SECONDS);
			assertTrue(engine.closed.get());
			assertFalse(engine.activated.get());
		} finally {
			engine.release.countDown();
			manager.close();
		}
	}

	@Test
	void closeDuringStartupKeepsCleanupObservableAfterManagerDisposal() throws Exception {
		Engine engine = new Engine();
		Manager manager = new Manager(engine);
		try {
			manager.start();
			assertTrue(engine.entered.await(5, TimeUnit.SECONDS));
			manager.close();
			assertFalse(manager.getCleanupCompletion().isDone());
			engine.release.countDown();
			manager.getCleanupCompletion().get(5, TimeUnit.SECONDS);
			assertTrue(engine.closed.get());
			assertTrue(engine.restored.get());
		} finally {
			engine.release.countDown();
			manager.close();
		}
	}

	private static final class Manager extends CaDoodlePhysicsManager {
		private final Engine engine;
		Manager(Engine engine) {
			super(mock(CaDoodleFile.class), null);
			this.engine = engine;
		}

		@Override
		protected Engine createEngine() {
			return engine;
		}

		@Override
		protected void runOnDisplayAndWait(Runnable action) {
			action.run();
		}
	}

	private static final class Engine implements CaDoodlePhysicsManager.Engine {
		final CountDownLatch entered = new CountDownLatch(1);
		final CountDownLatch release = new CountDownLatch(1);
		final AtomicBoolean closed = new AtomicBoolean();
		final AtomicBoolean restored = new AtomicBoolean();
		final AtomicBoolean activated = new AtomicBoolean();
		@Override
		public void initialize() throws Exception {
			entered.countDown();
			assertTrue(release.await(5, TimeUnit.SECONDS));
		}

		@Override
		public void activate() {
			activated.set(true);
		}

		@Override
		public void deactivate() {
		}

		@Override
		public void step(boolean forceDisplay) {
		}

		@Override
		public long timestepMillis() {
			return 1;
		}

		@Override
		public void close() {
			closed.set(true);
		}

		@Override
		public void restore() {
			restored.set(true);
		}
	}
}
