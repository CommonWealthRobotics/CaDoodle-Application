package com.commonwealthrobotics;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.BowlerKernel;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.SplashManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.*;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;

public class TimelineManager {

	private ScrollPane timelineScroll;
	private HBox baseBox;
	private GridPane timeline;
	private ActiveProject ap;
	private ArrayList<ButtonWithOverlayImage> buttons = new ArrayList<ButtonWithOverlayImage>();
	private boolean updating = false;
	private SelectionSession session;
	private boolean clear;

	private boolean updateNeeded = false;
	private BowlerStudio3dEngine engine;
	private boolean addrem;
	private boolean firstTime;
	private boolean timelineOpen;
	private CheckBox timelineShowAll;
	private CheckBox timelineAddOpShow;
	private CheckBox timelineResizeShow;
	private CheckBox timelineAllignShow;
	private CheckBox timelineGroupShow;
	private CheckBox timelineHideShow;
	private CheckBox timelineMirrorShow;
	private CheckBox timelineFilletShow;
	private CheckBox timelineExtrudeShow;
	private CheckBox timelineRadialShow;
	private CheckBox timelineLinearShow;
	private CheckBox timelineDeleteShow;
	private ArrayList<CheckBox> boxes;
	private EventHandler<ActionEvent> showAllAction;
	private HBox timelineShowButtons;
	private CheckBox timelineMoveObjectShow;
	private HashMap<CheckBox, ArrayList<ButtonWithOverlayImage>> buttonTypes = new HashMap<CheckBox, ArrayList<ButtonWithOverlayImage>>();
	// private ArrayList<Button> addButtons = new ArrayList<Button>();
	// private ArrayList<Button> moveButtons = new ArrayList<Button>();
	// private ArrayList<Button> resizeButtons = new ArrayList<Button>();
	//
	// private ArrayList<Button> otherButtons = new ArrayList<Button>();

	private CheckBox timelineOtherShow;
	private CheckBox timelineBezierLoftShow;
	private int buttonSize = 100;
	private String hideLabel = null;

	public TimelineManager(ActiveProject activeProject) {
		this.ap = activeProject;

		ap.addListener(new ICaDoodleStateUpdate() {
			long timeSinceGC = 0;

			@Override
			public void onWorkplaneChange(TransformNR newWP) {
			}

			@Override
			public void onUpdate(List<CSG> currentState, CaDoodleOperation source, CaDoodleFile file) {
			}

			@Override
			public void onSaveSuggestion() {
			}

			@Override
			public void onRegenerateStart(CaDoodleOperation source) {
				ArrayList<CaDoodleOperation> ops = ap.get().getOperations();
				ArrayList<ButtonWithOverlayImage> toRem = new ArrayList<ButtonWithOverlayImage>();
				try {
					int opToIndex = ap.get().opToIndex(source);
					Log.debug("Timeline Regeneration staart, removing buttons " + opToIndex + " forward");

					for (int i = Math.max(0, opToIndex + 1); i < buttons.size(); i++) {
						ButtonWithOverlayImage b = buttons.get(i);
						toRem.add(b);
						BowlerStudio.runLater(() -> timeline.getChildren().remove(b.hbox));
					}
					buttons.removeAll(toRem);
				} catch (IndexOutOfBoundsException ex) {
					// do not remove any
				}
			}

			@Override
			public void onRegenerateDone() {
				session.submit(() -> update(false));

			}

			@Override
			public void onInitializationStart() {
				buttons.clear();
				if (timeline != null)
					BowlerStudio.runLater(() -> timeline.getChildren().clear());
			}

			@Override
			public void onInitializationDone() {
				session.submit(() -> {
					firstTime = true;
					update(true);
				});
			}

			@Override
			public void onTimelineUpdate(int num, WritableImage imageFile) {
				if (updating)
					return;
				session.submit(() -> {
					if (buttons.size() > num) {
						ButtonWithOverlayImage b = buttons.get(num);
						BowlerStudio.runLater(() -> {
							b.updatemainImage(imageFile);
						});
						Log.debug("Updating Image In Timeline " + imageFile);
					} else
						makeButton(num, imageFile, ap.get().getOperations().get(num));
				});
			}
		});
	}

