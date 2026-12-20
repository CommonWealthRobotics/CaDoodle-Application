package com.commonwealthrobotics;

import java.io.File;
import java.io.IOException;
/**
 * Sample Skeleton for 'ProjectManager.fxml' Controller Class
 */

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.ResourceBundle;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.time.Clock;
import javafx.application.Platform;
import javafx.scene.control.TextField;

import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.scripting.DownloadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.RandomStringFactory;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ProjectSearch;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioButton;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class ProjectManager {
	@FXML
	private AnchorPane topLevel;

	@FXML
	private Button copyDoodle;

	@FXML
	private Button newDoodle;

	@FXML // ResourceBundle that was given to the FXMLLoader
	private ResourceBundle resources;

	@FXML // URL location of the FXML file that was given to the FXMLLoader
	private URL location;

	@FXML // fx:id="projectGrid"
	private GridPane projectGrid; // Value injected by FXMLLoader

	@FXML
	private TextField projectSearch;

	@FXML
	private RadioButton sortRecent;

	private final Map<CaDoodleFile, VBox> cachedButtons = new HashMap<>();
	private final ProjectSearch searchIndex = new ProjectSearch(Clock.systemDefaultZone());
	private boolean firstSearchResults = true;
	private int nextProjectPosition = 2;

	private static ActiveProject ap;

	private static Stage stage;

	private static Runnable onFinish;

	private static Runnable clearScreen;

	private DateTimeFormatter formatter = DateTimeFormatter.ofPattern(" MMM d \n h:mm a")
			.withZone(ZoneId.systemDefault());
	private boolean copy = false;

	private Button currentFileButton = null;

	@FXML
	void onCopyProject(ActionEvent event) {
		clearScreen.run();
		copy = true;
		copyDoodle.setDisable(true);
		newDoodle.setDisable(true);
		if (currentFileButton != null)
			BowlerStudio.runLater(() -> currentFileButton.requestFocus());
	}

	@FXML
	void onNewProject(ActionEvent event) {
		clearScreen.run();
		try {
			ap.newProject();
			new Thread(() -> {
				ap.get().initialize();
			}).start();
		} catch (IOException e) {
			// Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}
		stage.close();
		onFinish.run();
	}

	@FXML // This method is called by the FXMLLoader when initialization is complete
	void initialize() {
		assert projectGrid != null
				: "fx:id=\"projectGrid\" was not injected: check your FXML file 'ProjectManager.fxml'.";
		projectSearch.textProperty().addListener((observable, previous, term) -> searchIndex.request(term));
		searchIndex.start(this::loadFiles, Platform::runLater, this::showSearchResults);
		ap.setStyleSheet(topLevel);
	}

	@FXML
	void onSortChanged(ActionEvent event) {
		searchIndex.setSortOrder(
				sortRecent.isSelected() ? ProjectSearch.SortOrder.RECENT : ProjectSearch.SortOrder.CREATED);
	}

	private void showSearchResults(List<CaDoodleFile> matches) {
		projectGrid.getChildren().setAll(newDoodle, copyDoodle);
		int position = 2;
		for (CaDoodleFile project : matches) {
			projectGrid.add(cachedButtons.get(project), position % 4, position / 4);
			position++;
		}
		if (firstSearchResults && projectSearch.getText().isEmpty() && currentFileButton != null
				&& !projectSearch.isFocused())
			currentFileButton.requestFocus();
		firstSearchResults = false;
	}

	private void loadFiles() {
		try {
			List<CaDoodleFile> projects = new ArrayList<>(ap.getProjects());
			if (ap.isOpen()) {
				CaDoodleFile active = ap.get();
				projects.replaceAll(project -> project.getSelf().equals(active.getSelf()) ? active : project);
			}
			projects.sort(ProjectSearch.comparator(searchIndex.getSortOrder()));
			for (CaDoodleFile c : projects) {
				if (searchIndex.isClosed())
					return;
				if (!searchIndex.add(c))
					continue;
				long time = c.getTimeCreated();
				Instant instant = Instant.ofEpochMilli(time);
				String formattedDateTime = formatter.format(instant);
				WritableImage imageFromFile = c.loadImageFromFile();
				Platform.runLater(() -> {
					if (searchIndex.isClosed())
						return;
					Button b = new Button(c.getMyProjectName());
					Label e = new Label(formattedDateTime);
					VBox box = new VBox();

					ContextMenu contextMenu = new ContextMenu();
					// Create a delete menu item
					MenuItem deleteItem = new MenuItem("Delete");
					deleteItem.getStyleClass().add("image-button-focus");
					deleteItem.setOnAction(event -> {
						c.setIgnore();
						searchIndex.remove(c);
						cachedButtons.remove(c);
						projectGrid.getChildren().remove(box);
					});
					deleteItem.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
						BowlerStudio.runLater(() -> contextMenu.hide());
					});
					// Add the delete item to the context menu
					contextMenu.getItems().add(deleteItem);

					b.addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
						contextMenu.hide();
						if (event.getButton() == MouseButton.PRIMARY) {
							openProject(c);
						}
						if (event.getButton() == MouseButton.SECONDARY) {
							contextMenu.show(b, event.getScreenX(), event.getScreenY());
							new Thread(() -> {
								try {
									Thread.sleep(3000);
								} catch (InterruptedException ex) {
									com.neuronrobotics.sdk.common.Log.error(ex);
								}
								BowlerStudio.runLater(() -> contextMenu.hide());
							}).start();
						}
					});

					b.getStyleClass().add("image-button");
					b.setContentDisplay(ContentDisplay.TOP);
					ImageView value = new ImageView(imageFromFile);
					value.setFitWidth(80);
					value.setFitHeight(80);
					b.setGraphic(value);

					box.getChildren().add(b);
					box.getChildren().add(e);

					box.setAlignment(Pos.CENTER); // This centers the contents of the HBox
					b.setAlignment(Pos.CENTER); // This centers the contents of the HBox
					cachedButtons.put(c, box);
					projectGrid.add(box, nextProjectPosition % 4, nextProjectPosition / 4);
					nextProjectPosition++;
					GridPane.setHalignment(b, HPos.CENTER); // Horizontal center alignment
					GridPane.setValignment(b, VPos.CENTER); //
					if (ap.isOpen())
						if (c.getMyProjectName().contentEquals(ap.get().getMyProjectName())) {
							currentFileButton = b;
						}

				});

			}
		} catch (IOException e) {
			// Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}
	}

	private void openProject(CaDoodleFile c) {
		new Thread(() -> {
			boolean completed = false;
			try {
				BowlerStudio.runLater(() -> {
					stage.close();
					clearScreen.run();
				});
				SplashManager.renderSplashFrame(50, "Initialize");
				if (!copy) {
					ap.setActiveProject(c.getSelf());
				} else {
					File sourceDir = c.getSelf().getParentFile();
					File target = null;
					int index = 1;
					do {
						target = new File(sourceDir + "_copy_" + index);
						index++;
					} while (target.exists());

					copyDirectory(sourceDir.getAbsolutePath(), target.getAbsolutePath());
					File doodle = new File(target.getAbsolutePath() + DownloadManager.delim() + c.getSelf().getName());

					CaDoodleFile nf = CaDoodleFile.fromFile(doodle, null, false);
					nf.setProjectName(
							RandomStringFactory.getNextRandomName() + "_" + c.getMyProjectName() + "_copy_" + index);
					nf.setTimeCreated(System.currentTimeMillis());
					nf.save(true);
					ap.setActiveProject(doodle);

				}
				ap.get().initialize();
				SplashManager.closeSplash();
				onFinish.run();
				ap.save();
				completed = true;
			} catch (Exception e) {
				// Auto-generated catch block
				com.neuronrobotics.sdk.common.Log.error(e);
			} finally {
				if (!completed)
					SplashManager.closeSplashOnFailure();
			}
		}).start();
	}

	/**
	 * Copies a source directory to a target directory that doesn't exist yet.
	 * Creates the target directory and copies all contents including
	 * subdirectories.
	 *
	 * @param sourceDirectoryPath
	 *            Path to the source directory
	 * @param targetDirectoryPath
	 *            Path to the target directory (which will be created)
	 * @throws IOException
	 *             If an I/O error occurs during copying
	 */
	public static void copyDirectory(String sourceDirectoryPath, String targetDirectoryPath) throws IOException {
		// Convert string paths to Path objects
		Path sourceDir = Paths.get(sourceDirectoryPath);
		Path targetDir = Paths.get(targetDirectoryPath);

		// Verify source directory exists and is a directory
		if (!Files.exists(sourceDir)) {
			throw new IOException("Source directory doesn't exist: " + sourceDirectoryPath);
		}

		if (!Files.isDirectory(sourceDir)) {
			throw new IOException("Source is not a directory: " + sourceDirectoryPath);
		}

		// Create the target directory if it doesn't exist
		Files.createDirectories(targetDir);

		// Walk through source directory and copy all files and subdirectories
		Files.walk(sourceDir).forEach(sourcePath -> {
			try {
				// Get the relative path from source directory
				Path relativePath = sourceDir.relativize(sourcePath);

				// Create the corresponding path in target directory
				Path targetPath = targetDir.resolve(relativePath);

				// Copy the file/directory
				if (Files.isDirectory(sourcePath)) {
					// Create directory if it doesn't exist
					if (!Files.exists(targetPath)) {
						Files.createDirectory(targetPath);
					}
				} else {
					// Copy the file, replacing if it exists
					Files.copy(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING);
				}
			} catch (IOException e) {
				com.neuronrobotics.sdk.common.Log.error("Error copying " + sourcePath + ": " + e.getMessage());
			}
		});

		com.neuronrobotics.sdk.common.Log
				.debug("Directory copied successfully from " + sourceDirectoryPath + " to " + targetDirectoryPath);
	}

	public static void launch(ActiveProject ap, Runnable onFinish, Runnable clearScreen) {
		ProjectManager.ap = ap;
		ProjectManager.onFinish = onFinish;
		ProjectManager.clearScreen = clearScreen;
		try {
			// Load the FXML file
			FXMLLoader loader = new FXMLLoader(ProjectManager.class.getResource("ProjectManager.fxml"),
					ActiveProject.getLangaugePack());
			ProjectManager controller = new ProjectManager();
			loader.setController(controller);
			Parent root = loader.load();

			stage = new Stage();
			stage.setTitle("Project Manager");
			stage.setOnHidden(event -> controller.searchIndex.close());
			// Set the window to always be on top
			stage.setAlwaysOnTop(true);
			stage.setOnCloseRequest(event -> {
				if (!ap.isOpen())
					controller.onNewProject(null);
				onFinish.run();
			});
			// Set the scene
			Scene scene = new Scene(root);
			stage.setScene(scene);
			// Show the new window
			stage.show();
		} catch (IOException e) {
			com.neuronrobotics.sdk.common.Log.error(e);
			// Handle the exception (e.g., show an error dialog)
		}
	}

}
