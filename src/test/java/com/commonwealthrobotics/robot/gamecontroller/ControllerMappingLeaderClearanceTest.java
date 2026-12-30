package com.commonwealthrobotics.robot.gamecontroller;

import static org.junit.jupiter.api.Assertions.*;

import com.neuronrobotics.sdk.addons.gamepad.PersistantControllerMap;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Shape;
import javafx.scene.transform.Transform;
import javafx.stage.Stage;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@Disabled("Opens a UI window")
class ControllerMappingLeaderClearanceTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static <T> T field(ControllerMappingWizard wizard, String name, Class<T> type) {
		try {
			Field field = ControllerMappingWizard.class.getDeclaredField(name);
			field.setAccessible(true);
			return type.cast(field.get(wizard));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static List<String> indicatedButtons(String canonical) {
		switch (canonical) {
			case "l-trig-button" :
				return Collections.singletonList("lb");
			case "r-trig-button" :
				return Collections.singletonList("rb");
			case "analog-trig" :
				return Collections.singletonList("rt");
			case "x-mode" :
				return Collections.singletonList("x");
			case "y-mode" :
				return Collections.singletonList("y");
			case "a-mode" :
				return Collections.singletonList("a");
			case "b-mode" :
				return Collections.singletonList("b");
			case "select" :
			case "start" :
				return Collections.singletonList(canonical);
			case "arrow-up-down" :
				return Arrays.asList("up", "down");
			case "arrow-left-right" :
				return Arrays.asList("left", "right");
			default :
				return Collections.emptyList();
		}
	}

	private static List<Point2D> scenePoints(Shape connector) {
		List<Point2D> points = new ArrayList<>();
		if (connector instanceof Line) {
			Line line = (Line) connector;
			points.add(line.localToScene(line.getStartX(), line.getStartY()));
			points.add(line.localToScene(line.getEndX(), line.getEndY()));
		} else {
			List<Double> coordinates = ((Polyline) connector).getPoints();
			assertEquals(0, coordinates.size() % 2, "Connector coordinates must be pairs");
			for (int i = 0; i < coordinates.size(); i += 2) {
				points.add(connector.localToScene(coordinates.get(i), coordinates.get(i + 1)));
			}
		}
		assertTrue(points.size() >= 2, "Connector must contain a line segment");
		return points;
	}

	@Test
	void yMappingSitsBetweenXAndBWithoutCrossingXLeader() throws Exception {
		onFx(() -> {
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				Stage stage = field(wizard, "stage", Stage.class);
				Pane leaders = (Pane) stage.getScene().lookup("#mappingLeaders");
				List<Shape> xLeaders = leaders.getChildren().stream()
						.filter(node -> "x-mode".equals(node.getUserData())).map(Shape.class::cast)
						.collect(Collectors.toList());
				List<Shape> yLeaders = leaders.getChildren().stream()
						.filter(node -> "y-mode".equals(node.getUserData())).map(Shape.class::cast)
						.collect(Collectors.toList());
				assertFalse(xLeaders.isEmpty());
				assertFalse(yLeaders.isEmpty());
				for (Shape xLeader : xLeaders) {
					List<Point2D> xPoints = scenePoints(xLeader);
					for (Shape yLeader : yLeaders) {
						List<Point2D> yPoints = scenePoints(yLeader);
						for (int x = 1; x < xPoints.size(); x++) {
							for (int y = 1; y < yPoints.size(); y++) {
								Point2D a = xPoints.get(x - 1), b = xPoints.get(x);
								Point2D c = yPoints.get(y - 1), d = yPoints.get(y);
								assertFalse(Line2D.linesIntersect(a.getX(), a.getY(), b.getX(), b.getY(), c.getX(),
										c.getY(), d.getX(), d.getY()), "X and Y mapping guides cross");
							}
						}
					}
				}
				Node xGroup = stage.getScene().lookup("#xButton").getParent();
				Node yGroup = stage.getScene().lookup("#yButton").getParent();
				Node bGroup = stage.getScene().lookup("#bButton").getParent();
				Bounds xBounds = xGroup.localToScene(xGroup.getBoundsInLocal());
				Bounds yBounds = yGroup.localToScene(yGroup.getBoundsInLocal());
				Bounds bBounds = bGroup.localToScene(bGroup.getBoundsInLocal());
				assertTrue(xBounds.getMaxY() < yBounds.getMinY());
				assertTrue(yBounds.getMaxY() < bBounds.getMinY());
			} finally {
				wizard.close();
			}
		});
	}