	public void set(ScrollPane timelineScroll, HBox timeline, SelectionSession session, BowlerStudio3dEngine engine,
			HBox timelineShowButtons, CheckBox timelineShowAll, CheckBox timelineAddOpShow, CheckBox timelineResizeShow,
			CheckBox timelineAllignShow, CheckBox timelineGroupShow, CheckBox timelineHideShow,
			CheckBox timelineMirrorShow, CheckBox timelineFilletShow, CheckBox timelineExtrudeShow,
			CheckBox timelineRadialShow, CheckBox timelineLinearShow, CheckBox timelineDeleteShow,
			CheckBox timelineMoveObjectShow, CheckBox timelineOtherShow, CheckBox timelineBezierLoftShow) {
		this.timelineScroll = timelineScroll;
		this.baseBox = timeline;
		this.session = session;
		this.engine = engine;
		this.timelineShowButtons = timelineShowButtons;
		this.timelineShowAll = timelineShowAll;
		this.timelineAddOpShow = timelineAddOpShow;
		this.timelineResizeShow = timelineResizeShow;
		this.timelineAllignShow = timelineAllignShow;
		this.timelineGroupShow = timelineGroupShow;
		this.timelineHideShow = timelineHideShow;
		this.timelineMirrorShow = timelineMirrorShow;
		this.timelineFilletShow = timelineFilletShow;
		this.timelineExtrudeShow = timelineExtrudeShow;
		this.timelineRadialShow = timelineRadialShow;
		this.timelineLinearShow = timelineLinearShow;
		this.timelineDeleteShow = timelineDeleteShow;
		this.timelineMoveObjectShow = timelineMoveObjectShow;
		this.timelineOtherShow = timelineOtherShow;
		this.timelineBezierLoftShow = timelineBezierLoftShow;
		boxes = new ArrayList<CheckBox>(Arrays.asList(timelineAddOpShow, timelineResizeShow, timelineAllignShow,
				timelineGroupShow, timelineHideShow, timelineMirrorShow, timelineFilletShow, timelineExtrudeShow,
				timelineRadialShow, timelineLinearShow, timelineDeleteShow, timelineMoveObjectShow, timelineOtherShow,
				timelineBezierLoftShow));

		timelineShowButtons.getChildren().clear();
		clear();
	}

	public static Image resizeImage(Image originalImage, int targetWidth, int targetHeight, int insetDistance) {

		// // Read pixels from the original image
		// PixelReader pixelReader = originalImage.getPixelReader();
		// int originalWidth = (int) originalImage.getWidth();
		// int originalHeight = (int) originalImage.getHeight();
		//
		// // Create a new WritableImage with target dimensions
		// WritableImage resizedImage = new WritableImage(targetWidth, targetHeight);
		// PixelWriter pixelWriter = resizedImage.getPixelWriter();
		//
		// // Calculate scale factors
		// double scaleX = (double) originalWidth / targetWidth;
		// double scaleY = (double) originalHeight / targetHeight;
		//
		// // Perform nearest-neighbor scaling
		// for (int y = 0; y < targetHeight; y++) {
		// for (int x = 0; x < targetWidth; x++) {
		// // Map target coordinates to source coordinates
		// int srcX = (int) (x * scaleX);
		// int srcY = (int) (y * scaleY);
		//
		// // Clamp to valid bounds
		// srcX = Math.min(srcX, originalWidth - 1);
		// srcY = Math.min(srcY, originalHeight - 1);
		//
		// // Copy the pixel
		// int argb = pixelReader.getArgb(srcX, srcY);
		// pixelWriter.setArgb(x, y, argb);
		// }
		// }

		// Create a canvas with the target dimensions
		Canvas canvas = new Canvas(targetWidth, targetHeight);
		GraphicsContext gc = canvas.getGraphicsContext2D();
		// Clear the canvas with a transparent background
		gc.clearRect(0, 0, targetWidth, targetHeight);
		// Draw the original image scaled to the target size
		gc.drawImage(originalImage, 0, -insetDistance, targetWidth, targetHeight + insetDistance + insetDistance);
		// Create snapshot parameters to preserve transparency
		SnapshotParameters params = new SnapshotParameters();
		params.setFill(Color.TRANSPARENT);
		// Create a new WritableImage from the canvas
		WritableImage resizedImage = new WritableImage(targetWidth, targetHeight);
		canvas.snapshot(params, resizedImage);
		return resizedImage;
	}

