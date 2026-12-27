package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.util.FileChangeWatcher;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class RobotCadScriptSessionTest {
	@TempDir
	Path directory;
	private final ActiveProject active = mock(ActiveProject.class);
	private final CaDoodleFile project = mock(CaDoodleFile.class);
	private final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
	private final ArrayList<CaDoodleOperation> operations = new ArrayList<>();
	private final Queue queue = new Queue();
	private final Map<File, Watch> watches = new HashMap<>();
	private RobotCadScriptSession session;
	private File cad;
	private File config;

	@BeforeEach
	void setup() throws Exception {
		cad = directory.resolve("cad.groovy").toFile().getCanonicalFile();
		config = directory.resolve("limb.xml").toFile().getCanonicalFile();
		when(active.isOpen()).thenReturn(true);
		when(active.get()).thenReturn(project);
		when(project.getOperations()).thenReturn(operations);
		when(project.getPercentInitialized()).thenReturn(1.0);
		when(project.getCsgDBinstance()).thenReturn(mock(CSGDatabaseInstance.class));
		when(active.regenerateFrom(any(CaDoodleFile.class), any(CaDoodleOperation.class)))
				.thenAnswer(call -> new Thread());
		session = new RobotCadScriptSession(active, queue, (file, changed) -> {
			assertFalse(watches.containsKey(file));
			Watch watch = new Watch(changed);
			watches.put(file, watch);
			return watch;
		});
	}

	private AddRobotLimb limb(MobileBaseBuilder owner) {
		AddRobotLimb limb = mock(AddRobotLimb.class);
		when(limb.getMobilBaseBuilder()).thenReturn(owner);
		when(limb.getCaDoodleFile()).thenReturn(project);
		operations.add(limb);
		return limb;
	}

	@Test
	void selectionSessionRegistersBothLimbSourcesWithTheReplayCoordinator() throws Exception {
		AddRobotLimb limb = limb(builder);
		LimbOption option = mock(LimbOption.class);
		when(option.getUrl()).thenReturn(directory.toString());
		when(option.getSourceFile()).thenReturn(config.getName());
		when(limb.getLimbOption()).thenReturn(option);
		when(limb.getNamesAddedInThisOperation()).thenReturn(Collections.emptyList());
		DHParameterKinematics kin = mock(DHParameterKinematics.class);
		when(kin.getGitCadEngine()).thenReturn(new String[]{directory.toString(), cad.getName()});
		when(limb.getKinematics()).thenReturn(kin);
		SelectionSession selection = mock(SelectionSession.class);
		Field projectField = SelectionSession.class.getDeclaredField("ap");
		projectField.setAccessible(true);
		projectField.set(selection, active);
		Field scriptsField = SelectionSession.class.getDeclaredField("robotCadScripts");
		scriptsField.setAccessible(true);
		scriptsField.set(selection, Optional.of(session));
		Method setup = SelectionSession.class.getDeclaredMethod("setUpParametrics", List.class,
				CaDoodleOperation.class);
		setup.setAccessible(true);
		setup.invoke(selection, Collections.emptyList(), limb);
		setup.invoke(selection, Collections.emptyList(), limb);
		assertEquals(2, watches.size());
		watches.get(cad).changed.run();
		queue.run();
		verify(builder).clear(limb);
		verify(active).regenerateFrom(project, limb);
	}

	@Test
	void cadAndConfigSavesClearBeforeReplayAndRegistrationIsIdempotent() throws Exception {
		AddRobotLimb limb = limb(builder);
		when(active.regenerateFrom(project, limb)).thenAnswer(call -> {
			verify(builder).clear(limb);
			return new Thread();
		});
		session.register(project, limb, cad, config);
		session.register(project, limb, cad, config);
		assertEquals(2, watches.size());
		for (File source : Arrays.asList(cad, config)) {
			reset(builder);
			watches.get(source).changed.run();
			verifyZeroInteractions(builder);
			queue.run();
			verify(builder).clear(limb);
			verify(active, times(source.equals(cad) ? 1 : 2)).regenerateFrom(project, limb);
		}
	}

	@Test
	void sharedSourcesSelectTimelineOrderAndClearEveryAffectedBuilderOnce() throws Exception {
		MobileBaseBuilder other = mock(MobileBaseBuilder.class);
		AddRobotLimb first = limb(builder), second = limb(other), third = limb(builder);
		session.register(project, third, cad);
		session.register(project, second, cad);
		session.register(project, first, cad);
		watches.get(cad).changed.run();
		queue.run();
		InOrder order = inOrder(builder, other, active);
		order.verify(builder).clear(first);
		order.verify(other).clear(second);
		order.verify(active).regenerateFrom(project, first);
		verify(builder, never()).clear(third);
		assertEquals(1, watches.size());
	}

	@Test
	void savesWhileBusyAndDuringReplayAreNotLost() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad, config);
		when(project.isOperationRunning()).thenReturn(true);
		watches.get(cad).changed.run();
		watches.get(config).changed.run();
		assertTrue(queue.tasks.isEmpty());
		verifyZeroInteractions(builder);
		when(project.isOperationRunning()).thenReturn(false);
		session.refresh();
		when(active.regenerateFrom(project, limb)).thenAnswer(call -> {
			when(project.isRegenerating()).thenReturn(true);
			watches.get(config).changed.run();
			when(project.isRegenerating()).thenReturn(false);
			return new Thread();
		});
		queue.run();
		assertEquals(1, queue.tasks.size());
		doReturn(new Thread()).when(active).regenerateFrom(project, limb);
		queue.run();
		verify(builder, times(2)).clear(limb);
		verify(active, times(2)).regenerateFrom(project, limb);
	}

	@Test
	void busyAfterSchedulingDefersInvalidationUntilIdle() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad);
		watches.get(cad).changed.run();
		when(project.isRegenerating()).thenReturn(true);
		queue.run();
		verifyZeroInteractions(builder);
		when(project.isRegenerating()).thenReturn(false);
		session.refresh();
		queue.run();
		verify(builder).clear(limb);
	}

	@Test
	void pruningAndProjectSwitchDetachWatchesAndIgnoreQueuedCallbacks() throws Exception {
		AddRobotLimb first = limb(builder), second = limb(builder);
		session.register(project, first, cad);
		session.register(project, second, cad, config);
		operations.remove(second);
		session.refresh();
		assertTrue(watches.get(config).closed);
		assertFalse(watches.get(cad).closed);
		watches.get(config).changed.run();
		assertTrue(queue.tasks.isEmpty());
		watches.get(cad).changed.run();
		when(active.get()).thenReturn(mock(CaDoodleFile.class));
		session.refresh();
		queue.run();
		assertTrue(watches.get(cad).closed);
		verifyZeroInteractions(builder);
		watches.get(cad).changed.run();
		assertTrue(queue.tasks.isEmpty());
	}

	@Test
	void closeAndClosedProjectDiscardPendingWork() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad);
		watches.get(cad).changed.run();
		when(active.isOpen()).thenReturn(false);
		session.refresh();
		queue.run();
		assertTrue(watches.get(cad).closed);
		verifyZeroInteractions(builder);
		session.close();
		watches.get(cad).changed.run();
		assertTrue(queue.tasks.isEmpty());
	}

	@Test
	void directFileCloseDetachesOperationBindings() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad);
		watches.get(cad).changed.run();
		when(limb.getCaDoodleFile()).thenReturn(null);
		session.refresh();
		queue.run();
		assertTrue(watches.get(cad).closed);
		verifyZeroInteractions(builder);
	}

	@Test
	void initializationAndDisabledRegenerationRetainSaves() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad);
		when(project.getPercentInitialized()).thenReturn(0.5);
		watches.get(cad).changed.run();
		assertTrue(queue.tasks.isEmpty());
		when(project.getPercentInitialized()).thenReturn(1.0);
		when(active.isDisableRegenerate()).thenReturn(true);
		session.refresh();
		assertTrue(queue.tasks.isEmpty());
		when(active.isDisableRegenerate()).thenReturn(false);
		session.refresh();
		queue.run();
		verify(builder).clear(limb);
	}

	@Test
	void queuedOldReplayCannotClearNewProjectAndNewSavesStillRun() throws Exception {
		AddRobotLimb old = limb(builder);
		session.register(project, old, cad);
		Watch stale = watches.get(cad);
		stale.changed.run();
		CaDoodleFile next = mock(CaDoodleFile.class);
		AddRobotLimb nextLimb = mock(AddRobotLimb.class);
		MobileBaseBuilder nextBuilder = mock(MobileBaseBuilder.class);
		when(nextLimb.getCaDoodleFile()).thenReturn(next);
		when(nextLimb.getMobilBaseBuilder()).thenReturn(nextBuilder);
		when(next.getOperations()).thenReturn(new ArrayList<>(Arrays.asList(nextLimb)));
		when(next.getPercentInitialized()).thenReturn(1.0);
		when(next.getCsgDBinstance()).thenReturn(mock(CSGDatabaseInstance.class));
		when(active.get()).thenReturn(next);
		session.register(next, nextLimb, config);
		assertTrue(stale.closed);
		stale.changed.run();
		watches.get(config).changed.run();
		queue.run();
		verifyZeroInteractions(builder, nextBuilder);
		queue.run();
		verify(nextBuilder).clear(nextLimb);
		verify(active).regenerateFrom(next, nextLimb);
		verify(active, never()).regenerateFrom(project, old);
	}

	@Test
	void projectSwitchDuringInvalidationCannotReplayTheOldLimbInTheNewProject() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad);
		CaDoodleFile next = mock(CaDoodleFile.class);
		doAnswer(call -> {
			when(active.get()).thenReturn(next);
			return null;
		}).when(builder).clear(limb);
		watches.get(cad).changed.run();
		queue.run();
		verify(active, never()).regenerateFrom(any(CaDoodleFile.class), any(CaDoodleOperation.class));
		verify(active, never()).regenerateFrom(any(CaDoodleOperation.class));
		assertTrue(watches.get(cad).closed);
	}

	@Test
	void failedReplayCanRecoverOnNextSave() throws Exception {
		AddRobotLimb limb = limb(builder);
		session.register(project, limb, cad);
		doThrow(new IllegalStateException("script failure")).when(active).regenerateFrom(project, limb);
		watches.get(cad).changed.run();
		queue.run();
		doReturn(new Thread()).when(active).regenerateFrom(project, limb);
		watches.get(cad).changed.run();
		queue.run();
		verify(builder, times(2)).clear(limb);
		verify(active, times(2)).regenerateFrom(project, limb);
	}

	@Test
	void realWatcherHandlesAtomicReplacementAndClosingOneSubscriptionPreservesOthers() throws Exception {
		Files.write(cad.toPath(), Arrays.asList("original"));
		CountDownLatch replacement = new CountDownLatch(1);
		AtomicInteger own = new AtomicInteger();
		AutoCloseable upstream = RobotCadScriptSession.watchFile(cad, replacement::countDown);
		AutoCloseable owned = RobotCadScriptSession.watchFile(cad, own::incrementAndGet);
		try {
			owned.close();
			Path temporary = directory.resolve("replacement.groovy");
			Files.write(temporary, Arrays.asList("replacement"));
			Files.move(temporary, cad.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			assertTrue(replacement.await(5, TimeUnit.SECONDS));
			assertEquals(0, own.get());
			assertTrue(FileChangeWatcher.watch(cad).isRun());
		} finally {
			upstream.close();
			owned.close();
			FileChangeWatcher.close(cad);
		}
	}

	private static final class Queue implements Executor {
		final Deque<Runnable> tasks = new ArrayDeque<>();
		@Override
		public void execute(Runnable task) {
			tasks.add(task);
		}

		void run() {
			tasks.removeFirst().run();
		}
	}

	private static final class Watch implements AutoCloseable {
		final Runnable changed;
		boolean closed;
		Watch(Runnable changed) {
			this.changed = changed;
		}

		@Override
		public void close() {
			closed = true;
		}
	}
}
