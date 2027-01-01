package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TreeView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

class RobotFirmwareTabTest {
	@TempDir
	Path directory;

	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void treeContainsNestedFilesOfEveryTypeIncludingHiddenAndEmptyDirectories() throws Exception {
		Path nested = Files.createDirectories(directory.resolve("lib/empty"));
		Files.write(directory.resolve("lib/driver.py"), new byte[]{1});
		Files.write(directory.resolve("firmware.bin"), new byte[]{2});
		Files.write(directory.resolve(".settings"), new byte[]{3});
		RobotFirmwareTab.Entry root = RobotFirmwareTab.read(directory);
		assertEquals(Arrays.asList("lib", ".settings", "firmware.bin"), names(root.children));
		assertEquals(Arrays.asList("empty", "driver.py"), names(root.children.get(0).children));
		assertTrue(root.children.get(0).children.get(0).children.isEmpty());
		assertTrue(Files.isDirectory(nested));
		assertThrows(IOException.class, () -> RobotFirmwareTab.read(directory.resolve("missing")));
	}

	@Test
	void directoryLinksAreShownWithoutRecursingIntoCycles() throws Exception {
		org.junit.jupiter.api.Assumptions.assumeFalse(System.getProperty("os.name").startsWith("Windows"));
		Files.createSymbolicLink(directory.resolve("loop"), directory);
		RobotFirmwareTab.Entry root = RobotFirmwareTab.read(directory);
		assertEquals(Collections.singletonList("loop"), names(root.children));
		assertTrue(root.children.get(0).children.isEmpty());
	}

	@Test
	void resolverAndLaunchersRunOnWorkerAndButtonsRecoverAfterFailures() throws Exception {
		Files.createFile(directory.resolve("main.py"));
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<File> opened = new ArrayList<>();
			List<Exception> errors = new ArrayList<>();
			VBox content = new VBox();
			Tab tab = new Tab();
			RobotFirmwareTab panel = new RobotFirmwareTab(tab, content, workers::add, ui::add, opened::add, folder -> {
				throw new IOException("Missing executable");
			}, errors::add);
			assertNotNull(tab.getContent());
			assertFalse(tab.isClosable());
			Button browse = action(content, 0);
			Button thonny = action(content, 1);
			assertTrue(browse.isDisabled());
			List<String> calls = new ArrayList<>();
			panel.refresh(() -> {
				calls.add("resolve");
				return Optional.of(directory.toFile());
			});
			assertTrue(calls.isEmpty());
			workers.remove().run();
			assertEquals(Collections.singletonList("resolve"), calls);
			assertTrue(browse.isDisabled());
			ui.remove().run();
			assertFalse(browse.isDisabled());
			assertEquals("main.py", tree(content).getRoot().getChildren().get(0).getValue());
			browse.fire();
			assertTrue(opened.isEmpty());
			assertTrue(browse.isDisabled());
			workers.remove().run();
			assertEquals(Collections.singletonList(directory.toFile()), opened);
			ui.remove().run();
			assertFalse(browse.isDisabled());
			thonny.fire();
			workers.remove().run();
			while (!ui.isEmpty())
				ui.remove().run();
			assertEquals(1, errors.size());
			assertFalse(thonny.isDisabled());
			assertEquals(RobotText.text("robot.firmware.thonnyMissing"),
					((Label) content.getChildren().get(1)).getText());
			thonny.fire();
			assertEquals(1, workers.size());
		});
	}

	@Test
	void clearAndNewRefreshRejectStaleResultsAndErrors() throws Exception {
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<Exception> errors = new ArrayList<>();
			VBox content = new VBox();
			RobotFirmwareTab panel = new RobotFirmwareTab(new Tab(), content, workers::add, ui::add, folder -> {
			}, folder -> {
			}, errors::add);
			panel.refresh(Optional.of(directory.toFile()));
			workers.remove().run();
			panel.clear();
			ui.remove().run();
			assertNull(tree(content).getRoot());
			assertTrue(action(content, 0).isDisabled());
			panel.refresh(() -> {
				throw new IOException("old project");
			});
			workers.remove().run();
			panel.refresh(Optional.of(directory.toFile()));
			workers.remove().run();
			while (!ui.isEmpty())
				ui.remove().run();
			assertTrue(errors.isEmpty());
			assertNotNull(tree(content).getRoot());
			panel.refresh(Optional.empty());
			workers.remove().run();
			ui.remove().run();
			assertNull(tree(content).getRoot());
			assertTrue(action(content, 1).isDisabled());
		});
	}

	@Test
	void thonnyCommandPreservesSpacesAndMetacharactersWithoutShellOrUnsupportedFlags() throws Exception {
		File folder = Files.createDirectory(directory.resolve("firmware ' quoted & space")).toFile();
		Path profile = directory.resolve("profile");
		ProcessBuilder command = RobotFirmwareLauncher.command("/tools/Thonny IDE/thonny", folder, profile);
		assertEquals(Collections.singletonList("/tools/Thonny IDE/thonny"), command.command());
		assertEquals(folder.getCanonicalFile(), command.directory());
		assertEquals(profile.toAbsolutePath().toString(), command.environment().get("THONNY_USER_DIR"));
		String config = new String(Files.readAllBytes(profile.resolve("configuration.ini")), StandardCharsets.UTF_8);
		assertTrue(config.contains("FilesView.visible = True"));
		assertTrue(config.contains("single_instance = False"));
		assertTrue(config.contains("firmware \\' quoted & space"));
		assertThrows(IOException.class,
				() -> RobotFirmwareLauncher.command("thonny", directory.resolve("missing").toFile(), profile));
	}

	private static List<String> names(List<RobotFirmwareTab.Entry> entries) {
		List<String> names = new ArrayList<>();
		for (RobotFirmwareTab.Entry entry : entries)
			names.add(entry.name);
		return names;
	}

	private static Button action(VBox content, int index) {
		return (Button) ((FlowPane) content.getChildren().get(0)).getChildren().get(index);
	}

	@SuppressWarnings("unchecked")
	private static TreeView<String> tree(VBox content) {
		return (TreeView<String>) content.getChildren().get(2);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