	private boolean boundsSame(CSG one, CSG two) {
		if ((one == null) || (two == null))
			return true;
		return boundsSame(one.getBounds(), two.getBounds());
	}

	private boolean boundsSame(Bounds one, Bounds two) {
		if (one.getMax().test(two.getMax(), 0.0001)) {
			return true;
		}
		if (one.getMin().test(two.getMin(), 0.0001)) {
			return true;
		}
		return false;
	}

	private CSG getSameName(CSG get, List<CSG> list) {
		for (CSG c : list)
			if (c.getName().contentEquals(get.getName()))
				return c;

		return null;
	}

	private void update(boolean clear) {
		ap.get().setTimelineVisible(timelineOpen);
		if (baseBox == null)
			return;
		// com.neuronrobotics.sdk.common.Log.debug("Timeline Update called");
		this.clear = clear;
		updateNeeded = true;
		if (updating)
			return;
		updating = true;
		updateNeeded = false;

		ArrayList<CaDoodleOperation> operations = ap.get().getOperations();

		BowlerStudio.runLater(() -> {

			if (timeline != null) {
				if (clear)
					clear();
			} else {
				timeline = new GridPane();
				baseBox.getChildren().add(timeline);
			}

			int space = 20;
			timeline.setHgap(0); // Horizontal gap between columns
			timeline.setVgap(space); // Vertical gap between rows

			// Center the entire GridPane content
			timeline.setAlignment(Pos.CENTER);
			// timeline.setGridLinesVisible(true); // Shows grid lines for debugging

			// Don't control the prefWidth, use padding on the sides
			// baseBox.setPrefWidth((operations.size() + 2) * (buttonSize + space / 2 +
			// 4));

			// No auto scrolling of the timeline scroll pane
			// timelineScroll.setHvalue(((double)ap.get().getCurrentIndex())/((double)operations.size()));

			new Thread(() -> {
				// while (ap.get().isRegenerating() || !ap.get().isInitialized()) {
				// try {
				// Thread.sleep(100);
				// Log.debug("Waifting for timeline to update");
				// } catch (InterruptedException e) {
				// // TODO Auto-generated catch block
				// e.printStackTrace();
				// return;
				// }
				// }
				addrem = false;
				int s = operations.size();

				for (int i = buttons.size(); i < Math.max(s, ap.get().getCurrentIndex()); i++) {
					CaDoodleOperation op = operations.get(i);
					File f = ap.get().getTimelineImageFile(op);
					Image image = new Image(f.toURI().toString());
					makeButton(i, image, op);
				}

				com.neuronrobotics.sdk.common.Log.debug("Timeline updated");
				if (addrem || firstTime) {
					BowlerStudio.runLater(java.time.Duration.ofMillis(16), () -> {
						// Scroll only to end if not inserting operation
						if (ap.get().getCurrentIndex() == operations.size()) {
							timelineScroll.applyCss();
							timelineScroll.layout();
							timelineScroll.setHvalue(1.0);
						}
						// Don't auto scroll
						// timelineScroll.setHvalue(((double) ap.get().getCurrentIndex()) / ((double)
						// operations.size()));
						// }
						updating = false;
						if (updateNeeded)
							update(clear);
						try {
							if (session.getSelected().size() > 0) {
								session.getSellectedBounds();
							}
						} catch (BoundsComputFailure e) {
							// TODO Auto-generated catch block
							e.printStackTrace();
						}
						// The current-index separator is independent of the selection, so always
						// refresh the timeline after building it, even when nothing is selected.
						session.updateControlsDisplayOfSelected();
					});
				} else {
					updating = false;
					if (updateNeeded)
						update(clear);
					else
						BowlerStudio.runLater(() -> session.updateControlsDisplayOfSelected());
				}
				session.setKeyBindingFocus();

			}).start();
		});
	}

