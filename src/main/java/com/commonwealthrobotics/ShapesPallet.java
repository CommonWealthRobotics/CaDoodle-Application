package com.commonwealthrobotics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.InvalidRemoteException;
import org.eclipse.jgit.api.errors.TransportException;

import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase;
import com.neuronrobotics.bowlerstudio.scripting.CuratedColorPalette;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AbstractAddFrom;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromScript;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CadoodleConcurrencyException;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Sweep;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Plane;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;
import javafx.scene.transform.Affine;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;

public class ShapesPallet {
	private static final String SEARCH_MODE = "Search Mode";

	/**
	 * Statics
	 */

	// private static String gitULR =
	// "https://github.com/CommonWealthRobotics/CaDoodle-ShapesPalet-Content.git";

	/**
	 * Class variables
	 */

	private ComboBox<String> shapeCategory;
	private GridPane objectPallet;
	private HashMap<String, HashMap<String, HashMap<String, String>>> nameToFile = new HashMap<>();
	private SelectionSession session;
	private WorkplaneManager workplane;
	// private HashMap<Button, List<CSG>> referenceParts = new HashMap<>();
	private ActiveProject ap;
	private final PaletteLoadSession loads = new PaletteLoadSession(BowlerStudio::runLater, Log::error);
	private final PaletteLoadSession catalogs = new PaletteLoadSession(BowlerStudio::runLater, Log::error);
	private final ResourceFactory resourceFactory;
	private final CatalogProvider catalogProvider;
	private boolean publishingCatalog;
	private boolean catalogLoaded;
	private boolean searchMode = false;

	interface ResourceFactory {
		ShapePalletButtonResources create(HashMap<String, String> key, String category, String name,
				ActiveProject active) throws Exception;
	}

	interface CatalogProvider {
		HashMap<String, HashMap<String, HashMap<String, String>>> load(boolean advanced, PaletteLoadSession.Load load)
				throws Exception;
	}

	private TextField observedSearchField;
	private final javafx.beans.value.ChangeListener<String> searchListener = (observable, oldValue,
			newValue) -> updateFromSearch(newValue);
	private ShapePalletMyDoodles mine;

	private boolean advanced;
	private HashMap<String, String> translationMatrix = new HashMap<String, String>();

	public ShapesPallet(ComboBox<String> sc, GridPane objectPallet, SelectionSession session, ActiveProject active,
			WorkplaneManager workplane2) {
		this(sc, objectPallet, session, active, workplane2, ShapePalletButtonResources::new, ShapesPallet::loadCatalog);
	}

	ShapesPallet(ComboBox<String> sc, GridPane objectPallet, SelectionSession session, ActiveProject active,
			WorkplaneManager workplane2, ResourceFactory resourceFactory, CatalogProvider catalogProvider) {
		this.resourceFactory = resourceFactory;
		this.catalogProvider = catalogProvider;
		this.shapeCategory = sc;
		this.objectPallet = objectPallet;
		this.session = session;
		ap = active;
		workplane = workplane2;
		mine = new ShapePalletMyDoodles(objectPallet, session, ap, workplane);

	}

	private static HashMap<String, HashMap<String, HashMap<String, String>>> loadCatalog(boolean advanced,
			PaletteLoadSession.Load load) throws Exception {
		String repository = "https://github.com/CommonWealthRobotics/CaDoodle-ShapesPalet-Content.git";
		HashMap<String, HashMap<String, HashMap<String, String>>> result = new java.util.LinkedHashMap<>();
		List<String> files = new ArrayList<>(ScriptingEngine.filesInGit(repository));
		Collections.sort(files);
		Gson gson = new GsonBuilder().create();
		Type type = new TypeToken<HashMap<String, HashMap<String, String>>>() {
		}.getType();
		for (String file : files) {
			if (!load.isCurrent())
				return result;
			if ((file.startsWith("advanced") && !advanced)
					|| !file.toLowerCase(java.util.Locale.ROOT).endsWith(".json"))
				continue;
			String contents = ScriptingEngine.codeFromGit(repository, file)[0];
			if (!load.isCurrent())
				return result;
			String name = new File(file).getName();
			result.put(name.substring(0, name.length() - 5), gson.fromJson(contents, type));
		}
		return result;
	}

	public void updateShapesPalletOptions(boolean advanced) {
		if (this.advanced == advanced && catalogLoaded)
			return;
		this.advanced = advanced;
		catalogLoaded = false;
		loads.start(() -> objectPallet.getChildren().clear(), load -> {
		});
		catalogs.start(() -> {
		}, load -> {
			HashMap<String, HashMap<String, HashMap<String, String>>> raw = catalogProvider.load(advanced, load);
			HashMap<String, HashMap<String, HashMap<String, String>>> categories = new HashMap<>();
			HashMap<String, String> translations = new HashMap<>();
			List<String> options = new ArrayList<>();
			options.add(mine.getName());
			for (String key : raw.keySet()) {
				if (!load.isCurrent())
					return;
				String label = ActiveProject.getTranslation(key);
				categories.put(label, raw.get(key));
				translations.put(label, key);
				options.add(label);
			}
			String selected = ConfigurationDatabase.get("ShapesPallet", "selected", "BasicShapes").toString();
			String starting = ActiveProject.getTranslation(selected);
			load.publish(() -> {
				publishingCatalog = true;
				try {
					nameToFile = categories;
					translationMatrix = translations;
					catalogLoaded = true;
					shapeCategory.getItems().setAll(options);
					shapeCategory.getSelectionModel().select(options.contains(starting) ? starting : options.get(0));
				} finally {
					publishingCatalog = false;
				}
				if (searchMode)
					updateFromSearch(observedSearchField.getText());
				else
					onSetCategory();
			});
		});
	}

