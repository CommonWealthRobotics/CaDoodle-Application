package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.SplashManager;

class PaletteLoadSessionTest {
	@TempDir
	Path cache;

	@Test
	void switchingMenusLetsCurrentFactoryFinishSavingWithoutInterrupting() throws Exception {
		BlockingQueue<Runnable> fx = new LinkedBlockingQueue<>();
		BlockingQueue<Throwable> errors = new LinkedBlockingQueue<>();
		PaletteLoadSession loader = new PaletteLoadSession(fx::add, errors::add);
		List<String> visible = new ArrayList<>();
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch finished = new CountDownLatch(1);
		CountDownLatch latestReady = new CountDownLatch(1);
		AtomicBoolean interrupted = new AtomicBoolean();
		AtomicInteger oldNext = new AtomicInteger();
		Path saved = cache.resolve("finished-preview.png");
		loader.start(visible::clear, load -> {
			try {
				load.build(() -> {
					entered.countDown();
					try {
						release.await();
					} catch (InterruptedException failure) {
						interrupted.set(true);
						throw failure;
					}
					Files.write(saved, "completed cache".getBytes(StandardCharsets.UTF_8));
					return "old";
				}, visible::add);
				load.build(() -> {
					oldNext.incrementAndGet();
					return "old next";
				}, visible::add);
			} finally {
				finished.countDown();
			}
		});
		try {
			await(entered);
			loader.start(visible::clear, load -> {
				load.build(() -> "new", visible::add);
				latestReady.countDown();
			});
			await(latestReady);
			drain(fx);
			assertEquals(Arrays.asList("new"), visible);
		} finally {
			release.countDown();
			await(finished);
		}
		drain(fx);
		assertFalse(interrupted.get(), "Switching menus must let the current cache generation finish");
		assertArrayEquals("completed cache".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(saved));
		assertEquals(0, oldNext.get());
		assertEquals(Arrays.asList("new"), visible);
		assertTrue(errors.isEmpty());
	}

	@Test
	void blockedObsoleteResourceDoesNotDelayAnyNewSelection() throws Exception {
		for (String selection : Arrays.asList("category", "search", "MyDoodles")) {
			BlockingQueue<Runnable> fx = new LinkedBlockingQueue<>();
			List<String> visible = new ArrayList<>();
			BlockingQueue<Throwable> errors = new LinkedBlockingQueue<>();
			PaletteLoadSession loader = new PaletteLoadSession(fx::add, errors::add);
			CountDownLatch entered = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			CountDownLatch oldFinished = new CountDownLatch(1);
			CountDownLatch newFinished = new CountDownLatch(1);
			AtomicInteger obsoleteConstructions = new AtomicInteger();
			loader.start(visible::clear, load -> {
				try {
					load.build(() -> {
						entered.countDown();
						awaitIgnoringInterrupt(release);
						return "obsolete";
					}, visible::add);
					load.build(() -> {
						obsoleteConstructions.incrementAndGet();
						return "must not build";
					}, visible::add);
				} finally {
					oldFinished.countDown();
				}
			});
			try {
				await(entered);
				loader.start(visible::clear, load -> {
					load.build(() -> selection, visible::add);
					newFinished.countDown();
				});
				await(newFinished);
				drain(fx);
				assertEquals(Arrays.asList(selection), visible);
			} finally {
				release.countDown();
				await(oldFinished);
			}
			drain(fx);
			assertEquals(Arrays.asList(selection), visible);
			assertEquals(0, obsoleteConstructions.get());
			assertTrue(errors.isEmpty());
		}
	}

	@Test
	void rapidSwitchesDiscardQueuedClearsPublicationsAndCompletionCallbacks() throws Exception {
		BlockingQueue<Runnable> fx = new LinkedBlockingQueue<>();
		BlockingQueue<Throwable> errors = new LinkedBlockingQueue<>();
		PaletteLoadSession loader = new PaletteLoadSession(fx::add, errors::add);
		List<Integer> visible = new ArrayList<>();
		AtomicInteger completions = new AtomicInteger();
		for (int i = 0; i < 30; i++) {
			final int value = i;
			CountDownLatch queued = new CountDownLatch(1);
			loader.start(visible::clear, load -> {
				load.build(() -> value, visible::add);
				load.publish(completions::incrementAndGet);
				queued.countDown();
			});
			await(queued);
		}
		drain(fx);
		assertEquals(Arrays.asList(29), visible);
		assertEquals(1, completions.get());
		assertTrue(errors.isEmpty());
	}