	public static Node getNodeAt(GridPane grid, int column, int row) {
		for (Node node : grid.getChildren()) {
			Integer col = GridPane.getColumnIndex(node);
			Integer r = GridPane.getRowIndex(node);

			if (col == null)
				col = -1;
			if (r == null)
				r = -1;

			if (col == column && r == row) {
				return node;
			}
		}
		return null;
	}

	private void makeButton(int i, Image image, CaDoodleOperation op) {
		if (op == null)
			return;
		ArrayList<CaDoodleOperation> operations = ap.get().getOperations();
		op.setCaDoodleFile(ap.get());
		try {

			List<CSG> state = ap.get().getStateAtOperation(op);
			int myIndex = i;
			List<CSG> previous = (myIndex == 0)
					? new ArrayList<CSG>()
					: ap.get().getStateAtOperation(operations.get(myIndex - 1));

			CountDownLatch latch = new CountDownLatch(1);
			String typeName = op.getClass().getSimpleName();

			BowlerStudio.runLater(() -> {
				// The timeline GridPane is part of the scene graph, so reading its children
				// and adding buttons must happen on the UI thread.
				if (getNodeAt(timeline, myIndex, 0) != null) {
					latch.countDown();
					return;
				}
				addrem = true;
				String text = (myIndex + 1) + ": " + ActiveProject.getTranslation(typeName);
				if (MoveCenter.class.isInstance(op)) {
					if (((MoveCenter) op).isDropMode()) {
						text = (myIndex + 1) + ": " + ActiveProject.getTranslation("MoveCenter.Drop");
					}
				}
				if (AddFromScript.class.isInstance(op)) {

					text = (myIndex + 1) + ": " + ActiveProject.getTranslation("AddFromScript");

				}
				if (AddFromFile.class.isInstance(op) && !ConvertToFileOperation.class.isInstance(op)) {
					AddFromFile af = (AddFromFile) op;
					try {
						text = (myIndex + 1) + "\n" + ActiveProject.getTranslation("AddFromFile") + " ";
						File file = af.getFile();
						if (file != null) {
							String name = file.getName();
							// text+=name+" ";
							String[] split = name.split("\\.");
							text += split[1].toUpperCase();
						}
					} catch (Exception e) {
						Log.error(e);
					}

				}
				ButtonWithOverlayImage toAdd = new ButtonWithOverlayImage(text, image, buttonSize, buttonSize / 3.0, 5);
				if (AddFromScript.class.isInstance(op) || AddFromFile.class.isInstance(op)
						|| Sweep.class.isInstance(op)) {
					setupCheckBox(timelineAddOpShow, toAdd, op);
				} else if (Mirror.class.isInstance(op)) {
					setupCheckBox(timelineMirrorShow, toAdd, op);
				} else if (MoveCenter.class.isInstance(op)) {
					setupCheckBox(timelineMoveObjectShow, toAdd, op);
				} else if (Resize.class.isInstance(op)) {
					setupCheckBox(timelineResizeShow, toAdd, op);
				} else if (Align.class.isInstance(op)) {
					setupCheckBox(timelineAllignShow, toAdd, op);
				} else if (Group.class.isInstance(op) || UnGroup.class.isInstance(op)) {
					setupCheckBox(timelineGroupShow, toAdd, op);
				} else if (Hide.class.isInstance(op) || Show.class.isInstance(op)) {
					setupCheckBox(timelineHideShow, toAdd, op);
				} else if (FilletChamfer.class.isInstance(op)) {
					setupCheckBox(timelineFilletShow, toAdd, op);
				} else if (ExtrudeSurface.class.isInstance(op)) {
					setupCheckBox(timelineExtrudeShow, toAdd, op);
				} else if (RadialDistribution.class.isInstance(op)) {
					setupCheckBox(timelineRadialShow, toAdd, op);
				} else if (LinearDistribution.class.isInstance(op)) {
					setupCheckBox(timelineLinearShow, toAdd, op);
				} else if (BezierLoftOperation.class.isInstance(op)) {
					setupCheckBox(timelineBezierLoftShow, toAdd, op);
				} else if (Delete.class.isInstance(op)) {
					setupCheckBox(timelineDeleteShow, toAdd, op);
				} else {
					setupCheckBox(timelineOtherShow, toAdd, op);
				}
				buttons.add(toAdd);

				int my = myIndex;
				ContextMenu contextMenu = new ContextMenu();
				toAdd.addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
					session.setKeyBindingFocus();
					if (ap.get().isRegenerating() || !ap.get().isInitialized())
						return;
					BowlerStudio.runLater(() -> {
						if (event.getButton() == MouseButton.PRIMARY) {
							int index = ap.get().getCurrentIndex() - 1;
							Button button = buttons.get(index < 0 ? 0 : index);
							contextMenu.hide();
							if (button == toAdd)
								return;
							for (CSG c : state)
								engine.removeObject(c);
							new Thread(() -> {
								ap.get().moveToOpIndex(my);
							}).start();

						}
						if (event.getButton() == MouseButton.SECONDARY && myIndex > 0) {
							// Show context menu where the mouse was clicked
							contextMenu.show(toAdd, event.getScreenX(), event.getScreenY());
							new Thread(() -> {
								try {
									Thread.sleep(3000);
								} catch (InterruptedException e) {
									com.neuronrobotics.sdk.common.Log.error(e);
								}
								BowlerStudio.runLater(() -> contextMenu.hide());
							}).start();
						}
					});
				});
				int myButtonIndex = myIndex;
				toAdd.addEventHandler(MouseEvent.MOUSE_ENTERED, event -> {
					int index = ap.get().getCurrentIndex() - 1;
					if (index != myButtonIndex)
						for (CSG c : state) {
							if (c.isInGroup())
								continue;
							if (c.isHide())
								continue;
							CSG prev = getSameName(c, previous);
							boolean b = !boundsSame(prev, c);
							if (prev != null) {
								if (prev.isHide() && !c.isHide())
									b = true;
								if (prev.isHole() != c.isHole())
									b = true;
							}
							if (b || prev == null)
								engine.addObject(c, null, 0.4, ap.get().getCsgDBinstance());
						}
				});
				toAdd.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
					int index = ap.get().getCurrentIndex() - 1;
					if (index != myButtonIndex)
						for (CSG c : state)
							engine.removeObject(c);
				});

