package com.commonwealthrobotics;

import java.io.File;
import java.io.IOException;
/**
 * Sample Skeleton for 'ProjectManager.fxml' Controller Class
 */
import java.util.Locale;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.scripting.DownloadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.nrconsole.util.FileSelectionFactory;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.GridPane;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

public class ExportManager {
	@FXML
	private AnchorPane topLevel;

	private static ActiveProject ap;

	private static Stage stage;

	private static Runnable onFinish;

	private static Runnable clearScreen;

	@FXML // ResourceBundle that was given to the FXMLLoader
	private ResourceBundle resources;

	@FXML // URL location of the FXML file that was given to the FXMLLoader
	private URL location;

	@FXML // fx:id="blender"
	private CheckBox blender; // Value injected by FXMLLoader

	@FXML // fx:id="freecad"
	private CheckBox freecad; // Value injected by FXMLLoader

	@FXML // fx:id="projectGrid"
	private GridPane projectGrid; // Value injected by FXMLLoader

	@FXML // fx:id="stl"
	private CheckBox stl; // Value injected by FXMLLoader
	@FXML // fx:id="stl"
	private CheckBox manifoldSTL; // Value injected by FXMLLoader
	@FXML // fx:id="stl"
	private CheckBox obj; // Value injected by FXMLLoader
	@FXML // fx:id="svg"
	private CheckBox svg; // Value injected by FXMLLoader
	@FXML // fx:id="svg"
	private CheckBox type3mf; // Value injected by FXMLLoader
	@FXML // fx:id="step"
	private CheckBox step; // Value injected by FXMLLoader
	@FXML // fx:id="svg"
	private CheckBox source;
	@FXML // fx:id="svg"
	private CheckBox notesButton;

	private static SelectionSession session;

	private File exportDir = null;
	private static final Pattern NONLATIN = Pattern.compile("[^\\w-]");
	private static final Pattern WHITESPACE = Pattern.compile("[\\s]");

	public static String toSlug(String input) {
		String nowhitespace = WHITESPACE.matcher(input).replaceAll("-");
		String normalized = Normalizer.normalize(nowhitespace, Form.NFD);
		String slug = NONLATIN.matcher(normalized).replaceAll("");
		return slug.toLowerCase(Locale.ENGLISH);
	}

	@FXML
	void fstl(ActionEvent event) {
		manifoldSTL.setSelected(false);
	}

	@FXML
	void mstl(ActionEvent event) {
		stl.setSelected(false);
	}

	private static final Set<String> RESERVED_NAMES = Set.of("CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4",
			"COM5", "COM6", "COM7", "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8",
			"LPT9");

	public static String toValidFilename(String s) {
		if (s == null || s.isBlank())
			return "_";

		String result = s
				// Replace spaces with underscores
				.replaceAll(" ", "_")
				// Remove null bytes and control characters
				.replaceAll("[\\x00-\\x1F\\x7F]", "")
				// Keep only letters, numbers, and underscores
				.replaceAll("[^a-zA-Z0-9_]", "").trim();

		// Check against Windows reserved names
		String nameWithoutExtension = result.contains(".") ? result.substring(0, result.lastIndexOf('.')) : result;

		if (RESERVED_NAMES.contains(nameWithoutExtension.toUpperCase())) {
			result = "_" + result;
		}

		return result.isEmpty() ? "_" : result;
	}