	@Test
	void workerAndPublicationFailuresDoNotPreventRecovery() throws Exception {
		BlockingQueue<Runnable> fx = new LinkedBlockingQueue<>();
		BlockingQueue<Throwable> errors = new LinkedBlockingQueue<>();
		PaletteLoadSession loader = new PaletteLoadSession(fx::add, errors::add);
		loader.start(() -> {
		}, load -> load.build(() -> {
			throw new IllegalStateException("resource failure");
		}, ignored -> fail("failed resource must not publish")));
		assertNotNull(errors.poll(10, TimeUnit.SECONDS));
		CountDownLatch queued = new CountDownLatch(1);
		loader.start(() -> {
		}, load -> {
			load.publish(() -> {
				throw new IllegalArgumentException("FX failure");
			});
			queued.countDown();
		});
		await(queued);
		drain(fx);
		assertNotNull(errors.poll());
		List<String> visible = new ArrayList<>();
		CountDownLatch recovered = new CountDownLatch(1);
		loader.start(visible::clear, load -> {
			load.build(() -> "recovered", visible::add);
			recovered.countDown();
		});
		await(recovered);
		drain(fx);
		assertEquals(Arrays.asList("recovered"), visible);
		assertTrue(errors.isEmpty());
	}

	@Test
	void workerAndFxLoadingAreSilentWithoutChangingSplashPolicies() throws Exception {
		BooleanSupplier open = SplashManager.getOpenPreventer();
		BooleanSupplier close = SplashManager.getClosePreventer();
		AtomicInteger policyCalls = new AtomicInteger();
		BlockingQueue<Runnable> fx = new LinkedBlockingQueue<>();
		BlockingQueue<Throwable> errors = new LinkedBlockingQueue<>();
		PaletteLoadSession loader = new PaletteLoadSession(fx::add, failure -> {
			attemptSplash();
			errors.add(failure);
		});
		BooleanSupplier policy = () -> {
			policyCalls.incrementAndGet();
			return true;
		};
		try {
			SplashManager.setOpenPreventer(policy);
			SplashManager.setClosePreventer(policy);
			CountDownLatch queued = new CountDownLatch(1);
			loader.start(PaletteLoadSessionTest::attemptSplash, load -> {
				load.build(() -> {
					attemptSplash();
					return "preview";
				}, ignored -> attemptSplash());
				queued.countDown();
			});
			await(queued);
			drain(fx);
			assertTrue(errors.isEmpty());
			loader.start(() -> {
			}, load -> {
				throw new IllegalStateException("worker failure");
			});
			assertNotNull(errors.poll(10, TimeUnit.SECONDS));
			CountDownLatch failureQueued = new CountDownLatch(1);
			loader.start(() -> {
			}, load -> {
				load.publish(() -> {
					throw new IllegalStateException("publication failure");
				});
				failureQueued.countDown();
			});
			await(failureQueued);
			drain(fx);
			assertNotNull(errors.poll());
			assertEquals(0, policyCalls.get());
			assertSame(policy, SplashManager.getOpenPreventer());
			assertSame(policy, SplashManager.getClosePreventer());
			SplashManager.renderSplashFrame(50, "later user operation");
			assertEquals(1, policyCalls.get());
		} finally {
			SplashManager.setOpenPreventer(open);
			SplashManager.setClosePreventer(close);
		}
	}

	private static void attemptSplash() {
		SplashManager.renderSplashFrame(50, "palette preview");
		SplashManager.onLogUpdate("palette preview");
		SplashManager.closeSplash();
	}

	private static void drain(BlockingQueue<Runnable> fx) {
		Runnable action;
		while ((action = fx.poll()) != null)
			action.run();
	}

	private static void await(CountDownLatch latch) throws InterruptedException {
		assertTrue(latch.await(10, TimeUnit.SECONDS), "worker did not reach checkpoint");
	}

	private static void awaitIgnoringInterrupt(CountDownLatch latch) {
		boolean interrupted = false;
		for (;;) {
			try {
				latch.await();
				break;
			} catch (InterruptedException expected) {
				interrupted = true;
			}
		}
		if (interrupted)
			Thread.currentThread().interrupt();
	}
}
