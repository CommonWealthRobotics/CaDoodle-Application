package com.commonwealthrobotics.robot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import org.eclipse.jgit.api.errors.GitAPIException;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.WorkplaneManager;
import com.commonwealthrobotics.controls.ControlSprites;
import com.commonwealthrobotics.controls.SelectionSession;
import com.commonwealthrobotics.controls.SpriteDisplayMode;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.bowlerstudio.creature.ControllerFeatures;
import com.neuronrobotics.bowlerstudio.creature.ControllerOption;
import com.neuronrobotics.bowlerstudio.creature.LimbOption;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CadoodleConcurrencyException;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.MakeRobot;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.Log;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Affine;

public class RobotLab {

	private SelectionSession session;
	private ActiveProject ap;
	private MobileBaseBuilder builder = null;
	private VBox baseRobotBox;
	private Button makeRobotButton;
	private TabPane robotLabTabPane;
	private Tab bodyTab;
	private Tab headTab;
	private Tab advancedTab;
	private GridPane robotBasePanel;
	private GridPane controllerGrid;
	private ArrayList<ControllerOption> controllers = null;
	private ArrayList<LimbOption> limbOptions = null;
	private WorkplaneManager workplane;
	private VBox controllersVBox;
	private VBox capabilitiesVBox;
	private GridPane wheelOptionGrid;
	private GridPane legsOptionGrid;
	private GridPane armsOptionGrid;
	private VBox controllerConsumedBox;
	private boolean controllersLoaded = false;
	private boolean limmbsLoaded;
	private LimbControlManager manager;
	private boolean updating;
	private final List<RobotOptionTile> optionTiles = new ArrayList<>();
	private final RobotOptionPreview optionPreview;

	public RobotLab(SelectionSession session, ActiveProject ap, VBox baseRobotBox, Button makeRobotButton,
			TabPane robotLabTabPane, Tab bodyTab, Tab headTab, Tab advancedTab, GridPane robotBasePanel,
			GridPane controllerGrid, GridPane controllerFeaturesGrid, WorkplaneManager workplane, VBox controllersVBox,
			VBox controllerConsumedBox, VBox capabilitiesVBox, VBox optionProvide, VBox optionsConsume,
			GridPane wheelOptionGrid, GridPane legsOptionGrid, GridPane armsOptionGrid, BowlerStudio3dEngine engine,
			RulerManager ruler, ControlSprites controlSprites) {
		this.session = session;
		this.ap = ap;
		this.baseRobotBox = baseRobotBox;
		this.makeRobotButton = makeRobotButton;
		this.robotLabTabPane = robotLabTabPane;
		this.bodyTab = bodyTab;
		this.headTab = headTab;
		this.controllerConsumedBox = controllerConsumedBox;
		this.advancedTab = advancedTab;
		this.robotBasePanel = robotBasePanel;
		this.controllerGrid = controllerGrid;
		optionPreview = new RobotOptionPreview(controllerFeaturesGrid, optionProvide, optionsConsume);
		this.workplane = workplane;
		this.controllersVBox = controllersVBox;
		this.capabilitiesVBox = capabilitiesVBox;
		this.wheelOptionGrid = wheelOptionGrid;
		this.legsOptionGrid = legsOptionGrid;
		this.armsOptionGrid = armsOptionGrid;
		session.setUpdateRobotLab(() -> {
			builder = null;
			updateDisplay();
		});
		updateDisplay();
		setManager(new LimbControlManager(engine, session, ap, ruler, workplane, controlSprites));
	}

	public void setRobotLabOpenState(boolean isOpen) {
		if (isOpen) {
			updateDisplay();
		} else {
			builder = null;
			getManager().hide();
		}
	}

	public boolean isFocused() {
		return manager.isFocused() || hasFocusedTextInput(robotLabTabPane);
	}

	private static boolean hasFocusedTextInput(Node node) {
		if (node instanceof TextInputControl && node.isFocused())
			return true;
		// Tab contents belong to the lab even before their skins attach them as children;
		if (node instanceof TabPane) {
			for (Tab tab : ((TabPane) node).getTabs()) {
				if (hasFocusedTextInput(tab.getContent()))
					return true;
			}
		}
		if (node instanceof Parent) {
			for (Node child : ((Parent) node).getChildrenUnmodifiable()) {
				if (hasFocusedTextInput(child))
					return true;
			}
		}
		return false;
	}

	public void onCancel() {
		getManager().hide();
	}

	public void updateDisplay() {
		if (updating)
			return;
		updating = true;
		session.submit(() -> {
			try {
				while (!ap.isOpen()) {
					Thread.sleep(100);
				}
				while (!ap.get().isInitialized()) {
					Thread.sleep(100);
				}
				searchForBuilder();
				setupMainPanel();
				setupControllersPanel();
				setupLimbsPanel();
				setupTabs();
				getManager().update(builder);
			} catch (Exception e) {
				Log.error(e);
			}
			updating = false;
		});

	}

