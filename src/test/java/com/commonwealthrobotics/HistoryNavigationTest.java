package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class HistoryNavigationTest {
	@Test
	void queuedUndoRedoAndAbsoluteJumpsKeepRequestOrder() {
		CaDoodleFile file = readyFile();
		AtomicReference<Integer> cursor = new AtomicReference<>(5);
		doAnswer(call -> {
			cursor.set(cursor.get() - 1);
			return null;
		}).when(file).back();
		doAnswer(call -> {
			cursor.set(cursor.get() + 1);
			return null;
		}).when(file).forward();
		doAnswer(call -> {
			cursor.set((Integer) call.getArguments()[0] + 1);
			return null;
		}).when(file).moveToOpIndex(anyInt());
		Queue<Runnable> pending = new ArrayDeque<>();
		List<Integer> observed = new ArrayList<>();
		HistoryNavigation navigation = new HistoryNavigation(() -> Optional.of(file), pending::add,
				failure -> fail(failure));
		navigation.submit(current -> {
			current.back();
			observed.add(cursor.get());
		});
		navigation.submit(current -> {
			current.moveToOpIndex(0);
			observed.add(cursor.get());
		});
		navigation.submit(current -> {
			current.forward();
			observed.add(cursor.get());
		});
		navigation.submit(current -> {
			current.moveToOpIndex(4);
			observed.add(cursor.get());
		});
		assertTrue(observed.isEmpty());
		while (!pending.isEmpty())
			pending.remove().run();
		assertEquals(Arrays.asList(4, 1, 2, 5), observed);
	}

	@Test
	void queuedRequestsNeverNavigateAReplacementProjectOrRunDuringModeling() {
		CaDoodleFile first = readyFile(), second = readyFile();
		AtomicReference<Optional<CaDoodleFile>> active = new AtomicReference<>(Optional.of(first));
		Queue<Runnable> pending = new ArrayDeque<>();
		HistoryNavigation navigation = new HistoryNavigation(active::get, pending::add, failure -> fail(failure));
		navigation.submit(CaDoodleFile::back);
		active.set(Optional.of(second));
		pending.remove().run();
		verify(first, never()).back();
		verify(second, never()).back();
		when(second.isOperationRunning()).thenReturn(true);
		navigation.submit(CaDoodleFile::back);
		assertTrue(pending.isEmpty());
		when(second.isOperationRunning()).thenReturn(false);
		navigation.submit(CaDoodleFile::back);
		when(second.isRegenerating()).thenReturn(true);
		pending.remove().run();
		verify(second, never()).back();
		active.set(Optional.empty());
		navigation.submit(CaDoodleFile::forward);
		assertTrue(pending.isEmpty());
	}

	@Test
	void aFailedRequestDoesNotDiscardTheFollowingRequest() {
		CaDoodleFile file = readyFile();
		Queue<Runnable> pending = new ArrayDeque<>();
		List<Throwable> failures = new ArrayList<>();
		HistoryNavigation navigation = new HistoryNavigation(() -> Optional.of(file), pending::add, failures::add);
		IllegalStateException expected = new IllegalStateException("navigation failed");
		navigation.submit(current -> {
			throw expected;
		});
		navigation.submit(CaDoodleFile::back);
		while (!pending.isEmpty())
			pending.remove().run();
		assertEquals(Arrays.asList(expected), failures);
		verify(file).back();
	}

	@Test
	void realQueueKeepsFollowingRequestsBehindASlowUndo() throws Exception {
		CaDoodleFile file = readyFile();
		HistoryNavigation navigation = new HistoryNavigation(() -> Optional.of(file));
		CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1),
				finished = new CountDownLatch(1);
		List<Integer> events = new ArrayList<>();
		try {
			navigation.submit(current -> {
				started.countDown();
				await(release);
				events.add(1);
			});
			assertTrue(started.await(10, TimeUnit.SECONDS));
			navigation.submit(current -> {
				events.add(2);
				finished.countDown();
			});
			assertEquals(1, finished.getCount());
		} finally {
			release.countDown();
		}
		assertTrue(finished.await(10, TimeUnit.SECONDS));
		assertEquals(Arrays.asList(1, 2), events);
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue(latch.await(10, TimeUnit.SECONDS));
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new AssertionError(interrupted);
		}
	}

	private static CaDoodleFile readyFile() {
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(file.isInitialized()).thenReturn(true);
		return file;
	}
}
