package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.ScriptErrorReporter;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class RobotControllerScriptSessionTest {
	@TempDir
	Path directory;
	private final Queue background = new Queue();
	private final Queue ui = new Queue();
	private final List<Runnable> ticks = new ArrayList<>();
	private final List<Watch> watches = new ArrayList<>();
	private final List<File> loadedFiles = new ArrayList<>();
	private final List<ControllerMapping> mappings = new ArrayList<>();
	private final CSGDatabaseInstance database = mock(CSGDatabaseInstance.class);
	private MobileBaseJogController runtime;
	private RobotControllerScriptSession session;
	private CaDoodleFile project;
	private MobileBaseBuilder builder;
	private MobileBase base;
	private File local;
	private int resets;
	private boolean invalid;
	private Runnable resetAction = () -> {
	};
	private Runnable loadAction = () -> {
	};

	@BeforeEach
	void createSession() throws Exception {
		ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
		doAnswer(invocation -> {
			ticks.add((Runnable) invocation.getArguments()[0]);
			return mock(ScheduledFuture.class);
		}).when(scheduler).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any(TimeUnit.class));
		runtime = new MobileBaseJogController(scheduler);
		project = mock(CaDoodleFile.class);
		when(project.getSelf()).thenReturn(directory.resolve("project.doodle").toFile());
		when(project.getCsgDBinstance()).thenReturn(database);
		base = availableBase();
		builder = mock(MobileBaseBuilder.class);
		when(builder.getMobileBase()).thenReturn(base);
		local = directory.resolve("copied-controller.groovy").toFile();
		when(builder.getControllerScript(project)).thenReturn(local);
		session = new RobotControllerScriptSession(runtime, background, ui::execute, () -> {
			resets++;
			resetAction.run();
		}, (file, mobileBase, db) -> {
			assertSame(database, db);
			loadedFiles.add(file);
			if (invalid)
				throw new IllegalArgumentException("Invalid mapping");
			ControllerMapping mapping = mock(ControllerMapping.class);
			when(mapping.getModeStatus()).thenReturn(ControllerMapping.ModeStatus.UNAVAILABLE);
			mappings.add(mapping);
			loadAction.run();
			return mapping;
		}, (file, changed) -> {
			Watch watch = new Watch(file, changed);
			watches.add(watch);
			return watch;
		});
	}

	@AfterEach
	void closeSession() {
		ui.reject = false;
		session.close();
		ui.drain();
		runtime.close();
	}

	@Test
	void copiedLocalPathLoadsInBackgroundAndOnlyBindsOnUi() throws Exception {
		session.activate(project, builder);
		assertFalse(session.getFile().isPresent());
		verify(builder, never()).getControllerScript(project);
		assertTrue(mappings.isEmpty());
		ui.drain();
		background.drain();
		assertEquals(local, session.getFile().get());
		assertEquals(local, loadedFiles.get(0));
		assertEquals(local, watches.get(0).file);
		assertFalse(runtime.getMobileBase().isPresent());
		verify(mappings.get(0), never()).isMoving();
		ui.drain();
		assertSame(base, runtime.getMobileBase().get());
		verify(mappings.get(0)).reset();
		runtime.onEvent("axis", .5f);
		verify(mappings.get(0)).onEvent("axis", .5f);
		ticks.get(0).run();
		verify(mappings.get(0)).run();
	}

	@Test
	void assertionDuringInitialResetClosesCandidateAndKeepsTheWatchRecoverable() throws Exception {
		session.activate(project, builder);
		ui.drain();
		background.drain();
		doThrow(new AssertionError("reset assertion")).when(mappings.get(0)).reset();
		ui.drain();
		assertFalse(runtime.getMobileBase().isPresent());
		verify(mappings.get(0)).close();
		watches.get(0).changed.run();
		settle();
		assertSame(base, runtime.getMobileBase().get());
	}

	@Test
	void activatingSameTargetIsIdempotentDuringLoadAndAfterBinding() throws Exception {
		session.activate(project, builder);
		session.activate(project, builder);
		settle();
		int previousResets = resets;
		session.activate(project, builder);
		settle();
		assertEquals(previousResets, resets);
		assertEquals(1, mappings.size());
		assertEquals(1, watches.size());
		verify(builder).getControllerScript(project);
		verify(mappings.get(0), never()).close();
	}

	@Test
	void activationAfterRuntimeDetachmentReloadsWithoutRecopyingOrReplacingTheWatch() throws Exception {
		activate();
		runtime.unbind();
		session.activate(project, builder);
		settle();
		assertSame(base, runtime.getMobileBase().get());
		assertEquals(2, mappings.size());
		assertEquals(1, watches.size());
		verify(builder).getControllerScript(project);
	}

	@Test
	void editImmediatelyUnbindsAndResetsBeforeReloadingWithoutRecopy() throws Exception {
		activate();
		int previousResets = resets;
		watches.get(0).changed.run();
		assertFalse(runtime.getMobileBase().isPresent());
		verify(mappings.get(0)).close();
		assertEquals(1, mappings.size());
		ui.drain();
		assertTrue(resets > previousResets);
		background.drain();
		assertFalse(runtime.getMobileBase().isPresent());
		ui.drain();
		assertSame(base, runtime.getMobileBase().get());
		assertEquals(2, loadedFiles.size());
		assertEquals(local, loadedFiles.get(1));
		verify(mappings.get(1)).reset();
		verify(builder).getControllerScript(project);
		assertEquals(1, watches.size());
		assertEquals(0, watches.get(0).closes);
	}

	@Test
	void invalidEditLeavesUnboundAndSameWatchCanRecover() throws Exception {
		activate();
		invalid = true;
		watches.get(0).changed.run();
		settle();
		assertFalse(runtime.getMobileBase().isPresent());
		assertEquals(0, watches.get(0).closes);
		invalid = false;
		watches.get(0).changed.run();
		settle();
		assertSame(base, runtime.getMobileBase().get());
		verify(builder).getControllerScript(project);
		assertEquals(1, watches.size());
	}

	@Test
	void completionAfterClosureClosesCandidateAndOldCallbackDoesNothing() {
		session.activate(project, builder);
		background.drain();
		session.close();
		ui.drain();
		verify(mappings.get(0)).close();
		assertFalse(runtime.getMobileBase().isPresent());
		assertFalse(session.getFile().isPresent());
		assertEquals(1, watches.get(0).closes);
		watches.get(0).changed.run();
		settle();
		assertEquals(1, mappings.size());
		session.deactivate();
		assertEquals(1, watches.get(0).closes);
	}

	@Test
	void newerEditDiscardsAlreadyLoadedCandidateAwaitingUiPublication() {
		activate();
		watches.get(0).changed.run();
		background.drain();
		watches.get(0).changed.run();
		settle();
		assertEquals(3, mappings.size());
		verify(mappings.get(0)).close();
		verify(mappings.get(1)).close();
		verify(mappings.get(1), never()).reset();
		verify(mappings.get(2)).reset();
		verify(mappings.get(2), never()).close();
		assertSame(base, runtime.getMobileBase().get());
	}

	@Test
	void closureBeforeBackgroundPreparationDoesNotFetchOrWatch() throws Exception {
		session.activate(project, builder);
		session.close();
		settle();
		verify(builder, never()).getControllerScript(project);
		assertTrue(watches.isEmpty());
		assertTrue(mappings.isEmpty());
		assertFalse(session.getFile().isPresent());
	}

	@Test
	void loadFinishingAfterReentrantDeactivationIsDiscarded() {
		loadAction = session::deactivate;
		session.activate(project, builder);
		settle();
		assertFalse(runtime.getMobileBase().isPresent());
		verify(mappings.get(0)).close();
		assertEquals(1, watches.get(0).closes);
	}

	@Test
	void staleMappingCleanupFailureRetainsItsOriginatingProjectAndSource() throws Exception {
		session.activate(project, builder);
		background.drain();
		IllegalStateException failure = new IllegalStateException("Old mapping cleanup failed");
		doThrow(failure).when(mappings.get(0)).close();
		CaDoodleFile nextProject = mock(CaDoodleFile.class);
		when(nextProject.getSelf()).thenReturn(directory.resolve("next-project.doodle").toFile());
		when(nextProject.getCsgDBinstance()).thenReturn(mock(CSGDatabaseInstance.class));
		MobileBaseBuilder nextBuilder = mock(MobileBaseBuilder.class);
		MobileBase nextBase = availableBase();
		when(nextBuilder.getMobileBase()).thenReturn(nextBase);
		List<ScriptErrorReporter.Failure> received = new ArrayList<>();
		try (ScriptErrorReporter.Subscription ignored = ScriptErrorReporter.subscribe(received::add)) {
			session.activate(nextProject, nextBuilder);
			ui.drain();
			ScriptErrorReporter.Failure reported = received.stream().filter(event -> event.cause == failure).findFirst()
					.get();
			assertEquals(Optional.of(database), reported.database);
			assertEquals(Optional.of(local), reported.source);
		}
	}

	@Test
	void switchingBuildersDiscardsOldCompletionAndCallback() throws Exception {
		session.activate(project, builder);
		background.drain();
		MobileBaseBuilder second = mock(MobileBaseBuilder.class);
		MobileBase secondBase = availableBase();
		File secondFile = directory.resolve("second.groovy").toFile();
		when(second.getMobileBase()).thenReturn(secondBase);
		when(second.getControllerScript(project)).thenReturn(secondFile);
		session.activate(project, second);
		watches.get(0).changed.run();
		settle();
		verify(mappings.get(0)).close();
		assertSame(secondBase, runtime.getMobileBase().get());
		assertEquals(secondFile, session.getFile().get());
		assertEquals(2, mappings.size());
		assertEquals(1, watches.get(0).closes);
		assertEquals(0, watches.get(1).closes);
		verify(builder).getControllerScript(project);
		verify(second).getControllerScript(project);
	}

	@Test
	void saveAsWithSameBuilderRebindsUsingNewLocalPath() throws Exception {
		activate();
		when(project.getSelf()).thenReturn(directory.resolve("saved-as.doodle").toFile());
		File replacement = directory.resolve("saved-as-controller.groovy").toFile();
		when(builder.getControllerScript(project)).thenReturn(replacement);
		session.activate(project, builder);
		assertFalse(runtime.getMobileBase().isPresent());
		settle();
		assertEquals(replacement, session.getFile().get());
		assertEquals(1, watches.get(0).closes);
		verify(mappings.get(0)).close();
		verify(builder, times(2)).getControllerScript(project);
	}

	@Test
	void replacingBaseOnSameBuilderRebinds() {
		activate();
		MobileBase replacement = availableBase();
		when(builder.getMobileBase()).thenReturn(replacement);
		session.activate(project, builder);
		settle();
		assertSame(replacement, runtime.getMobileBase().get());
		verify(mappings.get(0)).close();
		assertEquals(1, watches.get(0).closes);
	}

	@Test
	void resetCallbackInvalidatingTargetDuringPublishMustNotBindStaleMapping() {
		session.activate(project, builder);
		ui.drain();
		background.drain();
		resetAction = session::deactivate;
		ui.drain();
		assertFalse(runtime.getMobileBase().isPresent());
		verify(mappings.get(0)).close();
		assertEquals(1, watches.get(0).closes);
	}

	private void activate() {
		session.activate(project, builder);
		settle();
	}

	@Test
	void mappingResetInvalidatingTargetMustCloseCandidateWithoutBinding() {
		loadAction = () -> doAnswer(invocation -> {
			session.deactivate();
			return null;
		}).when(mappings.get(mappings.size() - 1)).reset();
		activate();
		assertFalse(runtime.getMobileBase().isPresent());
		verify(mappings.get(0)).reset();
		verify(mappings.get(0)).close();
		assertEquals(1, watches.get(0).closes);
	}

	@Test
	void rejectedUiPublicationClosesCandidateAndWatchCanRecover() {
		session.activate(project, builder);
		ui.drain();
		ui.reject = true;
		background.drain();
		verify(mappings.get(0)).close();
		assertFalse(runtime.getMobileBase().isPresent());
		assertEquals(0, watches.get(0).closes);
		ui.reject = false;
		watches.get(0).changed.run();
		settle();
		assertSame(base, runtime.getMobileBase().get());
		verify(mappings.get(1), never()).close();
	}

	private void settle() {
		ui.drain();
		background.drain();
		ui.drain();
	}

	private static MobileBase availableBase() {
		MobileBase base = mock(MobileBase.class);
		when(base.isAvailable()).thenReturn(true);
		return base;
	}

	private static final class Queue implements Executor {
		private final Deque<Runnable> tasks = new ArrayDeque<>();
		boolean reject;

		@Override
		public void execute(Runnable task) {
			if (reject)
				throw new RejectedExecutionException("UI queue rejected publication");
			tasks.addLast(task);
		}

		void drain() {
			while (!tasks.isEmpty())
				tasks.removeFirst().run();
		}
	}

	private static final class Watch implements AutoCloseable {
		final File file;
		final Runnable changed;
		int closes;

		Watch(File file, Runnable changed) {
			this.file = file;
			this.changed = changed;
		}

		@Override
		public void close() {
			closes++;
		}
	}
}