				Separator verticalSeparator = new Separator();
				verticalSeparator.setOrientation(Orientation.VERTICAL);
				verticalSeparator.setPrefHeight(80); // Set height to 80 units
				// timeline.getChildren().add(verticalSeparator);

				// Create a delete menu item
				MenuItem deleteItem = new MenuItem(ActiveProject.getTranslation("timeline.delete"));
				deleteItem.getStyleClass().add("image-button-focus");
				deleteItem.setOnAction(event -> {
					if (ap.get().isRegenerating() || !ap.get().isInitialized())
						return;
					toAdd.setDisable(true);
					buttons.remove(toAdd);
					timeline.getChildren().remove(toAdd.hbox);
					try {
						ap.get().deleteOperation(op);
						for (CSG c : state)
							engine.removeObject(c);
					} catch (FailedToApplyOperation t) {
						Log.error(t);
					}
				});

				deleteItem.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
					int index = ap.get().getCurrentIndex() - 1;
					if (index != myButtonIndex)
						for (CSG c : state)
							engine.removeObject(c);
				});
				// Add the delete item to the context menu
				contextMenu.getItems().add(deleteItem);

				// Add "Delete all after" to the timeline context menu
				MenuItem deleteAfterItem = new MenuItem(ActiveProject.getTranslation("timeline.deleteAll"));
				deleteAfterItem.setOnAction(event -> {
					contextMenu.hide();
					if (ap.get().isRegenerating() || !ap.get().isInitialized())
						return;
					contextMenu.hide();
					for (CSG c : state)
						engine.removeObject(c);
					new Thread(() -> {
						if (my != ap.get().getCurrentIndex())
							ap.get().moveToOpIndex(my);
						ap.get().deleteTailFromCurrent();
					}).start();

				});
				contextMenu.getItems().add(deleteAfterItem);
				// unfreeze
				MenuItem unfreeze = new MenuItem(ActiveProject.getTranslation("timeline.unfreeze"));
				unfreeze.setOnAction(event -> {
					boolean started = false;
					try {
						SplashManager.renderSplashFrame(1, "Un-Freezing");

						timeline.getChildren().clear();
						session.clearScreen();
						new Thread(() -> {
							boolean completed = false;
							try {
								ap.unfreezeTimeline(myIndex);
								completed = true;
							} catch (InterruptedException e) {
								Thread.currentThread().interrupt();
							} catch (Exception e) {
								Log.error(e);
							} finally {
								if (completed)
									SplashManager.closeSplash();
								else
									SplashManager.closeSplashOnFailure();
							}
						}).start();
						started = true;
					} finally {
						if (!started)
							SplashManager.closeSplashOnFailure();
					}

				});
				if (ap.get().getFrozenIndex() == myIndex) {

					contextMenu.getItems().add(unfreeze);
				} else {
					// freeze
					MenuItem freeze = new MenuItem(ActiveProject.getTranslation("timeline.freeze"));
					freeze.setOnAction(event -> {
						new Thread(() -> {
							ap.get().setFrozenIndex(myIndex);
							if (myIndex > ap.get().getCurrentIndex()) {
								ap.get().moveToOpIndex(my);
							}
							BowlerKernel.runLater(() -> {
								for (int j = 0; j < myIndex; j++) {
									timeline.getChildren().remove(buttons.get(j).hbox);
								}
								contextMenu.getItems().remove(freeze);
								contextMenu.getItems().add(unfreeze);

							});
						}).start();

					});
					contextMenu.getItems().add(freeze);
				}

				boolean value = ap.get().getFrozenIndex() > myIndex;
				if (!value)
					timeline.add(toAdd.hbox, myIndex, 0);
				latch.countDown();
			});
			// synchronize the thred to the UI operation completion
			latch.await(100, TimeUnit.MILLISECONDS);
			// Add event handler for right-click
		} catch (Exception ex) {
			com.neuronrobotics.sdk.common.Log.error(ex);
		}
	}

	private void setupCheckBox(CheckBox tmp, ButtonWithOverlayImage toAdd, CaDoodleOperation op) {
		if (buttonTypes.get(tmp) == null) {
			buttonTypes.put(tmp, new ArrayList<ButtonWithOverlayImage>());
		}
		ArrayList<ButtonWithOverlayImage> moveButtons = buttonTypes.get(tmp);
		if (!timelineShowButtons.getChildren().contains(tmp)) {
			moveButtons.clear();
			timelineShowButtons.getChildren().add(new Separator(Orientation.VERTICAL));
			timelineShowButtons.getChildren().add(tmp);
			tmp.setOnAction((ev) -> {
				setupCheckboxEvent(moveButtons, tmp);
			});
		}
		if (hideLabel == null)
			hideLabel = ActiveProject.getTranslation("timeline.hideobj");
		Tooltip tt = tmp.getTooltip();
		String translation = ActiveProject.getTranslation(op.getClass().getSimpleName());

		if (tt == null)
			tt = new Tooltip(hideLabel + " : " + translation);
		else {
			if (!tt.getText().contains(translation)) {
				tt = new Tooltip(tt.getText() + " , " + translation);
			}
		}
		tmp.setTooltip(tt);
		moveButtons.add(toAdd);
		if (tmp.getGraphic() != null)
			toAdd.setButtonImageType(tmp.getGraphic().getStyleClass());
	}

	private void setupCheckboxEvent(ArrayList<ButtonWithOverlayImage> moveButtons, CheckBox cb) {
		boolean value = !cb.isSelected();
		for (ButtonWithOverlayImage b : moveButtons) {
			b.getGraphic().setVisible(!value);
		}
		if (!cb.isSelected())
			timelineShowAll.setSelected(false);
	}

	public void clear() {
		// com.neuronrobotics.sdk.common.Log.debug("Old Timeline buttons cleared");
		if (buttons != null)
			buttons.clear();
		if (timeline != null)
			timeline.getChildren().clear();

		showAllAction = e -> {
			for (CheckBox cb : boxes) {
				cb.setSelected(timelineShowAll.isSelected());
				EventHandler<ActionEvent> onAction = cb.getOnAction();
				if (onAction != null)
					onAction.handle(e);
			}
		};
		timelineShowAll.setSelected(true);
		timelineShowAll.setOnAction(showAllAction);
		timelineShowButtons.getChildren().clear();
	}

	public void updateSelected(LinkedHashSet<CSG> selected) {
		if (!ap.isOpen())
			return;
		CaDoodleFile caDoodleFile = ap.get();
		ArrayList<CaDoodleOperation> operations = caDoodleFile.getOperations();
		int index = caDoodleFile.getCurrentIndex() - 1;

		for (int i = 0; ((i < operations.size()) && (i < buttons.size())); i++) {
			CaDoodleOperation op = operations.get(i);
			if (op == null)
				continue;
			ButtonWithOverlayImage b = buttons.get(i);
			boolean applyToMe = false;
			if (index >= buttons.size())
				continue;
			for (String s : op.getNamesAddedInThisOperation()) {
				for (CSG p : selected) {
					if (s.contentEquals(p.getName()))
						applyToMe = true;
				}
			}
			// Determine the desired states
			String desiredButtonClass = applyToMe ? "image-button-highlight" : "image-button";
			String desiredSeparatorClass = (i == index) ? "timeline-place" : "separator";

			// Guard button style — only touch it if it doesn't already match
			List<String> btnClasses = b.getStyleClass();
			if (btnClasses.size() != 1 || !btnClasses.get(0).equals(desiredButtonClass)) {
				btnClasses.clear();
				btnClasses.add(desiredButtonClass);
			}

			// Guard separator style — only touch it if it doesn't already match
			List<String> sepClasses = b.separator.getStyleClass();
			if (sepClasses.size() != 1 || !sepClasses.get(0).equals(desiredSeparatorClass)) {
				sepClasses.clear();
				if (i == index) {
					sepClasses.add("separator"); // separator is always the base
					sepClasses.add("timeline-place"); // then stack the active class on top
				}
			}
		}

	}

	public void setOpenState(boolean timelineOpen) {
		this.timelineOpen = timelineOpen;
		if (timelineOpen)
			session.save();
	}

} // TimelineManager