	@Test
	void analogTriggerGuideTerminatesAtRightTrigger() throws Exception {
		onFx(() -> {
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				Stage stage = field(wizard, "stage", Stage.class);
				Pane leaders = (Pane) stage.getScene().lookup("#mappingLeaders");
				FxmlJogWidget preview = field(wizard, "preview", FxmlJogWidget.class);
				Node trigger = preview.getNode().lookup("#rt");
				Bounds target = trigger.localToScene(trigger.getBoundsInLocal());
				List<Shape> guides = leaders.getChildren().stream()
						.filter(node -> "analog-trig".equals(node.getUserData())).map(Shape.class::cast)
						.collect(Collectors.toList());
				assertFalse(guides.isEmpty());
				for (Shape guide : guides) {
					List<Point2D> points = scenePoints(guide);
					Point2D endpoint = points.get(points.size() - 1);
					double gap = guide.getStrokeWidth();
					Rectangle2D targetEdge = new Rectangle2D.Double(target.getMinX() - gap, target.getMinY() - gap,
							target.getWidth() + 2 * gap, target.getHeight() + 2 * gap);
					assertTrue(targetEdge.contains(endpoint.getX(), endpoint.getY()),
							"Analog trigger guide must reach RT");
				}
			} finally {
				wizard.close();
			}
		});
	}

	@Test
	void leaderStrokesClearUnrelatedPreviewButtons() throws Exception {
		onFx(() -> {
			ControllerMappingWizard wizard = ControllerMappingWizard.show(null, "Test controller", mapping -> {
			}, () -> {
			});
			try {
				Stage stage = field(wizard, "stage", Stage.class);
				stage.getScene().getRoot().applyCss();
				stage.getScene().getRoot().layout();
				FxmlJogWidget preview = field(wizard, "preview", FxmlJogWidget.class);
				Pane leaders = (Pane) stage.getScene().lookup("#mappingLeaders");
				assertNotNull(leaders);
				Set<Button> buttons = preview.getControllerBody().lookupAll(".button").stream()
						.filter(Button.class::isInstance).map(Button.class::cast).collect(Collectors.toSet());
				assertFalse(buttons.isEmpty(), "Rendered preview must contain buttons");
				List<String> failures = new ArrayList<>();
				int connectorCount = 0;
				for (Node node : leaders.getChildren()) {
					if (!(node instanceof Line) && !(node instanceof Polyline)) {
						continue;
					}
					connectorCount++;
					assertTrue(node.getUserData() instanceof String,
							"Connector " + connectorCount + " requires canonical String userData");
					String canonical = (String) node.getUserData();
					assertTrue(PersistantControllerMap.getDefaultMaps().contains(canonical), canonical);
					Shape connector = (Shape) node;
					List<Point2D> points = scenePoints(connector);
					Transform transform = connector.getLocalToSceneTransform();
					double radius = connector.getStrokeWidth() / 2;
					// Transform the stroke radius into scene-space extents on each axis.
					double paddingX = radius * Math.hypot(transform.getMxx(), transform.getMxy());
					double paddingY = radius * Math.hypot(transform.getMyx(), transform.getMyy());
					for (Button button : buttons) {
						if (indicatedButtons(canonical).contains(button.getId())) {
							continue;
						}
						Bounds bounds = button.localToScene(button.getBoundsInLocal());
						Rectangle2D expanded = new Rectangle2D.Double(bounds.getMinX() - paddingX,
								bounds.getMinY() - paddingY, bounds.getWidth() + 2 * paddingX,
								bounds.getHeight() + 2 * paddingY);
						for (int i = 1; i < points.size(); i++) {
							Point2D start = points.get(i - 1);
							Point2D end = points.get(i);
							if (expanded.intersectsLine(start.getX(), start.getY(), end.getX(), end.getY())) {
								failures.add(canonical + " connector " + connectorCount + " segment " + i + " (" + start
										+ " -> " + end + ") intersects unrelated button #" + button.getId());
							}
						}
					}
				}
				assertTrue(connectorCount > 0, "Rendered wizard must contain mapping connectors");
				assertTrue(failures.isEmpty(), String.join("\n", failures));
			} finally {
				wizard.close();
			}
		});
	}
}
