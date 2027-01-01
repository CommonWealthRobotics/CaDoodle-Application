package com.commonwealthrobotics.robot;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.sdk.common.Log;

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

final class RobotFirmwareTab {
	interface FolderResolver {
		Optional<File> resolve() throws Exception;
	}

	interface FolderOpener {
		void open(File folder) throws Exception;
	}

	private final Tab tab;
	private final Consumer<Runnable> worker;
	private final Consumer<Runnable> ui;
	private final Consumer<Exception> errors;
	private final FolderOpener browser;
	private final FolderOpener thonny;
	private final TreeView<String> tree = new TreeView<>();
	private final Label status = new Label();
	private final Button browse = new Button(RobotText.text("robot.firmware.folder"));
	private final Button edit = new Button(RobotText.text("robot.firmware.thonny"));
	private Optional<File> folder = Optional.empty();
	private long revision;

	RobotFirmwareTab(Tab tab, VBox content, Consumer<Runnable> worker) {
		this(tab, content, worker, BowlerStudio::runLater, RobotFirmwareLauncher::browse, RobotFirmwareLauncher::thonny,
				Log::error);
	}

	RobotFirmwareTab(Tab tab, VBox content, Consumer<Runnable> worker, Consumer<Runnable> ui, FolderOpener browser,
			FolderOpener thonny, Consumer<Exception> errors) {
		this.tab = tab;
		ScrollPane scroll = new ScrollPane(content);
		scroll.setFitToWidth(true);
		scroll.setFitToHeight(true);
		tab.setContent(scroll);
		tab.setClosable(false);
		this.worker = worker;
		this.ui = ui;
		this.browser = browser;
		this.thonny = thonny;
		this.errors = errors;
		tab.setText(RobotText.text("robot.firmware.tab"));
		tab.setGraphic(icon("robot-firmware-icon"));
		browse.setGraphic(icon("robot-firmware-folder-icon"));
		edit.setGraphic(icon("robot-firmware-thonny-icon"));
		browse.setOnAction(event -> open(browser, browse, "robot.firmware.failed"));
		edit.setOnAction(event -> open(thonny, edit, "robot.firmware.thonnyMissing"));
		status.setWrapText(true);
		tree.setAccessibleText(RobotText.text("robot.firmware.tab"));
		FlowPane actions = new FlowPane(8, 8, browse, edit);
		content.getStyleClass().add("robot-firmware-content");
		content.getChildren().setAll(actions, status, tree);
		VBox.setVgrow(tree, Priority.ALWAYS);
		clear();
	}

	Tab getTab() {
		return tab;
	}

	void refresh(Optional<File> folder) {
		refresh(() -> folder);
	}

	void refresh(FolderResolver resolver) {
		clear();
		long requested = revision;
		status.setText(RobotText.text("robot.firmware.loading"));
		worker.accept(() -> {
			try {
				Optional<File> resolved = resolver.resolve();
				Optional<Entry> snapshot = resolved.isPresent()
						? Optional.of(read(resolved.get().toPath()))
						: Optional.empty();
				ui.accept(() -> {
					if (revision != requested)
						return;
					folder = resolved;
					tree.setRoot(snapshot.map(RobotFirmwareTab::item).orElse(null));
					browse.setDisable(!resolved.isPresent());
					edit.setDisable(!resolved.isPresent());
					status.setText(resolved.isPresent()
							? resolved.get().getAbsolutePath()
							: RobotText.text("robot.firmware.unavailable"));
				});
			} catch (Exception failure) {
				failed(requested, "robot.firmware.failed", failure);
			}
		});
	}

	void clear() {
		++revision;
		folder = Optional.empty();
		tree.setRoot(null);
		browse.setDisable(true);
		edit.setDisable(true);
		status.setText(RobotText.text("robot.firmware.unavailable"));
	}

	private void open(FolderOpener opener, Button button, String failureKey) {
		if (!folder.isPresent())
			return;
		File selected = folder.get();
		long requested = revision;
		button.setDisable(true);
		worker.accept(() -> {
			try {
				opener.open(selected);
			} catch (Exception failure) {
				failed(requested, failureKey, failure);
			} finally {
				ui.accept(() -> {
					if (revision == requested)
						button.setDisable(false);
				});
			}
		});
	}

	private void failed(long requested, String key, Exception failure) {
		ui.accept(() -> {
			if (revision == requested) {
				status.setText(RobotText.text(key));
				errors.accept(failure);
			}
		});
	}

	static Entry read(Path folder) throws IOException {
		if (!Files.isDirectory(folder))
			throw new IOException("Firmware folder is unavailable: " + folder);
		return readEntry(folder);
	}

	private static Entry readEntry(Path path) throws IOException {
		List<Entry> children = new ArrayList<>();
		// Show symbolic links as leaves; avoid cycles and traversal outside the export
		if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
			List<Path> paths;
			try (Stream<Path> stream = Files.list(path)) {
				paths = stream.sorted(
						Comparator.comparing((Path child) -> !Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
								.thenComparing(child -> child.getFileName().toString()))
						.collect(Collectors.toList());
			}
			for (Path child : paths)
				children.add(readEntry(child));
		}
		return new Entry(path.getFileName() == null ? path.toString() : path.getFileName().toString(), children);
	}

	static final class Entry {
		final String name;
		final List<Entry> children;

		Entry(String name, List<Entry> children) {
			this.name = name;
			this.children = children;
		}
	}

	private static TreeItem<String> item(Entry entry) {
		TreeItem<String> result = new TreeItem<>(entry.name);
		for (Entry child : entry.children)
			result.getChildren().add(item(child));
		result.setExpanded(true);
		return result;
	}

	private static ImageView icon(String style) {
		ImageView view = new ImageView();
		view.setFitWidth(20);
		view.setFitHeight(20);
		view.setPreserveRatio(true);
		view.getStyleClass().add(style);
		return view;
	}
}
