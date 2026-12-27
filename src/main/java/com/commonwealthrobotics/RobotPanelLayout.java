package com.commonwealthrobotics;

import javafx.scene.Cursor;
import javafx.scene.control.TabPane;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.Region;
import javafx.scene.shape.Rectangle;

/** Content-independent sizing and right-edge dragging for the Robot drawer. */
public final class RobotPanelLayout {
	static final double DEFAULT_WIDTH = 360.0;
	static final double MIN_WIDTH = 180.0;
	static final double MAX_WIDTH = 520.0;
	static final double HANDLE_WIDTH = 7.0;
	private final AnchorPane holder;
	private double startX;
	private double startWidth;

	public RobotPanelLayout(AnchorPane holder, TabPane tabs) {
		this.holder = holder;
		holder.setPrefWidth(DEFAULT_WIDTH);
		// Keep child measurements from changing the user's chosen drawer width;
		holder.minWidthProperty().bind(holder.prefWidthProperty());
		holder.maxWidthProperty().bind(holder.prefWidthProperty());
		tabs.setMinWidth(0);
		AnchorPane.setRightAnchor(tabs, HANDLE_WIDTH);
		Rectangle clip = new Rectangle();
		clip.widthProperty().bind(holder.widthProperty());
		clip.heightProperty().bind(holder.heightProperty());
		holder.setClip(clip);
		Region handle = new Region();
		handle.getStyleClass().add("component-tree-resize-handle");
		handle.setCursor(Cursor.H_RESIZE);
		handle.setMinWidth(HANDLE_WIDTH);
		handle.setPrefWidth(HANDLE_WIDTH);
		handle.setMaxWidth(HANDLE_WIDTH);
		AnchorPane.setTopAnchor(handle, 0.0);
		AnchorPane.setBottomAnchor(handle, 0.0);
		AnchorPane.setRightAnchor(handle, 0.0);
		handle.setOnMousePressed(event -> {
			startX = event.getSceneX();
			startWidth = holder.getWidth() > 0 ? holder.getWidth() : holder.getPrefWidth();
			event.consume();
		});
		handle.setOnMouseDragged(event -> {
			holder.setPrefWidth(Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, startWidth + event.getSceneX() - startX)));
			event.consume();
		});
		holder.getChildren().add(handle);
	}

	public void setOpen(boolean open) {
		holder.setVisible(open);
		holder.setManaged(open);
	}
}