	private void setupMainPanel() {
		BowlerStudio.runLater(() -> {
			controllersVBox.getChildren().clear();
			capabilitiesVBox.getChildren().clear();
			controllerConsumedBox.getChildren().clear();
			if (builder == null) {
				controllersVBox.getChildren().add(new Label(RobotText.text("robot.noBuilder")));
				refreshOptions();
				return;
			}

			ArrayList<AddRobotController> controllers2 = builder.getControllers();
			if (controllers2.size() == 0) {
				controllersVBox.getChildren().add(new Label(RobotText.text("robot.noControllers")));

			} else {
				ControllerFeatures combined = new ControllerFeatures();
				List<ControllerFeatures> requirements = new ArrayList<>();
				int num = 1;
				for (AddRobotController ac : controllers2) {
					ControllerOption controller = ac.getController();
					combined.add(controller.getProvides());
					requirements.add(RobotFeaturesView.orEmpty(controller.getConsumes()));
					controllersVBox.getChildren().add(new Label(RobotText.text("robot.controller.summary", num, RobotText.controllerType(controller.getType()))));
					num++;
				}
				for (AddRobotLimb c : builder.getLimbs()) {
					LimbOption controller = c.getLimbOption();
					combined.add(controller.getProvides());
					requirements.add(RobotFeaturesView.orEmpty(controller.getConsumes()));
				}

				RobotFeaturesView.renderSummary(combined, requirements, capabilitiesVBox, controllerConsumedBox);
				capabilitiesVBox.getChildren().add(0, new Label(RobotText.text("mainwindow.provides")));
				controllerConsumedBox.getChildren().add(0, new Label(RobotText.text("mainwindow.consumes")));
				controllersVBox.getChildren().add(RobotFeaturesView.summaryWarning(combined, requirements));
			}
			refreshOptions();
		});

	}

	private void refreshOptions() {
		for (RobotOptionTile tile : optionTiles)
			tile.refresh();
		optionPreview.refresh();
	}

	private ControllerFeatures availableFeatures() {
		return builder == null ? new ControllerFeatures() : builder.getCapibilities();
	}

	private ControllerFeatures availableForController(ControllerOption option) {
		return availableFeatures().add(option.getProvides());
	}

	private void searchForBuilder() {
		CaDoodleFile caDoodleFile = ap.get();
		if (caDoodleFile != null) {
			HashMap<String, MobileBaseBuilder> robots = caDoodleFile.getRobots();
			if (builder == null) {
				for (String s : robots.keySet()) {
					if (builder != null)
						break;
					for (CSG c : session.getSelectedCSG(session.selectedSnapshot())) {
						Optional<String> mobileBaseName = c.getMobileBaseName();
						if (mobileBaseName.isPresent()) {
							if (mobileBaseName.get().contentEquals(s)) {
								builder = robots.get(s);
								return;
							}
						}
					}
				}
			}
		}
	}

	private void setupTabs() {
		BowlerStudio.runLater(() -> {
			boolean value = session.numberSelected() == 0;
			robotLabTabPane.setDisable(value);
			if (builder == null) {
				if (!baseRobotBox.getChildren().contains(makeRobotButton)) {
					baseRobotBox.getChildren().add(makeRobotButton);
				}

				if (baseRobotBox.getChildren().contains(robotBasePanel))
					baseRobotBox.getChildren().remove(robotBasePanel);
				headTab.setDisable(true);
				advancedTab.setDisable(true);
				if (!value)
					robotLabTabPane.getSelectionModel().select(bodyTab);
			} else {
				if (baseRobotBox.getChildren().contains(makeRobotButton)) {
					baseRobotBox.getChildren().remove(makeRobotButton);
				}

				if (!baseRobotBox.getChildren().contains(robotBasePanel))
					baseRobotBox.getChildren().add(robotBasePanel);
				headTab.setDisable(false);
				advancedTab.setDisable(false);
			}
		});
	}

