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
		Files.createFile(Files.createDirectory(directory.resolve("Controller")).resolve("main.py"));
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
			assertEquals("Controller", tree(content).getRoot().getChildren().get(0).getValue());
			Button thonny = action(content, 1);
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
			assertEquals(1, actions(content).getChildren().size());
		});
	}

	@Test
	void eachTopLevelDeviceHasItsOwnThonnyActionAndAllArtifactsRemainVisible() throws Exception {
		List<File> devices = new ArrayList<>();
		for (String name : Arrays.asList("Controller", "robotA-board1-Robot", "robotB-board2-Robot")) {
			Path device = Files.createDirectory(directory.resolve(name));
			Files.createFile(device.resolve("main.py"));
			Files.createFile(device.resolve("config.json"));
			Files.createFile(Files.createDirectories(device.resolve("lib/nested")).resolve("driver.py"));
			devices.add(device.toFile());
		}
		Files.createFile(directory.resolve("main.py"));
		Files.createFile(Files.createDirectories(directory.resolve("sources/nested")).resolve("main.py"));
		Files.createDirectories(directory.resolve("not-a-device/main.py"));
		Files.createDirectory(directory.resolve("empty"));
		RobotFirmwareTab.FolderSnapshot snapshot = RobotFirmwareTab.FolderSnapshot.read(directory);
		assertEquals(devices, snapshot.devices);
		assertEquals(7, snapshot.root.children.size());
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<File> opened = new ArrayList<>();
			VBox content = new VBox();
			RobotFirmwareTab panel = new RobotFirmwareTab(new Tab(), content, workers::add, ui::add,
					folder -> fail("Unexpected browser launch"), opened::add, failure -> fail(failure));
			panel.refresh(Optional.of(directory.toFile()));
			assertEquals(1, actions(content).getChildren().size());
			workers.remove().run();
			assertEquals(1, actions(content).getChildren().size());
			ui.remove().run();
			assertEquals(4, actions(content).getChildren().size());
			assertEquals(7, tree(content).getRoot().getChildren().size());
			for (int index = 1; index <= devices.size(); index++) {
				Button button = action(content, index);
				assertTrue(button.getText().contains(devices.get(index - 1).getName()));
				button.fire();
				assertTrue(button.isDisabled());
				workers.remove().run();
				ui.remove().run();
				assertFalse(button.isDisabled());
			}
			assertEquals(devices, opened);
		});
	}

	@Test
	void mainAndDeviceSymlinksDoNotCreateLaunchActions() throws Exception {
		org.junit.jupiter.api.Assumptions.assumeFalse(System.getProperty("os.name").startsWith("Windows"));
		Path actual = Files.createDirectory(directory.resolve("actual"));
		Files.createFile(actual.resolve("main.py"));
		Path linkedMain = Files.createDirectory(directory.resolve("linked-main"));
		Files.createSymbolicLink(linkedMain.resolve("main.py"), actual.resolve("main.py"));
		Files.createSymbolicLink(directory.resolve("linked-device"), actual);
		RobotFirmwareTab.FolderSnapshot snapshot = RobotFirmwareTab.FolderSnapshot.read(directory);
		assertEquals(Collections.singletonList(actual.toFile()), snapshot.devices);
		assertEquals(Arrays.asList("actual", "linked-main", "linked-device"), names(snapshot.root.children));
	}

	@Test
	void friendlyLabelsKeepTheirDeviceTargetsAndAreCapturedForTheRefresh() throws Exception {
		Path controller = Files.createDirectory(directory.resolve("Controller"));
		Path receiver = Files.createDirectory(directory.resolve("robot-operation-board-operation-Robot"));
		Files.createFile(controller.resolve("main.py"));
		Files.createFile(receiver.resolve("main.py"));
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<File> opened = new ArrayList<>();
			VBox content = new VBox();
			RobotFirmwareTab panel = new RobotFirmwareTab(new Tab(), content, workers::add, ui::add,
					folder -> fail("Unexpected browser launch"), opened::add, failure -> fail(failure));
			java.util.Map<String, String> labels = new java.util.HashMap<>();
			labels.put("Controller", RobotText.text("robot.type.controller"));
			String receiverLabel = RobotText.text("robot.firmware.robot", 1,
					RobotText.controllerType("Micro:BIT ElecFreak"));
			labels.put(receiver.getFileName().toString(), receiverLabel);
			panel.refresh(() -> Optional.of(directory.toFile()), labels);
			labels.clear();
			workers.remove().run();
			ui.remove().run();
			assertEquals(RobotText.text("robot.type.controller"), action(content, 1).getText());
			assertEquals(receiverLabel, action(content, 2).getText());
			assertTrue(action(content, 2).getTooltip().getText().contains(receiver.toString()));
			action(content, 2).fire();
			workers.remove().run();
			ui.remove().run();
			assertEquals(Collections.singletonList(receiver.toFile()), opened);
		});
	}

	@Test
	void staleDeviceButtonsCannotLaunchOrReportErrorsAfterRefresh() throws Exception {
		Files.createFile(Files.createDirectory(directory.resolve("Controller")).resolve("main.py"));
		onFx(() -> {
			Deque<Runnable> workers = new ArrayDeque<>();
			Deque<Runnable> ui = new ArrayDeque<>();
			List<File> opened = new ArrayList<>();
			List<Exception> errors = new ArrayList<>();
			VBox content = new VBox();
			RobotFirmwareTab panel = new RobotFirmwareTab(new Tab(), content, workers::add, ui::add, opened::add,
					folder -> {
						opened.add(folder);
						throw new IOException("Missing executable");
					}, errors::add);
			panel.refresh(Optional.of(directory.toFile()));
			workers.remove().run();
			ui.remove().run();
			Button stale = action(content, 1);
			stale.fire();
			panel.clear();
			workers.remove().run();
			while (!ui.isEmpty())
				ui.remove().run();
			assertTrue(opened.isEmpty());
			assertTrue(stale.isDisabled());
			assertEquals(1, actions(content).getChildren().size());
			stale.setDisable(false);
			stale.fire();
			assertTrue(workers.isEmpty());
			panel.refresh(Optional.of(directory.toFile()));
			workers.remove().run();
			ui.remove().run();
			Button current = action(content, 1);
			current.fire();
			workers.remove().run();
			panel.refresh(Optional.empty());
			workers.remove().run();
			while (!ui.isEmpty())
				ui.remove().run();
			assertTrue(errors.isEmpty());
			assertTrue(current.isDisabled());
			assertEquals(RobotText.text("robot.firmware.unavailable"),
					((Label) content.getChildren().get(1)).getText());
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
		return (Button) actions(content).getChildren().get(index);
	}

	private static FlowPane actions(VBox content) {
		return (FlowPane) content.getChildren().get(0);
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