	public static boolean isUsableDirectory(Path dir) {
		try {
			// Exists, is a directory (follows symlinks), and basic permission flags
			if (!Files.exists(dir) || !Files.isDirectory(dir))
				return false;
			if (!Files.isReadable(dir) || !Files.isWritable(dir) || !Files.isExecutable(dir))
				return false;

			// The only reliable test: actually create and delete a temp file.
			Path probe = Files.createTempFile(dir, ".write-test-", ".tmp");
			Files.deleteIfExists(probe);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	@FXML
	void onExport(ActionEvent event) {
		stage.close();
		// Read JavaFX checkbox state on the UI thread before starting the export
		// worker.
		final boolean manifold = manifoldSTL.isSelected();
		final boolean stlSelected = stl.isSelected();
		final boolean svgSelected = svg.isSelected();
		final boolean blenderSelected = blender.isSelected();
		final boolean freecadSelected = freecad.isSelected();
		final boolean objSelected = obj.isSelected();
		final boolean type3mfSelected = type3mf.isSelected();
		final boolean stepSelected = step.isSelected();
		Thread t = new Thread(() -> {
			File defaultLocation = new File(System.getProperty("user.home") + "/Desktop/");
			if (exportDir == null) {
				exportDir = defaultLocation;
			}
			exportDir = new File(
					ConfigurationDatabase.get("CaDoodle", "ExportDir", exportDir.getAbsolutePath()).toString());
			if (!isUsableDirectory(exportDir.toPath())) {
				exportDir = defaultLocation;
			}
			ArrayList<CSG> back = session.getAllVisible();
			CaDoodleFile caDoodleFile = ap.get();
			String name = toSlug(caDoodleFile.getMyProjectName());
			int index = 1;
			boolean prev = CSG.isPreventNonManifoldTriangles();
			HashSet<String> namesUnique = new HashSet<>();
			for (CSG c : back) {
				if (stlSelected || manifold) {
					c.addExportFormat("stl");
				}
				if (svgSelected) {
					c.addExportFormat("svg");
				}
				if (blenderSelected) {
					c.addExportFormat("blend");
				}
				if (freecadSelected) {
					c.addExportFormat("freecad");
				}
				if (objSelected) {
					c.addExportFormat("obj");
				}
				if (type3mfSelected) {
					c.addExportFormat("3mf");
				}
				if (stepSelected) {
					c.addExportFormat("step");
				}
				String nameToSet = toValidFilename(caDoodleFile.getMyProjectName() + "_" + c.getUserDefinedName());
				index = 0;
				while (namesUnique.contains(nameToSet)) {
					nameToSet = toValidFilename(caDoodleFile.getMyProjectName() + "_" + c.getUserDefinedName()) + "_"
							+ index;
					index++;
				}
				namesUnique.add(nameToSet);
				c.setName(nameToSet);
			}
			exportDir = FileSelectionFactory.GetDirectory(exportDir);
			if (exportDir == null)
				return;
			ConfigurationDatabase.put("CaDoodle", "ExportDir", exportDir.getAbsolutePath());
			boolean completed = false;
			boolean failed = false;
			try {
				SplashManager.renderSplashFrame(1, " Exporting...");
				// try {
				// Thread.sleep(100);
				// } catch (InterruptedException e) {
				// // TODO Auto-generated catch block
				// e.printStackTrace();
				// }
				// while(!SplashManager.isVisibleSplash()) {
				// try {
				// Thread.sleep(100);
				// } catch (InterruptedException e) {
				// // Auto-generated catch block
				// com.neuronrobotics.sdk.common.Log.error(e);
				// }
				// }
				if (!exportDir.getAbsolutePath().endsWith(name + "/")) {
					exportDir = new File(exportDir + "/" + name + "/");
					if (exportDir.exists()) {
						try {
							deleteDirectory(exportDir.toPath());
						} catch (IOException e) {
							failed = true;
							// TODO Auto-generated catch block
							e.printStackTrace();
						}
					}
					exportDir.mkdirs();
				}
				CSG.setPreventNonManifoldTriangles(manifold);

				BowlerKernel.processReturnedObjectsStart(back, caDoodleFile.getSelf().getParentFile(), exportDir);
				try {
					deleteDirectory(exportDir.toPath().resolve("manufacturing"));
				} catch (IOException e) {
					failed = true;
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
				SplashManager.onLogUpdate("");
				SplashManager.renderSplashFrame(50, "Zipping Project Source");
				// ap.get().updateBoM() ;
				if (notesButton.isSelected()) {
					copyBom(caDoodleFile.getBomFile());
					copyBom(caDoodleFile.getBomCsv());
				}
				if (source.isSelected()) {
					try {
						zipDirectory(caDoodleFile.getSelf().getParentFile(),
								new File(exportDir.getAbsolutePath() + DownloadManager.delim() + name + "-source.zip"));
					} catch (IOException e) {
						failed = true;
						// TODO Auto-generated catch block
						com.neuronrobotics.sdk.common.Log.error(e);
					}
				}
				completed = !failed;
			} finally {
				try {
					CSG.setPreventNonManifoldTriangles(prev);
				} finally {
					if (completed)
						SplashManager.closeSplash();
					else
						SplashManager.closeSplashOnFailure();
				}
			}
			boolean notified = false;
			try {
				onFinish.run();
				notified = true;
			} finally {
				if (!notified)
					SplashManager.closeSplashOnFailure();
			}
		});
		t.setName("Export Thread");
		t.start();
	}

	public static void deleteDirectory(Path dir) throws IOException {
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach(p -> {
				try {
					Files.delete(p);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			});
		}
	}

	private static void zipDirectory(File sourceDir, File zipFile) throws IOException {
		Path sourceDirPath = sourceDir.toPath();
		Path zipFilePath = zipFile.toPath();
		try (ZipOutputStream zs = new ZipOutputStream(Files.newOutputStream(zipFilePath))) {
			Files.walk(sourceDirPath).filter(path -> !Files.isDirectory(path))
					.filter(path -> !path.toString().endsWith(".csg")).filter(path -> !path.toString().endsWith(".png"))
					.forEach(path -> {

						ZipEntry zipEntry = new ZipEntry(sourceDirPath.relativize(path).toString());
						try {
							zs.putNextEntry(zipEntry);
							Files.copy(path, zs);
							SplashManager.onLogUpdate("zip " + path.getFileName());
							zs.closeEntry();
						} catch (IOException e) {
							com.neuronrobotics.sdk.common.Log.error("Failed to zip file: " + path);
							com.neuronrobotics.sdk.common.Log.error(e);
						}
					});
		}
	}

	private void copyBom(File bomFile) {
		Path source = bomFile.toPath();
		Path destination = new File(exportDir.getAbsolutePath() + "/" + bomFile.getName()).toPath();
		try {
			Log.debug("Copy from " + source.toString() + " \nto " + destination.toString());
			Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			// Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}
	}

	@FXML // This method is called by the FXMLLoader when initialization is complete
	void initialize() {
		assert blender != null : "fx:id=\"blender\" was not injected: check your FXML file 'ExportWindow.fxml'.";
		assert freecad != null : "fx:id=\"freecad\" was not injected: check your FXML file 'ExportWindow.fxml'.";
		assert projectGrid != null
				: "fx:id=\"projectGrid\" was not injected: check your FXML file 'ExportWindow.fxml'.";
		assert stl != null : "fx:id=\"stl\" was not injected: check your FXML file 'ExportWindow.fxml'.";
		assert svg != null : "fx:id=\"svg\" was not injected: check your FXML file 'ExportWindow.fxml'.";

		ActiveProject.setStyleSheet(topLevel);
		notesButton.setSelected(ap.get().getBom().getBomItemCount() > 0);
	}

	public static void launch(SelectionSession session, ActiveProject ap, Runnable onFinish, Runnable clearScreen) {
		ExportManager.session = session;
		ExportManager.ap = ap;
		ExportManager.onFinish = onFinish;
		ExportManager.clearScreen = clearScreen;
		try {
			// Load the FXML file
			FXMLLoader loader = new FXMLLoader(ExportManager.class.getResource("ExportWindow.fxml"),
					ActiveProject.getLangaugePack());
			loader.setController(new ExportManager());
			Parent root = loader.load();

			stage = new Stage();
			stage.setTitle("Project Manager");
			// Set the window to always be on top
			stage.setAlwaysOnTop(true);
			stage.setOnCloseRequest(event -> {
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