	public void onSetCategory() {
		if (searchMode || publishingCatalog)
			return;
		String current = shapeCategory.getSelectionModel().getSelectedItem();
		String value = translationMatrix.get(current);
		HashMap<String, HashMap<String, String>> category = nameToFile.get(current);
		if (value != null)
			ConfigurationDatabase.put("ShapesPallet", "selected", value);
		loads.start(() -> objectPallet.getChildren().clear(), load -> {
			if (mine.getName().equals(current)) {
				try {
					mine.activate(load);
				} catch (Throwable e) {
					if (load.isCurrent())
						Log.error(e);
				}
				return;
			}
			if (category == null)
				return;
			ArrayList<HashMap<String, String>> ordered = new ArrayList<>();
			HashMap<HashMap<String, String>, String> names = new HashMap<>();
			for (String name : category.keySet()) {
				HashMap<String, String> key = category.get(name);
				String order = key.get("order");
				if (order == null) {
					ordered.add(key);
				} else {
					int index = Integer.parseInt(order);
					while (ordered.size() <= index)
						ordered.add(null);
					ordered.set(index, key);
				}
				names.put(key, name);
			}
			for (int i = 0; i < ordered.size() && load.isCurrent(); i++) {
				HashMap<String, String> key = ordered.get(i);
				if (key != null)
					setupButtonBestEffort(load, names.get(key), key, i % 3, i / 3, value != null ? value : current);
			}
		});
	}

	private void setupButtonBestEffort(PaletteLoadSession.Load load, String name, HashMap<String, String> key, int col,
			int row, String category) {
		try {
			setupButton(load, name, key, col, row, category);
		} catch (Exception failure) {
			if (load.isCurrent())
				Log.error(failure);
		}
	}

