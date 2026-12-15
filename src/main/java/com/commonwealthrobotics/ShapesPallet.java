package com.commonwealthrobotics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.InvalidRemoteException;
import org.eclipse.jgit.api.errors.TransportException;

import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.SplashManager;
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
	private Type TT = new TypeToken<HashMap<String, HashMap<String, String>>>() {
	}.getType();
	private Gson gson = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
	private HashMap<String, HashMap<String, String>> active = null;
	private SelectionSession session;
	private WorkplaneManager workplane;
	// private HashMap<Button, List<CSG>> referenceParts = new HashMap<>();
	private ActiveProject ap;
	private boolean threadRunning = false;
	private boolean threadComplete = true;
	private boolean searchMode = false;

	private Thread searchThread = null;
	private ShapePalletMyDoodles mine;

	private boolean advanced;
	private HashMap<String, String> translationMatrix = new HashMap<String, String>();

	public ShapesPallet(ComboBox<String> sc, GridPane objectPallet, SelectionSession session, ActiveProject active,
			WorkplaneManager workplane2) {
		this.shapeCategory = sc;
		this.objectPallet = objectPallet;
		this.session = session;
		ap = active;
		workplane = workplane2;
		mine = new ShapePalletMyDoodles(objectPallet, session, ap, workplane);

	}

	public void updateShapesPalletOptions(boolean advanced) {
		if (this.advanced == advanced && shapeCategory.getItems().size() > 0)
			return;
		this.advanced = advanced;
		BowlerKernel.runLater(() -> {
			try {
				String gitULR = "https://github.com/CommonWealthRobotics/CaDoodle-ShapesPalet-Content.git";
				shapeCategory.getItems().clear();
				ArrayList<String> files = ScriptingEngine.filesInGit(gitULR);
				List<String> sortedList = new ArrayList<>(files);
				Collections.sort(sortedList);
				shapeCategory.getItems().add(mine.getName());
				for (String f : sortedList) {
					if ((f.startsWith("advanced") && !advanced)) {
						Log.debug(f + " skipped");
						continue;
					}
					if (f.toLowerCase().endsWith(".json")) {
						String contents = ScriptingEngine.codeFromGit(gitULR, f)[0];
						File fileFromGit = ScriptingEngine.fileFromGit(gitULR, f);
						String name = fileFromGit.getName();
						String[] split = name.split(".json");

						String key = split[0];
						String filename = ap.getTranslation(key);
						translationMatrix.put(filename, key);
						HashMap<String, HashMap<String, String>> tmp = gson.fromJson(contents, TT);

						nameToFile.put(filename, tmp);
						shapeCategory.getItems().add(filename);
						Log.debug(f + " added");
					}
				}
				String string = ConfigurationDatabase.get("ShapesPallet", "selected", "BasicShapes").toString();
				String starting = ap.getTranslation(string);
				BowlerStudio.runLater(() -> shapeCategory.getSelectionModel().select(starting));
				onSetCategory();
			} catch (Exception e) {
				//
				com.neuronrobotics.sdk.common.Log.error(e);
			}
		});
	}

	public void onSetCategory() {
		if (searchMode)
			return;
		threadRunning = false;
		Thread t = new Thread(() -> {
			boolean completed = false;
			boolean failed = false;
			boolean regenerationDisabled = ap.isDisableRegenerate();
			boolean ownsLoad = false;
			try {
				SplashManager.renderSplashFrame(50, "Loading Shapes");
				while (!threadComplete) {
					com.neuronrobotics.sdk.common.Log.debug("Waiting for shapesThread to exit");
					try {
						Thread.sleep(100);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
						return;
					}
				}
				threadComplete = false;
				ownsLoad = true;
				regenerationDisabled = ap.isDisableRegenerate();
				threadRunning = true;
				ap.setDisableRegenerate(true);
				String current = shapeCategory.getSelectionModel().getSelectedItem();
				com.neuronrobotics.sdk.common.Log.debug("Selecting shapes from " + current);

				String value = translationMatrix.get(current);
				if (value != null)
					ConfigurationDatabase.put("ShapesPallet", "selected", value).toString();
				else {
					Log.error(new Exception("Translation Matrix missing: " + current + "\n" + translationMatrix));
				}
				if (current.contentEquals(mine.getName())) {
					mine.activate();
				} else {
					active = nameToFile.get(current);
					if (active == null)
						return;
					ArrayList<HashMap<String, String>> orderedList = new ArrayList<HashMap<String, String>>();
					// store the name os the keys for labeling the hoverover later
					HashMap<Map, String> names = new HashMap<>();
					for (String key : active.keySet()) {
						HashMap<String, String> hashMap = active.get(key);
						String s = hashMap.get("order");
						if (s != null) {
							int index = Integer.parseInt(s);
							// com.neuronrobotics.sdk.common.Log.error("Adding " + key + " at " + index);
							while (orderedList.size() <= index)
								orderedList.add(null);
							orderedList.set(index, hashMap);
						} else {
							orderedList.add(hashMap);
						}
						names.put(hashMap, key);
					}
					BowlerStudio.runLater(() -> objectPallet.getChildren().clear());
					Thread.sleep(30);
					// referenceParts.clear();
					for (int i = 0; i < orderedList.size() && threadRunning; i++) {
						int col = i % 3;
						int row = i / 3;
						HashMap<String, String> key = orderedList.get(i);
						if (key == null)
							continue;
						// com.neuronrobotics.sdk.common.Log
						// .error("Placing " + names.get(key) + " at " + row + " , " + col);
						try {
							setupButton(names.get(key), key, col, row, value);
						} catch (Throwable tx) {
							failed = true;
							com.neuronrobotics.sdk.common.Log.error(tx);
						}
						// objectPallet.add(button, col, row);
					}
				}
				completed = !failed;
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Throwable tr) {
				com.neuronrobotics.sdk.common.Log.error(tr);
			} finally {
				try {
					if (ownsLoad) {
						ap.setDisableRegenerate(regenerationDisabled);
						threadComplete = true;
					}
				} finally {
					if (completed)
						SplashManager.closeSplash();
					else
						SplashManager.closeSplashOnFailure();
				}
			}
		});
		t.start();
	}

	private ButtonWithOverlayImage setupButton(String name, HashMap<String, String> key, int col, int row,
			String typeOfShapes) {
		String sweep = key.get("sweep");

		boolean isSweep = (sweep != null) ? Boolean.parseBoolean(sweep) : false;
		String displayName = name;
		name = name.replace(' ', '_');
		String translatedName = ActiveProject.getTranslation("shape." + name);
		final String tooltipText = translatedName.startsWith("shape.") ? displayName : translatedName;

		ShapePalletButtonResources resources = new ShapePalletButtonResources(key, typeOfShapes, name, ap);
		ArrayList<ButtonWithOverlayImage> buttonHolder = new ArrayList<ButtonWithOverlayImage>();
		CountDownLatch cl = new CountDownLatch(1);
		BowlerStudio.runLater(() -> {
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
			buttonHolder.add(button);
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
			cl.countDown();
		});
		try {
			// The button is only added from the FX thread; if the FX thread is
			// busy (or died inside the lambda) the latch never opens and the
			// list is empty, so the timeout is not a success
			boolean fxCompleted = cl.await(2500, TimeUnit.MILLISECONDS);
			if (!fxCompleted || buttonHolder.isEmpty())
				return null;
		} catch (InterruptedException e) {
			return null;
		}
		return buttonHolder.get(0);
	}

	// public static String getGitULR() {
	// return gitULR;
	// }

	public boolean isSearchMode() {
		return searchMode;
	}

	public void setSearchMode(boolean searchMode, TextField searchField) {
		this.searchMode = searchMode;
		if (searchMode) {
			objectPallet.getChildren().clear();
			searchField.textProperty().addListener((observable, oldValue, newValue) -> {
				updateFromSearch(searchField.getText());
			});
			searchField.setOnAction(ev -> {
				updateFromSearch(searchField.getText());
			});
		}

		BowlerStudio.runLater(() -> shapeCategory.setDisable(searchMode));

		onSetCategory();
	}

	private void updateFromSearch(String newValue) {
		if (searchThread != null)
			return;
		objectPallet.getChildren().clear();
		if (newValue.length() < 2)
			return;
		searchThread = new Thread(() -> {
			com.neuronrobotics.sdk.common.Log.debug("Text changed to: " + newValue);
			int i = 0;
			HashSet<String> buttons = new HashSet<String>();
			for (String current : nameToFile.keySet()) {
				active = nameToFile.get(current);
				if (active == null)
					continue;
				for (String name : active.keySet()) {
					if (i > 15)
						break;
					HashMap<String, String> hashMap = active.get(name);
					// String string = hashMap.get("plugin");
					// if(string!=null) {
					// boolean b=DownloadManager.isDownloadedAlready(string);
					// if(!b)
					// continue;
					// }
					if (buttons.contains(name))
						continue;
					buttons.add(name);
					if (name.toLowerCase().contains(newValue.toLowerCase())) {
						com.neuronrobotics.sdk.common.Log.debug("Matching " + current + " value " + name);
						int col = i % 3;
						int row = i / 3;
						setupButton(name, hashMap, col, row, current);
						i++;
					}
				}
				if (i > 15)
					break;
			}

			try {
				List<CaDoodleFile> proj = ap.getProjects();
				for (CaDoodleFile caDoodleFile : proj) {
					if (caDoodleFile.getMyProjectName().contentEquals(ap.get().getMyProjectName()))
						continue;
					if (caDoodleFile.getMyProjectName().toLowerCase().contains(newValue.toLowerCase())) {
						int col = i % 3;
						int row = i / 3;
						try {
							mine.setupButton(caDoodleFile, col, row);
							i++;
						} catch (Exception ex) {
							com.neuronrobotics.sdk.common.Log.error(ex);;
						}
					}
				}
			} catch (IOException e) {
				// TODO Auto-generated catch block
				com.neuronrobotics.sdk.common.Log.error(e);
			}

			searchThread = null;
		});
		searchThread.start();
	}

}
