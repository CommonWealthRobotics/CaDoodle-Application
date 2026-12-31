package com.commonwealthrobotics;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import javafx.application.Platform;

import com.commonwealthrobotics.controls.SelectionSession;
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
	private final AtomicLong revision = new AtomicLong();
	private final HashMap<OperationBinding, ButtonWithOverlayImage> operationButtons = new HashMap<>();
	private Optional<CaDoodleFile> displayedFile = Optional.empty();
	private final HashMap<OperationBinding, List<Node>> previews = new HashMap<>();
	private SelectionSession session;

	private BowlerStudio3dEngine engine;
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


			@Override
			public void onWorkplaneChange(TransformNR newWP) {
			}

			@Override
			public void onUpdate(List<CSG> currentState, CaDoodleOperation source, CaDoodleFile file) {
				onFx(() -> {
					if (ap.isOpen() && file == ap.get() && displayedFile.filter(shown -> shown == file).isPresent()
							&& !file.isRegenerating() && file.isInitialized())
						refreshIndicator(file);
				});
			}

			@Override
			public void onSaveSuggestion() {
			}

			@Override
			public void onRegenerateStart(CaDoodleOperation source) {
				onFx(TimelineManager.this::clearPreviews);

			}

			@Override
			public void onRegenerateDone() {
				update(false);

			}

			@Override
			public void onInitializationStart() {
				clear();
			}

			@Override
			public void onInitializationDone() {
				update(true);
			}

			@Override
			public void onTimelineUpdate(int num, WritableImage imageFile) {
				if (!ap.isOpen())
					return;
				CaDoodleFile file = ap.get();
				List<CaDoodleOperation> operations = file.getOperations();
				if (num < 0 || num >= operations.size())
					return;
				onTimelineUpdate(num, imageFile, operations.get(num), file);
			}

			@Override
			public void onTimelineUpdate(int num, WritableImage imageFile, CaDoodleOperation operation,
					CaDoodleFile file) {
				if (!ap.isOpen() || ap.get() != file)
					return;
				long build = revision.get();
				List<CaDoodleOperation> operations = new ArrayList<>(file.getOperations());
				int index = num >= 0 && num < operations.size() && operations.get(num) == operation
						? num
						: operations.indexOf(operation);
				if (index < 0)
					return;
				OperationBinding binding = operationBinding(operations, index);
				onFx(() -> {
					if (baseBox == null || !isCurrent(file, build) || operationIndex(file, binding) < 0)
						return;
					ensureTimeline(file);
					boolean added = !operationButtons.containsKey(binding);
					makeButton(binding, imageFile);
					refreshIndicator(file);
					if (added && operationIndex(file, binding) == file.getOperations().size() - 1)
						scrollToNewEnd(file);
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

	private static void onFx(Runnable action) {
		if (Platform.isFxApplicationThread())
			action.run();
		else
			Platform.runLater(action);
	}

	private boolean isCurrent(CaDoodleFile file, long build) {
		return ap.isOpen() && file == ap.get() && build == revision.get();
	}

	private void ensureTimeline(CaDoodleFile file) {
		if (!displayedFile.filter(shown -> shown == file).isPresent()) {
			clearContents();
			displayedFile = Optional.of(file);
		}
		if (timeline == null) {
			timeline = new GridPane();
			timeline.setHgap(0);
			timeline.setVgap(20);
			timeline.setAlignment(Pos.CENTER);
		}
		if (!baseBox.getChildren().contains(timeline))
			baseBox.getChildren().add(timeline);
	}

	private void update(boolean rebuild) {
		if (!ap.isOpen())
			return;
		CaDoodleFile file = ap.get();
		long build = rebuild ? revision.incrementAndGet() : revision.get();
		file.setTimelineVisible(timelineOpen);
		onFx(() -> {
			if (baseBox == null || !isCurrent(file, build))
				return;
			clearPreviews();
			if (rebuild)
				clearContents();
			ensureTimeline(file);
			ArrayList<CaDoodleOperation> operations = new ArrayList<>(file.getOperations());
			if (!operationButtons.keySet().stream().allMatch(binding -> operationIndex(file, binding) >= 0)) {
				update(true);
				return;
			}
			boolean added = false;
			for (int i = 0; i < operations.size(); i++) {
				CaDoodleOperation op = operations.get(i);
				OperationBinding binding = operationBinding(operations, i);
				if (!operationButtons.containsKey(binding)) {
					added = true;
					File imageFile = file.getTimelineImageFile(op);
					Image image = new Image(imageFile.toURI().toString());
					makeButton(binding, image);
				}
			}
			orderButtons(file);
			refreshIndicator(file);
			if (rebuild || added)
				scrollToNewEnd(file);
		});
	}

	private void scrollToNewEnd(CaDoodleFile file) {
		if (file.isInitialized() && !file.isRegenerating() && file.getCurrentIndex() == file.getOperations().size()) {
			timelineScroll.applyCss();
			timelineScroll.layout();
			timelineScroll.setHvalue(1.0);
		}
	}

	private void orderButtons(CaDoodleFile file) {
		List<CaDoodleOperation> operations = new ArrayList<>(file.getOperations());
		List<OperationBinding> bindings = operationBindings(operations);
		for (int i = 0; i < operations.size(); i++) {
			ButtonWithOverlayImage button = operationButtons.get(bindings.get(i));
			if (button != null) {
				button.setText(buttonLabel(operations.get(i), i));
				GridPane.setColumnIndex(button.hbox, i);
				if (i < file.getFrozenIndex())
					timeline.getChildren().remove(button.hbox);
				else if (!timeline.getChildren().contains(button.hbox))
					timeline.add(button.hbox, i, 0);
			}
		}
	}

	private void refreshIndicator(CaDoodleFile file) {
		if (!ap.isOpen() || file != ap.get() || file.isRegenerating() || !file.isInitialized())
			return;
		int current = file.getCurrentIndex() - 1;
		List<CaDoodleOperation> operations = new ArrayList<>(file.getOperations());
		Optional<OperationBinding> active = current >= 0 && current < operations.size()
				? Optional.of(operationBinding(operations, current))
				: Optional.empty();
		operationButtons.forEach((binding, button) -> {
			List<String> classes = button.separator.getStyleClass();
			classes.removeAll(Arrays.asList("timeline-block", "timeline-none"));
			if (!classes.contains("separator"))
				classes.add("separator");
			if (active.isPresent() && binding.equals(active.get())) {
				if (!classes.contains("timeline-place"))
					classes.add("timeline-place");
			} else {
				classes.remove("timeline-place");
			}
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

	private static final class OperationBinding {
		final CaDoodleOperation operation;
		final int occurrence;

		OperationBinding(CaDoodleOperation operation, int occurrence) {
			this.operation = operation;
			this.occurrence = occurrence;
		}

		@Override
		public boolean equals(Object other) {
			if (!(other instanceof OperationBinding))
				return false;
			OperationBinding binding = (OperationBinding) other;
			return operation == binding.operation && occurrence == binding.occurrence;
		}

		@Override
		public int hashCode() {
			return 31 * System.identityHashCode(operation) + occurrence;
		}
	}

	private static List<OperationBinding> operationBindings(List<CaDoodleOperation> operations) {
		IdentityHashMap<CaDoodleOperation, Integer> occurrences = new IdentityHashMap<>();
		List<OperationBinding> bindings = new ArrayList<>(operations.size());
		for (CaDoodleOperation operation : operations) {
			int ordinal = occurrences.getOrDefault(operation, 0);
			bindings.add(new OperationBinding(operation, ordinal));
			occurrences.put(operation, ordinal + 1);
		}
		return bindings;
	}

	private static OperationBinding operationBinding(List<CaDoodleOperation> operations, int index) {
		CaDoodleOperation operation = operations.get(index);
		int occurrence = 0;
		for (int i = 0; i < index; i++)
			if (operations.get(i) == operation)
				occurrence++;
		return new OperationBinding(operation, occurrence);
	}

	private static int operationIndex(CaDoodleFile file, OperationBinding binding) {
		List<CaDoodleOperation> operations = file.getOperations();
		int occurrence = 0;
		for (int i = 0; i < operations.size(); i++)
			if (operations.get(i) == binding.operation && occurrence++ == binding.occurrence)
				return i;
		return -1;
	}

	private String buttonLabel(CaDoodleOperation op, int index) {
		String type = op.getClass().getSimpleName();
		if (op instanceof MoveCenter && ((MoveCenter) op).isDropMode())
			type = "MoveCenter.Drop";
		if (op instanceof AddFromScript)
			type = "AddFromScript";
		if (op instanceof AddFromFile && !(op instanceof ConvertToFileOperation)) {
			String text = (index + 1) + "\n" + ActiveProject.getTranslation("AddFromFile") + " ";
			try {
				File sourceFile = ((AddFromFile) op).getFile();
				if (sourceFile != null) {
					String name = sourceFile.getName();
					int dot = name.lastIndexOf('.');
					if (dot >= 0 && dot < name.length() - 1)
						text += name.substring(dot + 1).toUpperCase(Locale.ROOT);
				}
			} catch (Exception e) {
				Log.error(e);
			}
			return text;
		}
		return (index + 1) + ": " + ActiveProject.getTranslation(type);
	}

	private void showPreview(CaDoodleFile file, OperationBinding binding) {
		CaDoodleOperation op = binding.operation;
		clearPreview(binding);
		int index = operationIndex(file, binding);
		if (index < 0 || index == file.getCurrentIndex() - 1)
			return;
		List<CSG> state = file.getStateAtOperation(op);
		List<CSG> previous = index == 0
				? java.util.Collections.emptyList()
				: file.getStateAtOperation(file.getOperations().get(index - 1));
		List<Node> shown = new ArrayList<>();
		previews.put(binding, shown);
		for (CSG c : state) {
			if (c.isInGroup() || c.isHide())
				continue;
			CSG prev = getSameName(c, previous);
			boolean changed = prev == null || !boundsSame(prev, c) || prev.isHide() || prev.isHole() != c.isHole();
			if (changed) {
				Node preview = TimelinePreview.create(c);
				engine.addUserNode(preview);
				shown.add(preview);
			}
		}
	}

	private void clearPreview(OperationBinding binding) {
		List<Node> shown = previews.remove(binding);
		if (shown != null)
			for (Node node : shown)
				engine.removeUserNode(node);
	}

	private void clearPreviews() {
		for (OperationBinding binding : new ArrayList<>(previews.keySet()))
			clearPreview(binding);
	}

	private void makeButton(OperationBinding binding, Image image) {
		CaDoodleOperation op = binding.operation;
		if (op == null || !ap.isOpen())
			return;
		CaDoodleFile file = ap.get();
		long build = revision.get();
		op.setCaDoodleFile(file);
		try {


			onFx(() -> {
				// The timeline GridPane is part of the scene graph, so reading its children
				// and adding buttons must happen on the UI thread.
				if (!isCurrent(file, build) || operationIndex(file, binding) < 0 || timeline == null)
					return;
				ButtonWithOverlayImage existing = operationButtons.get(binding);
				if (existing != null) {
					existing.updatemainImage(image);
					orderButtons(file);
					return;
				}
				int currentIndex = operationIndex(file, binding);
				ButtonWithOverlayImage toAdd = new ButtonWithOverlayImage(buttonLabel(op, currentIndex), image,
						buttonSize, buttonSize / 3.0, 5);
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
				operationButtons.put(binding, toAdd);
				orderButtons(file);

				ContextMenu contextMenu = new ContextMenu();
				toAdd.addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
					if (!isCurrent(file, build) || operationIndex(file, binding) < 0 || file.isRegenerating()
							|| !file.isInitialized())
						return;
					clearPreviews();
					session.setKeyBindingFocus();
					if (event.getButton() == MouseButton.PRIMARY) {
						contextMenu.hide();
						ap.navigateHistory(target -> {
							if (target != file || !isCurrent(file, build))
								return;
							int index = operationIndex(file, binding);
							if (index >= 0)
								file.moveToOpIndex(index);
						});
					} else if (event.getButton() == MouseButton.SECONDARY && operationIndex(file, binding) > 0) {
						contextMenu.show(toAdd, event.getScreenX(), event.getScreenY());
					}
				});
				toAdd.addEventHandler(MouseEvent.MOUSE_ENTERED, event -> {
					if (isCurrent(file, build) && !file.isRegenerating() && file.isInitialized())
						showPreview(file, binding);
				});
				toAdd.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
					if (isCurrent(file, build))
						clearPreview(binding);
				});

				Separator verticalSeparator = new Separator();
				verticalSeparator.setOrientation(Orientation.VERTICAL);
				verticalSeparator.setPrefHeight(80); // Set height to 80 units
				// timeline.getChildren().add(verticalSeparator);

				// Create a delete menu item
				MenuItem deleteItem = new MenuItem(ActiveProject.getTranslation("timeline.delete"));
				deleteItem.getStyleClass().add("image-button-focus");
				deleteItem.setOnAction(event -> {
					if (!isCurrent(file, build) || file.isRegenerating() || !file.isInitialized()
							|| operationIndex(file, binding) < 0)
						return;
					toAdd.setDisable(true);
					timeline.getChildren().remove(toAdd.hbox);
					try {
						clearPreview(binding);
						file.deleteOperation(op);
					} catch (FailedToApplyOperation t) {
						Log.error(t);
					}
				});

				deleteItem.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
					if (isCurrent(file, build))
						clearPreview(binding);
				});
				// Add the delete item to the context menu
				contextMenu.getItems().add(deleteItem);

				// Add "Delete all after" to the timeline context menu
				MenuItem deleteAfterItem = new MenuItem(ActiveProject.getTranslation("timeline.deleteAll"));
				deleteAfterItem.setOnAction(event -> {
					contextMenu.hide();
					if (!isCurrent(file, build) || file.isRegenerating() || !file.isInitialized()
							|| operationIndex(file, binding) < 0)
						return;
					contextMenu.hide();
					clearPreview(binding);
					ap.navigateHistory(target -> {
						if (target != file || !isCurrent(file, build))
							return;
						int index = operationIndex(file, binding);
						if (index < 0)
							return;
						file.moveToOpIndex(index);
						file.deleteTailFromCurrent();
					});

				});
				contextMenu.getItems().add(deleteAfterItem);
				// unfreeze
				MenuItem unfreeze = new MenuItem(ActiveProject.getTranslation("timeline.unfreeze"));
				unfreeze.setOnAction(event -> {
					if (!isCurrent(file, build) || file.isRegenerating() || !file.isInitialized()
							|| operationIndex(file, binding) < 0
							|| operationIndex(file, binding) != file.getFrozenIndex())
						return;
					clearPreview(binding);
					boolean started = false;
					try {
						SplashManager.renderSplashFrame(1, "Un-Freezing");

						timeline.getChildren().clear();
						session.clearScreen();
						new Thread(() -> {
							boolean completed = false;
							try {
								if (!isCurrent(file, build))
									return;
								int index = operationIndex(file, binding);
								if (index < 0 || index != file.getFrozenIndex())
									return;
								ap.unfreezeTimeline(index);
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
				{
					// freeze
					MenuItem freeze = new MenuItem(ActiveProject.getTranslation("timeline.freeze"));
					freeze.setOnAction(event -> {
						if (!isCurrent(file, build) || file.isRegenerating() || !file.isInitialized())
							return;
						clearPreview(binding);
						ap.navigateHistory(target -> {
							if (target != file || !isCurrent(file, build))
								return;
							int index = operationIndex(file, binding);
							if (index < 0)
								return;
							file.setFrozenIndex(index);
							if (file.getCurrentIndex() <= index)
								file.moveToOpIndex(index);
							onFx(() -> {
								if (!isCurrent(file, build))
									return;
								int frozenIndex = operationIndex(file, binding);
								if (frozenIndex < 0)
									return;
								for (int j = 0; j < frozenIndex; j++) {
									ButtonWithOverlayImage button = operationButtons
											.get(operationBinding(file.getOperations(), j));
									if (button != null)
										timeline.getChildren().remove(button.hbox);
								}
								contextMenu.getItems().removeAll(freeze, unfreeze);
								contextMenu.getItems().add(unfreeze);
							});
						});

					});
					contextMenu.setOnShowing(event -> {
						contextMenu.getItems().removeAll(freeze, unfreeze);
						if (isCurrent(file, build))
							contextMenu.getItems()
									.add(file.getFrozenIndex() == operationIndex(file, binding) ? unfreeze : freeze);
					});
				}

				orderButtons(file);
				refreshIndicator(file);
			});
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
		long build = revision.incrementAndGet();
		onFx(() -> {
			if (build == revision.get())
				clearContents();
		});
	}

	private void clearContents() {
		clearPreviews();
		displayedFile = Optional.empty();
		operationButtons.clear();
		buttonTypes.clear();
		if (timeline != null)
			timeline.getChildren().clear();
		if (timelineShowAll == null)
			return;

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
		if (!Platform.isFxApplicationThread()) {
			LinkedHashSet<CSG> snapshot = new LinkedHashSet<>(selected);
			onFx(() -> updateSelected(snapshot));
			return;
		}
		if (!ap.isOpen())
			return;
		CaDoodleFile caDoodleFile = ap.get();
		List<CaDoodleOperation> operations = new ArrayList<>(caDoodleFile.getOperations());
		List<OperationBinding> bindings = operationBindings(operations);

		for (int i = 0; (i < operations.size()); i++) {
			CaDoodleOperation op = operations.get(i);
			if (op == null)
				continue;
			ButtonWithOverlayImage b = operationButtons.get(bindings.get(i));
			if (b == null)
				continue;
			boolean applyToMe = false;
			for (String s : op.getNamesAddedInThisOperation()) {
				for (CSG p : selected) {
					if (s.contentEquals(p.getName()))
						applyToMe = true;
				}
			}
			// Determine the desired states
			String desiredButtonClass = applyToMe ? "image-button-highlight" : "image-button";

			// Guard button style — only touch it if it doesn't already match
			List<String> btnClasses = b.getStyleClass();
			if (btnClasses.size() != 1 || !btnClasses.get(0).equals(desiredButtonClass)) {
				btnClasses.clear();
				btnClasses.add(desiredButtonClass);
			}

		}
		refreshIndicator(caDoodleFile);

	}

	public void setOpenState(boolean timelineOpen) {
		this.timelineOpen = timelineOpen;
		if (timelineOpen)
			session.save();
	}

} // TimelineManager
