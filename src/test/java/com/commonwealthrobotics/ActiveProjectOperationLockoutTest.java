package com.commonwealthrobotics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.FailedToApplyOperation;

class ActiveProjectOperationLockoutTest {
	@Test
	void addLocksBeforeLaunchAndJoiningItsResultIncludesUnlock() throws Exception {
		ActiveProject project = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile file = mock(CaDoodleFile.class);
		CaDoodleOperation operation = mock(CaDoodleOperation.class);
		doReturn(file).when(project).get();
		CountDownLatch release = new CountDownLatch(1);
		Thread nativeWorker = worker(release, false);
		when(file.addOperation(operation)).thenAnswer(call -> {
			assertTrue(MainController.isSuppressionMode());
			nativeWorker.start();
			return nativeWorker;
		});
		Thread completion = null;
		try {
			completion = project.addOp(operation);
			assertTrue(MainController.isSuppressionMode());
			assertNotSame(nativeWorker, completion);
			release.countDown();
			join(completion);
			assertFalse(MainController.isSuppressionMode());
		} finally {
			release.countDown();
			if (completion != null)
				join(completion);
		}
	}

	@Test
	void synchronousLaunchFailureReleasesOnlyTheOperationLease() {
		ActiveProject project = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile file = mock(CaDoodleFile.class);
		CaDoodleOperation operation = mock(CaDoodleOperation.class);
		doReturn(file).when(project).get();
		RuntimeException failure = new IllegalStateException("launch failed");
		when(file.addOperation(operation)).thenAnswer(call -> {
			assertTrue(MainController.isSuppressionMode());
			throw failure;
		});
		assertSame(failure, assertThrows(RuntimeException.class, () -> project.addOp(operation)));
		assertFalse(MainController.isSuppressionMode());
		MainController.setSuppressionMode(true);
		try {
			assertSame(failure, assertThrows(RuntimeException.class, () -> project.addOp(operation)));
			assertTrue(MainController.isSuppressionMode());
		} finally {
			MainController.setSuppressionMode(false);
		}
	}

	@Test
	void sharedQueuedWorkerRetainsLockoutUntilBothCompletionScopesEnd() throws Exception {
		ActiveProject project = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile file = mock(CaDoodleFile.class);
		doReturn(file).when(project).get();
		CountDownLatch release = new CountDownLatch(1);
		Thread nativeWorker = worker(release, true);
		nativeWorker.start();
		when(file.addOperation(any(CaDoodleOperation.class))).thenReturn(nativeWorker);
		Thread first = project.addOp(mock(CaDoodleOperation.class));
		Thread second = project.addOp(mock(CaDoodleOperation.class));
		try {
			assertTrue(MainController.isSuppressionMode());
			release.countDown();
			join(first);
			join(second);
			assertFalse(MainController.isSuppressionMode());
		} finally {
			release.countDown();
			join(first);
			join(second);
		}
	}

	@Test
	void nullAndRejectedRegenerationsCannotLeaveTheInterfaceLocked() throws Exception {
		ActiveProject project = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile file = mock(CaDoodleFile.class);
		CaDoodleOperation operation = mock(CaDoodleOperation.class);
		doReturn(file).when(project).get();
		when(file.regenerateFrom(operation)).thenAnswer(call -> {
			assertTrue(MainController.isSuppressionMode());
			return null;
		});
		assertNull(project.regenerateFrom(operation));
		assertFalse(MainController.isSuppressionMode());
		doThrow(new FailedToApplyOperation("regeneration rejected")).when(file).regenerateFrom(operation);
		assertThrows(FailedToApplyOperation.class, () -> project.regenerateFrom(operation));
		assertFalse(MainController.isSuppressionMode());
		when(file.getOperations()).thenReturn(new ArrayList<>(Collections.singletonList(operation)));
		assertThrows(FailedToApplyOperation.class, project::regenerateAll);
		assertFalse(MainController.isSuppressionMode());
		project.setDisableRegenerate(true);
		assertNull(project.regenerateFrom(operation));
		assertFalse(MainController.isSuppressionMode());
	}

	private static Thread worker(CountDownLatch release, boolean fail) {
		Thread worker = new Thread(() -> {
			try {
				release.await();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			if (fail)
				throw new IllegalStateException("worker failed");
		}, "operation-lockout-test");
		worker.setUncaughtExceptionHandler((thread, failure) -> {
		});
		return worker;
	}

	@Test
	void missingRegenerationSourceFailsBeforeEnteringTheNativeWaitLoop() throws Exception {
		ActiveProject project = mock(ActiveProject.class, CALLS_REAL_METHODS);
		CaDoodleFile file = mock(CaDoodleFile.class);
		doReturn(file).when(project).get();
		assertThrows(FailedToApplyOperation.class, () -> project.regenerateFrom(null));
		assertFalse(MainController.isSuppressionMode());
		verify(file, never()).regenerateFrom(any());
	}

	private static void join(Thread worker) throws InterruptedException {
		worker.join(TimeUnit.SECONDS.toMillis(10));
		assertFalse(worker.isAlive(), "Operation completion did not finish");
	}
}
