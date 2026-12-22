package com.commonwealthrobotics;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Paths;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.stream.Stream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import javax.imageio.ImageIO;

import com.neuronrobotics.bowlerstudio.creature.ThumbnailImage;
import com.neuronrobotics.bowlerstudio.scripting.CuratedColorPalette;
import com.neuronrobotics.bowlerstudio.scripting.DownloadManager;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AbstractAddFrom;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromScript;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Sweep;
import com.neuronrobotics.bowlerstudio.vitamins.Vitamins;
import com.neuronrobotics.sdk.common.Log;

import static com.neuronrobotics.bowlerstudio.scripting.DownloadManager.*;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;

public class ShapePalletButtonResources {
	javafx.scene.image.Image image = null;
	CSG indicator = null;
	File imageFile = null;
	File stlFile = null;
	private ThumbnailImage imageengine;

	private static void cleanupOldThumbnails(File dir, String baseName, File current) {
		File[] cached = dir.listFiles();
		if (cached == null)
			return;

		for (File file : cached) {
			if (file.equals(current))
				continue;

			String name = file.getName();
			boolean oldThumbnail = name.equals(baseName + ".png")
					|| (name.startsWith(baseName + "-v") && name.endsWith(".png"));
			if (oldThumbnail && !file.delete())
				Log.debug("Unable to remove stale thumbnail " + file.getAbsolutePath());
		}
	}

	public ShapePalletButtonResources(HashMap<String, String> key, String typeOfShapes, String name, ActiveProject ap) {
		String pluginType = key.get("plugin");

		boolean isPluginMissing = false;
		if (pluginType != null) {
			isPluginMissing = !DownloadManager.isDownloadedAlready(pluginType);
		}
		// String absolutePath = ConfigurationDatabase.getAppDataDirectory().toString();
		String absolutePath = ScriptingEngine.getWorkspace().getAbsolutePath() + delim() + "uicache";
		File dir = new File(absolutePath);
		if (!dir.exists())
			dir.mkdirs();
		imageFile = new File(
				absolutePath + delim() + typeOfShapes + name + "-v" + ThumbnailImage.CACHE_VERSION + ".png");
		stlFile = new File(absolutePath + delim() + typeOfShapes + name + ".stl");
		cleanupOldThumbnails(dir, typeOfShapes + name, imageFile);
		// https://github.com/CommonWealthRobotics/CaDoodle-Application/issues/69
		// if(!OSUtil.isWindows())
		Path previewDirectory;
		try {
			previewDirectory = Files.createTempDirectory(dir.toPath(), "preview-");
		} catch (IOException failure) {
			throw new IllegalStateException("Unable to create isolated palette preview", failure);
		}
		try {
			CaDoodleFile caDoodleFile = new CaDoodleFile().setSelf(previewDirectory.resolve("preview.doodle").toFile());
			if (imageFile.exists() && stlFile.exists()) {
				try {
					indicator = Vitamins.get(caDoodleFile.getCsgDBinstance(), false, stlFile);
					indicator.setColor(Color.WHITE);
					image = new Image(imageFile.toURI().toString());
					return;
				} catch (Throwable t) {
					Log.error("Faulty STL, reloading " + stlFile);
					com.neuronrobotics.sdk.common.Log.error(t);
					stlFile.delete();
				}
			}
			if (isPluginMissing) {
				indicator = new Cube(20).toCSG().toZMin();
				indicator.setColor(Color.WHITE);
				image = new Image(ShapePalletButtonResources.class.getResourceAsStream("pluginMissing.png"));
				return;
			}
			String sweep = key.get("sweep");
			boolean isSweep = (sweep != null) ? Boolean.parseBoolean(sweep) : false;

			// new Thread(() -> {
			AbstractAddFrom set = new AddFromScript().set(key.get("git"), key.get("file")).setPreventBoM(true);
			CaDoodleFile cf = caDoodleFile;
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
					s.set(f, cf).setPreventBoM(true);
					set = s;
				} catch (Exception ex) {
					com.neuronrobotics.sdk.common.Log.error(ex);;
				}
			}

			set.setCaDoodleFile(cf);
			List<CSG> so = set.process(new ArrayList<>());

			for (CSG c : so) {
				c.setColor(CuratedColorPalette.nearest(c.getColor()));
			}
			for (CSG c : so) {
				for (String s : c.getParameters(cf.getCsgDBinstance())) {
					cf.getCsgDBinstance().delete(s);
				}
			}
			if (isSweep)
				try {
					File file = set.getFile();
					file.delete();
				} catch (Exception e) {
					// TODO Auto-generated catch block
					com.neuronrobotics.sdk.common.Log.error(e);
				}

			if (typeOfShapes.toLowerCase().contains("vitamin"))
				for (CSG c : so) {
					c.setIsHole(false);
				}
			try {
				image = getImageengine().get(cf.getCsgDBinstance(), so, imageFile);
				BufferedImage bufferedImage = SwingFXUtils.fromFXImage(image, null);
				try {
					ImageIO.write(bufferedImage, "png", imageFile);
					com.neuronrobotics.sdk.common.Log
							.error("Thumbnail saved successfully to " + imageFile.getAbsolutePath());
				} catch (IOException e) {
					// com.neuronrobotics.sdk.common.Log.error("Error saving image: " +
					// e.getMessage());
					com.neuronrobotics.sdk.common.Log.error(e);
				}
			} catch (Exception e) {
				Log.error(e);
				image = new WritableImage(100, 100);
			}

			indicator = so.get(0);
			if (so.size() > 1) {
				for (int i = 1; i < so.size(); i++)
					indicator = indicator.union(so.get(i));
			}
			indicator.setColor(Color.WHITE);
			try {
				indicator.toStl(Paths.get(stlFile.getAbsolutePath()));
				com.neuronrobotics.sdk.common.Log
						.error("Indicator STL saved successfully to " + stlFile.getAbsolutePath());
			} catch (Exception e) {
				// TODO Auto-generated catch block
				com.neuronrobotics.sdk.common.Log.error(e);
			}
		} finally {
			try (Stream<Path> files = Files.walk(previewDirectory)) {
				files.sorted(Comparator.reverseOrder()).forEach(path -> {
					try {
						Files.deleteIfExists(path);
					} catch (IOException failure) {
						Log.error(failure);
					}
				});
			} catch (IOException failure) {
				Log.error(failure);
			}
		}
	}

	public javafx.scene.image.Image getImage() {
		return image;
	}

	public CSG getIndicator() {

		return indicator;
	}

	public ThumbnailImage getImageengine() {
		if (imageengine == null)
			imageengine = new ThumbnailImage();
		return imageengine;
	}

	public void setImageengine(ThumbnailImage imageengine) {
		this.imageengine = imageengine;
	}
}