	private void setupButton(PaletteLoadSession.Load load, String name, HashMap<String, String> key, int col, int row,
			String typeOfShapes) throws Exception {
		String sweep = key.get("sweep");

		boolean isSweep = (sweep != null) ? Boolean.parseBoolean(sweep) : false;
		String displayName = name;
		name = name.replace(' ', '_');
		String translatedName = ActiveProject.getTranslation("shape." + name);
		final String tooltipText = translatedName.startsWith("shape.") ? displayName : translatedName;

		final String resourceName = name;
		load.build(() -> resourceFactory.create(key, typeOfShapes, resourceName, ap), resources -> {
			Tooltip hover = new Tooltip(tooltipText);
			Image thumb = resources.getImage();
			ImageView toolimage = new ImageView(thumb);

			toolimage.setFitHeight(300);
			toolimage.setFitWidth(300);
			hover.setGraphic(toolimage);
			hover.setContentDisplay(ContentDisplay.TOP);
			// tIv.setFitHeight(50);
			// tIv.setFitWidth(50);
			boolean hasPlugin = false;
			String pluginType = key.get("plugin");
			String text = null;
			if (pluginType != null) {
				Optional<PluginType> fromString = PluginType.fromString(pluginType);
				if (fromString.isPresent()) {
					PluginType pluginType2 = fromString.get();
					hasPlugin = true;
					text = pluginType2.toString();
					if (pluginType2 == PluginType.SVG) {
						text = "Inkscape";
					}
					hover.setText(hover.getText() + " ( " + text + " ) ");
				}
			}
			Image buttonThumb = TimelineManager.resizeImage(thumb, 300, 300, 0);
			ButtonWithOverlayImage button = new ButtonWithOverlayImage("", buttonThumb, 60, 20, 0);
			button.setTooltip(hover);
			button.getStyleClass().clear();
			button.getStyleClass().add("image-button-shape-pallet");
			objectPallet.add(button, col, row);
			button.setEditableMarkerVisible(hasPlugin && ap.isAdvancedMode());

			button.setOnMousePressed(ev -> {
				new Thread(() -> {
					CSG indicator = resources.getIndicator();
					session.setMode(SpriteDisplayMode.PLACING);
					workplane.setIndicator(indicator, new Affine());
					boolean workplaneInOrigin = !workplane.isWorkplaneNotOrigin();
					com.neuronrobotics.sdk.common.Log.debug("Is Workplane set " + workplaneInOrigin);
					workplane.setOnSelectEvent(() -> {
						session.submit(() -> {
							session.setMode(SpriteDisplayMode.Default);
							if (workplane.isClicked())
								try {
									// Move the workplane down from the surface to ensure a solid overlap between
									// the object and the surface
									TransformNR downset = new TransformNR(0, 0, -Plane.getEPSILON() * 100);
									TransformNR currentAbsolutePose = workplane.getCurrentAbsolutePose().times(downset);
									AbstractAddFrom setAddFromScript = new AddFromScript()
											.set(key.get("git"), key.get("file")).setLocation(currentAbsolutePose);

									if (isSweep) {
										try {
											File f = ScriptingEngine.fileFromGit(key.get("git"), key.get("file"));
											Sweep s = new Sweep();
											String ZPer = key.get("ZPer");
											String Degrees = key.get("Degrees");
											String sprial = key.get("Spiral");
											if (ZPer != null) {
												s.setDefz(Double.parseDouble(ZPer));
											}
											if (Degrees != null)
												s.setDefangle(Double.parseDouble(Degrees));
											if (sprial != null) {
												s.setDefSpiral(Double.parseDouble(sprial));
											}
											s.set(f, ap.get()).setPreventBoM(true).setLocation(currentAbsolutePose);
											setAddFromScript = s;
										} catch (Exception e) {
											com.neuronrobotics.sdk.common.Log.error(e);
											return;
										}
									}

									String string = key.get("copyFile");
									if (string != null) {
										if (Boolean.parseBoolean(string)) {
											try {
												File f = ScriptingEngine.fileFromGit(key.get("git"), key.get("file"));
												AddFromFile addFromFile = new AddFromFile();
												setAddFromScript = addFromFile.set(f, ap.get())
														.setLocation(currentAbsolutePose);
											} catch (InvalidRemoteException e) {
												//
												com.neuronrobotics.sdk.common.Log.error(e);
											} catch (TransportException e) {
												com.neuronrobotics.sdk.common.Log.error(e);
											} catch (GitAPIException e) {
												com.neuronrobotics.sdk.common.Log.error(e);
											} catch (IOException e) {
												com.neuronrobotics.sdk.common.Log.error(e);
											}
										}
									}
									ap.addOp(setAddFromScript).join();
									List<String> names = setAddFromScript.getNamesAddedInThisOperation();

									List<CSG> added = ap.get().getSelect(names);
									if (!added.isEmpty()) {


										for (CSG c : added) {
											Color generated = c.getColor();
											Color snapped = CuratedColorPalette.nearest(generated);
											c.setColor(snapped);
										}
									}
									if (!workplane.isClicked())
										return;
									workplane.completeObjectPlacement(workplaneInOrigin);
									workplane.placeWorkplaneVisualization();
									session.selectAllFromCurrentState(names);
									session.setKeyBindingFocus();
								} catch (CadoodleConcurrencyException e) {
									com.neuronrobotics.sdk.common.Log.error(e);
								} catch (InterruptedException e) {
									com.neuronrobotics.sdk.common.Log.error(e);
								}

						});
					});
					workplane.activate();

				}).start();
				session.setKeyBindingFocus();
			});
		});
	}

	// public static String getGitULR() {
	// return gitULR;
	// }

	public boolean isSearchMode() {
		return searchMode;
	}

	public void setSearchMode(boolean searchMode, TextField searchField) {
		this.searchMode = searchMode;
		if (observedSearchField != searchField) {
			if (observedSearchField != null)
				observedSearchField.textProperty().removeListener(searchListener);
			observedSearchField = searchField;
			searchField.textProperty().addListener(searchListener);
			searchField.setOnAction(ev -> updateFromSearch(searchField.getText()));
		}
		shapeCategory.setDisable(searchMode);
		if (searchMode)
			updateFromSearch(searchField.getText());
		else
			onSetCategory();
	}

	private void updateFromSearch(String newValue) {
		if (!searchMode)
			return;
		HashMap<String, HashMap<String, HashMap<String, String>>> categories = new HashMap<>(nameToFile);
		loads.start(() -> objectPallet.getChildren().clear(), load -> {
			if (newValue.length() < 2)
				return;
			String query = newValue.toLowerCase(java.util.Locale.ROOT);
			int i = 0;
			HashSet<String> buttons = new HashSet<>();
			for (String current : categories.keySet()) {
				if (!load.isCurrent())
					return;
				HashMap<String, HashMap<String, String>> category = categories.get(current);
				for (String name : category.keySet()) {
					if (!load.isCurrent())
						return;
					if (i >= 16)
						break;
					if (buttons.add(name) && name.toLowerCase(java.util.Locale.ROOT).contains(query)) {
						setupButtonBestEffort(load, name, category.get(name), i % 3, i / 3, current);
						i++;
					}
				}
				if (i >= 16)
					break;
			}
			if (!load.isCurrent())
				return;
			for (CaDoodleFile project : ap.getProjects()) {
				if (!load.isCurrent())
					return;
				if (project.getMyProjectName().equals(ap.get().getMyProjectName()) || project.isIgnore())
					continue;
				if (project.getMyProjectName().toLowerCase(java.util.Locale.ROOT).contains(query)) {
					try {
						mine.setupButton(load, project, i % 3, i / 3);
						i++;
					} catch (Throwable e) {
						if (load.isCurrent())
							Log.error(e);
					}
				}
			}
		});
	}
}
