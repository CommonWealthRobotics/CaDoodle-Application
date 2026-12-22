package com.commonwealthrobotics;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AbstractAddFrom;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.AddFromFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CadoodleConcurrencyException;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.transform.Affine;

public class ShapePalletMyDoodles {

	//private ComboBox<String> shapeCategory;
	private GridPane objectPallet;
	private SelectionSession session;
	private ActiveProject ap;
	private WorkplaneManager workplane;

	public ShapePalletMyDoodles(GridPane objectPallet, SelectionSession session, ActiveProject ap,
			WorkplaneManager workplane) {
		//this.shapeCategory = shapeCategory;
		this.objectPallet = objectPallet;
		this.session = session;
		this.ap = ap;
		this.workplane = workplane;
	}

	public String getName() {
		return ap.getTranslation("MyDoodles");
	}

	public void activate(PaletteLoadSession.Load load) throws Throwable {
		if (!load.isCurrent())
			return;
		List<CaDoodleFile> projects = ap.getProjects();
		int i = 0;
		for (CaDoodleFile project : projects) {
			if (!load.isCurrent())
				return;
			if (project.getMyProjectName().equals(ap.get().getMyProjectName()) || project.isIgnore())
				continue;
			try {
				setupButton(load, project, i % 3, i / 3);
			} catch (Throwable failure) {
				if (load.isCurrent())
					com.neuronrobotics.sdk.common.Log.error(failure);
			}
			i++;
		}
	}

	public void setupButton(PaletteLoadSession.Load load, CaDoodleFile caDoodleFile, int col, int row)
			throws Throwable {
		if (!load.isCurrent())
			return;
		if (caDoodleFile.getMyProjectName().contentEquals(ap.get().getMyProjectName()))
			throw new RuntimeException("You can not reference yourself in a model");
		String name = caDoodleFile.getMyProjectName();

		if (!caDoodleFile.get3mfThumbnailFile().exists())
			throw new IOException("Missing thumbnail for " + name);
		List<CSG> in = CSG.fromThreeMF(caDoodleFile.get3mfThumbnailFile().toPath());
		if (!load.isCurrent())
			return;
		Image thumb = caDoodleFile.loadImageFromFile();
		load.publish(() -> {
			Tooltip hover = new Tooltip(name);
			Button button = new Button();
			button.setTooltip(hover);
			button.getStyleClass().add("image-button");
			objectPallet.add(button, col, row);
			ImageView tIv = new ImageView(TimelineManager.resizeImage(thumb, 50, 50, 0));
			ImageView toolimage = new ImageView(thumb);

			toolimage.setFitHeight(300);
			toolimage.setFitWidth(300);
			hover.setGraphic(toolimage);
			hover.setContentDisplay(ContentDisplay.TOP);
			// tIv.setFitHeight(50);
			// tIv.setFitWidth(50);
			button.setGraphic(tIv);
			button.setOnMousePressed(ev -> {
				new Thread(() -> {
					session.setMode(SpriteDisplayMode.PLACING);
					workplane.setIndicator(in, new Affine());
					boolean workplaneInOrigin = !workplane.isWorkplaneNotOrigin();
					com.neuronrobotics.sdk.common.Log.debug("Is Workplane set " + workplaneInOrigin);
					workplane.setOnSelectEvent(() -> {
						new Thread(() -> {
							session.setMode(SpriteDisplayMode.Default);
							if (workplane.isClicked())
								try {
									TransformNR currentAbsolutePose = workplane.getCurrentAbsolutePose();
									AddFromFile addFromFile = new AddFromFile();
									AbstractAddFrom setAddFromScript = addFromFile.set(caDoodleFile.getSelf(), ap.get())
											.setLocation(currentAbsolutePose);
									ap.addOp(setAddFromScript).join();
									List<String> namesAdded = setAddFromScript.getNamesAddedInThisOperation();
									ArrayList<String> namesBack = new ArrayList<String>();
									namesBack.addAll(namesAdded);
									session.selectAll(namesAdded);
									if (!workplane.isClicked())
										return;
									workplane.completeObjectPlacement(workplaneInOrigin);
									workplane.placeWorkplaneVisualization();
								} catch (CadoodleConcurrencyException e) {
									com.neuronrobotics.sdk.common.Log.error(e);
								} catch (InterruptedException e) {
									com.neuronrobotics.sdk.common.Log.error(e);
								}

						}).start();
					});
					workplane.activate();

				}).start();
				session.setKeyBindingFocus();
			});
		});
	}

}