	private void setupLimbsPanel() {
		if (limmbsLoaded)
			return;
		limmbsLoaded = true;
		try {
			if (limbOptions == null)
				limbOptions = LimbOption.getOptions();
			ArrayList<LimbOption> arms = new ArrayList<LimbOption>();
			ArrayList<LimbOption> legs = new ArrayList<LimbOption>();
			ArrayList<LimbOption> wheels = new ArrayList<LimbOption>();
			for (LimbOption o : limbOptions) {
				switch (o.getType()) {
					case arm :
					case flap :
					case hand :
					case head :
						arms.add(o);
						break;
					case leg :
						legs.add(o);
						break;
					case steerable :
					case wheel :
						wheels.add(o);
						break;
				}
				// break;
			}
			setupLimbOption(arms, armsOptionGrid);
			setupLimbOption(legs, legsOptionGrid);
			setupLimbOption(wheels, wheelOptionGrid);
		} catch (GitAPIException | IOException e) {
			// TODO Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}
	}

	private void setupLimbOption(ArrayList<LimbOption> arms, GridPane armsOptionGrid2) {

		BowlerStudio.runLater(() -> {
			armsOptionGrid2.getChildren().clear();
		});

		for (int i = 0; i < arms.size(); i++) {
			LimbOption o = arms.get(i);
			int col = i % 3;
			int row = i / 3;
			setupAddLimbButton(o, row, col, armsOptionGrid2);
		}

	}

	private void setupControllersPanel() {
		if (controllersLoaded)
			return;
		controllersLoaded = true;
		try {
			if (controllers == null)
				controllers = ControllerOption.getOptions();
			BowlerStudio.runLater(() -> controllerGrid.getChildren().clear());
			for (int i = 0; i < controllers.size(); i++) {
				ControllerOption o = controllers.get(i);
				int col = i % 3;
				int row = i / 3;
				setupAddControllerButton(o, row, col);
				// com.neuronrobotics.sdk.common.Log.debug(o);
			}
		} catch (GitAPIException | IOException e) {
			// TODO Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}
	}

	private void setupAddLimbButton(LimbOption o, int row, int col, GridPane armsOptionGrid2) {
		try {
			o.build(ap.get());
		} catch (IOException e) {
			// TODO Auto-generated catch block
			com.neuronrobotics.sdk.common.Log.error(e);
		}
		BowlerStudio.runLater(() -> {
			RobotOptionTile tile = new RobotOptionTile(o.getName(), RobotText.limbType(o.getType()), o.getImage(), o.getProvides(), o.getConsumes(),
					this::availableFeatures, optionPreview, () -> {
				session.submit(() -> {
					if (!RobotFeaturesView.canAdd(availableFeatures(), o.getConsumes()))
						return;
					CSG indicator = o.getIndicator();
					session.setMode(SpriteDisplayMode.PLACING);
					workplane.setIndicator(indicator, new Affine());
					boolean workplaneInOrigin = !workplane.isWorkplaneNotOrigin();
					com.neuronrobotics.sdk.common.Log.debug("Is Workplane set " + workplaneInOrigin);
					workplane.setOnSelectEvent(() -> {
						session.submit(() -> {
							session.setMode(SpriteDisplayMode.Default);
							if (workplane.isClicked())
								try {
									TransformNR currentAbsolutePose = workplane.getCurrentAbsolutePose()
											.times(LimbOption.LimbRotationOffset);
									AddRobotLimb add = new AddRobotLimb().setLimb(o).setLocation(currentAbsolutePose)
											.setNames(session.selectedSnapshot());
									ap.addOp(add).join();

									List<String> namesAdded = add.getNamesAddedInThisOperation();
									ArrayList<String> namesBack = new ArrayList<String>();
									namesBack.addAll(namesAdded);
									//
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

						});
					});
					workplane.activate();

				});
				session.setKeyBindingFocus();
			});
			optionTiles.add(tile);
			armsOptionGrid2.add(tile, col, row);
		});
	}

	private void setupAddControllerButton(ControllerOption o, int row, int col) {
		o.build(ap.get());
		BowlerStudio.runLater(() -> {
			RobotOptionTile tile = new RobotOptionTile(RobotText.controllerType(o.getType()), RobotText.text("robot.type.controller"), o.getImage(), o.getProvides(), o.getConsumes(),
					() -> availableForController(o), optionPreview, () -> {
				session.submit(() -> {
					if (!RobotFeaturesView.canAdd(availableForController(o), o.getConsumes()))
						return;
					CSG indicator = o.getIndicator();
					session.setMode(SpriteDisplayMode.PLACING);
					workplane.setIndicator(indicator, new Affine());
					boolean workplaneInOrigin = !workplane.isWorkplaneNotOrigin();
					com.neuronrobotics.sdk.common.Log.debug("Is Workplane set " + workplaneInOrigin);
					workplane.setOnSelectEvent(() -> {
						session.submit(() -> {
							session.setMode(SpriteDisplayMode.Default);
							if (workplane.isClicked())
								try {
									TransformNR currentAbsolutePose = workplane.getCurrentAbsolutePose();
									AddRobotController add = new AddRobotController().setController(o)
											.setLocation(currentAbsolutePose).setNames(session.selectedSnapshot());
									ap.addOp(add).join();

									List<String> namesAdded = add.getNamesAddedInThisOperation();
									ArrayList<String> namesBack = new ArrayList<String>();
									namesBack.addAll(namesAdded);
									//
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

						});
					});
					workplane.activate();

				});
				session.setKeyBindingFocus();
			});
			optionTiles.add(tile);
			controllerGrid.add(tile, col, row);
		});
	}

	public void makeRobot() {
		session.submit(() -> {
			MakeRobot mr = new MakeRobot();
			mr.setNames(session.selectedSnapshot());

			try {
				ap.addOp(mr).join();
			} catch (InterruptedException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
			builder = ap.get().getRobots().get(mr.getName());
			if (builder == null)
				throw new RuntimeException(RobotText.text("robot.createFailed"));
			updateDisplay();
		});
	}

	/**
	 * @return the manager
	 */
	public LimbControlManager getManager() {
		return manager;
	}

	/**
	 * @param manager
	 *            the manager to set
	 */
	public void setManager(LimbControlManager manager) {
		this.manager = manager;
	}

}
