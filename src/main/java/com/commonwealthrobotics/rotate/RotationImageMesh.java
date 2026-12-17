package com.commonwealthrobotics.rotate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javafx.css.CssMetaData;
import javafx.css.StyleConverter;
import javafx.css.Styleable;
import javafx.css.StyleableProperty;
import javafx.css.StyleableStringProperty;
import javafx.scene.DepthTest;
import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

final class RotationImageMesh extends Group {
	private static final CssMetaData<RotationImageMesh, String> IMAGE = new CssMetaData<RotationImageMesh, String>(
			"-fx-image", StyleConverter.getUrlConverter()) {
		@Override
		public boolean isSettable(RotationImageMesh mesh) {
			return !mesh.imageUrl.isBound();
		}

		@Override
		public StyleableProperty<String> getStyleableProperty(RotationImageMesh mesh) {
			return mesh.imageUrl;
		}
	};
	private static final List<CssMetaData<? extends Styleable, ?>> CSS_META_DATA;
	static {
		List<CssMetaData<? extends Styleable, ?>> metadata = new ArrayList<>(Group.getClassCssMetaData());
		metadata.add(IMAGE);
		CSS_META_DATA = Collections.unmodifiableList(metadata);
	}

	private final StyleableStringProperty imageUrl = new StyleableStringProperty() {
		@Override
		protected void invalidated() {
			String url = get();
			setImage(url == null || url.isEmpty() ? null : new Image(url));
		}

		@Override
		public Object getBean() {
			return RotationImageMesh.this;
		}

		@Override
		public String getName() {
			return "imageUrl";
		}

		@Override
		public CssMetaData<RotationImageMesh, String> getCssMetaData() {
			return IMAGE;
		}
	};

	public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
		return CSS_META_DATA;
	}

	@Override
	public List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
		return getClassCssMetaData();
	}

	private final TriangleMesh quad = new TriangleMesh();
	private final MeshView surface = new MeshView(quad);
	private final ImageView hitArea = new ImageView();
	private final PhongMaterial texture = new PhongMaterial(Color.BLACK);
	private final double alpha;
	private Image image;
	private double fitWidth;
	private double fitHeight;

	RotationImageMesh() {
		this(1.0);
	}

	RotationImageMesh(double alpha) {
		if (!(alpha >= 0 && alpha <= 1)) {
			throw new IllegalArgumentException("Alpha must be between zero and one");
		}
		this.alpha = alpha;
		quad.getTexCoords().setAll(0, 0, 1, 0, 1, 1, 0, 1);
		quad.getFaces().setAll(0, 0, 1, 1, 2, 2, 0, 0, 2, 2, 3, 3);
		updateSize();
		texture.setSpecularColor(Color.BLACK);
		surface.setMaterial(texture);
		surface.setCullFace(CullFace.NONE);
		// Use the mesh depth-state path; older Metal quad rendering can retain scene depth testing
		surface.setDepthTest(DepthTest.DISABLE);
		surface.setMouseTransparent(true);
		setDepthTest(DepthTest.DISABLE);
		// An unrendered ImageView retains alpha-aware picking through transparent texture regions
		hitArea.setOpacity(0);
		setPickOnBounds(false);
		getChildren().addAll(surface, hitArea);
	}

	MeshView getSurface() {
		return surface;
	}

	ImageView getPickTarget() {
		return hitArea;
	}

	void setImage(Image image) {
		Image mappedImage = image;
		if (image != null && alpha != 1) {
			PixelReader pixels = image.getPixelReader();
			if (pixels == null) {
				throw new IllegalArgumentException("Alpha requires a loaded, readable image");
			}
			int width = (int) image.getWidth();
			int height = (int) image.getHeight();
			WritableImage faded = new WritableImage(width, height);
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					int argb = pixels.getArgb(x, y);
					int opacity = (int) Math.round((argb >>> 24) * alpha);
					faded.getPixelWriter().setArgb(x, y, (opacity << 24) | (argb & 0x00ffffff));
				}
			}
			mappedImage = faded;
		}
		this.image = image;
		hitArea.setImage(image);
		texture.setDiffuseMap(mappedImage);
		texture.setSelfIlluminationMap(mappedImage);
		updateSize();
	}

	Image getImage() {
		return image;
	}

	void setFitWidth(double fitWidth) {
		this.fitWidth = fitWidth;
		hitArea.setFitWidth(fitWidth);
		updateSize();
	}

	double getFitWidth() {
		return fitWidth;
	}

	void setFitHeight(double fitHeight) {
		this.fitHeight = fitHeight;
		hitArea.setFitHeight(fitHeight);
		updateSize();
	}

	double getFitHeight() {
		return fitHeight;
	}

	private void updateSize() {
		float width = (float) (fitWidth > 0 ? fitWidth : image == null ? 0 : image.getWidth());
		float height = (float) (fitHeight > 0 ? fitHeight : image == null ? 0 : image.getHeight());
		quad.getPoints().setAll(0, 0, 0, width, 0, 0, width, height, 0, 0, height, 0);
	}
}
