package com.neuronrobotics.bowlerstudio;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;

class VitaminPreviewLayoutTest {
	@Test
	void previewFitsTheScreenWithoutCoveringTheHoverTarget() {
		Rectangle2D[] screens = {new Rectangle2D(0, 0, 1024, 768), new Rectangle2D(-1920, 0, 1920, 1080),
				new Rectangle2D(0, -900, 1440, 900)};
		for (Rectangle2D screen : screens) {
			for (double x : new double[]{screen.getMinX() - 50, screen.getMinX() + 20,
					screen.getMinX() + screen.getWidth() / 2, screen.getMaxX() - 60}) {
				for (double y : new double[]{screen.getMinY() + 10, screen.getMinY() + screen.getHeight() / 2,
						screen.getMaxY() - 70}) {
					Bounds anchor = new BoundingBox(x, y, 112, 84);
					Rectangle2D result = VitaminPreviewLayout.place(screen, anchor, 1440, 1080).get();
					assertTrue(screen.contains(result));
					assertFalse(result.intersects(x, y, anchor.getWidth(), anchor.getHeight()));
					assertTrue(result.getWidth() > anchor.getWidth());
					assertEquals(4.0 / 3.0, (result.getWidth() - VitaminPreviewLayout.PADDING)
							/ (result.getHeight() - VitaminPreviewLayout.PADDING), 0.000001);
				}
			}
		}
	}

	@Test
	void fillsAvailableSpaceInsteadOfUsingAFixedSmallPreview() {
		Rectangle2D result = VitaminPreviewLayout
				.place(new Rectangle2D(0, 0, 1920, 1080), new BoundingBox(1750, 100, 112, 84), 1440, 1080).get();
		assertTrue(result.getWidth() > 1000);
	}

	@Test
	void noAvailableAreaIsAnExplicitEmptyResult() {
		Optional<Rectangle2D> result = VitaminPreviewLayout.place(new Rectangle2D(0, 0, 100, 100),
				new BoundingBox(0, 0, 100, 100), 1440, 1080);
		assertFalse(result.isPresent());
		assertThrows(IllegalArgumentException.class, () -> VitaminPreviewLayout.place(new Rectangle2D(0, 0, 100, 100),
				new BoundingBox(0, 0, 10, 10), 0, 100));
	}
}
