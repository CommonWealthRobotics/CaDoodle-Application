package com.commonwealthrobotics.controls;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.DepthTest;
import javafx.scene.effect.BlendMode;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.DrawMode;
import javafx.scene.shape.MeshView;

/** Scene-only views of manager-owned markers; never part of document selection or physics meshes. */
public final class RobotFiducialDisplay {
	private RobotFiducialDisplay() {
	}

	static boolean isMarker(CSG shape) {
		return shape.getStorage().getValue(RobotFiducialGeometry.OWNER_KEY).isPresent();
	}

	static Set<String> activeRobots(List<CSG> state) {
		Set<String> names = new LinkedHashSet<>();
		for (CSG shape : state) {
			if (!isMarker(shape))
				shape.getMobileBaseName().ifPresent(names::add);
		}
		return names;
	}

	static List<CSG> collect(List<CSG> state, Function<String, List<CSG>> provider) {
		List<CSG> markers = new ArrayList<>();
		Set<CSG> seen = Collections.newSetFromMap(new IdentityHashMap<CSG, Boolean>());
		for (String name : activeRobots(state))
			for (CSG marker : provider.apply(name))
				if (seen.add(marker))
					markers.add(marker);
		return markers;
	}

	static List<CSG> collect(CaDoodleFile file, List<CSG> state) {
		return collect(state, name -> {
			MobileBaseBuilder builder = file.getRobots().get(name);
			if (builder == null)
				return Collections.emptyList();
			MobileBaseCadManager manager = builder.getCadManager();
			return manager.getFiducials(file.getCsgDBinstance(), builder.getMobileBase());
		});
	}

	/** Called on the scene thread; the returned cleanup removes only these views. */
	static Runnable attach(BowlerStudio3dEngine engine, List<CSG> markers) {
		List<MeshView> views = new ArrayList<>();
		Runnable cleanup = () -> {
			for (MeshView view : views)
				engine.removeUserNode(view);
			views.clear();
		};
		try {
			for (CSG marker : markers) {
				MeshView view = marker.newMesh();
				view.setMouseTransparent(true);
				PhongMaterial material = (PhongMaterial) view.getMaterial();
				material.setDiffuseColor(new Color(0.25, 0.25, 0.25, 0.55));
				material.setSpecularColor(new Color(0.55, 0.55, 0.55, 1));
				view.setCullFace(CullFace.BACK);
				view.setDrawMode(DrawMode.FILL);
				view.setDepthTest(DepthTest.ENABLE);
				view.setBlendMode(BlendMode.SRC_OVER);
				views.add(view);
				engine.addUserNode(view);
			}
		} catch (RuntimeException | Error failure) {
			cleanup.run();
			throw failure;
		}
		return cleanup;
	}
}
