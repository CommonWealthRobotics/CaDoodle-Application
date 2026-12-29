package com.neuronrobotics.bowlerstudio.creature;

import static org.mockito.Mockito.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;

import com.neuronrobotics.sdk.addons.kinematics.AbstractLink;
import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.LinkConfiguration;
import com.neuronrobotics.sdk.addons.kinematics.LinkFactory;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.scene.transform.Affine;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

final class OfflineFiducialCadManager extends MobileBaseCadManager {
	final ICadGenerator generator = mock(ICadGenerator.class);
	final ICadGenerator fallback = mock(ICadGenerator.class);
	final IMobileBaseUI display = mock(IMobileBaseUI.class);
	int pinLoads;

	OfflineFiducialCadManager(CSGDatabaseInstance db, MobileBase base) {
		super(db, base, mock(IMobileBaseUI.class));
		when(generator.generateBody(any(MobileBase.class)))
				.thenAnswer(call -> new ArrayList<>(Collections.singletonList(new Cube(12).toCSG())));
		when(fallback.generateBody(any(MobileBase.class)))
				.thenAnswer(call -> new ArrayList<>(Collections.singletonList(new Cube(6).toCSG())));
		when(generator.generateCad(any(DHParameterKinematics.class), anyInt()))
				.thenAnswer(call -> new ArrayList<>(Collections.singletonList(new Cube(3).toCSG())));
		setAutoRegen(false);
	}

	static MobileBase body(String name) {
		MobileBase body = mock(MobileBase.class);
		when(body.getScriptingName()).thenReturn(name);
		when(body.getGitSelfSource()).thenReturn(new String[]{"offline", name + ".xml"});
		when(body.isAvailable()).thenReturn(true);
		when(body.getAllDHChains()).thenReturn(new ArrayList<>());
		when(body.getRootListener()).thenReturn(new Affine());
		when(body.getFiducialToGlobalTransform()).thenReturn(new TransformNR());
		when(body.getRobotToFiducialTransform()).thenReturn(new TransformNR());
		return body;
	}

	static DHParameterKinematics attach(MobileBase parent, MobileBase follower) {
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		DHLink joint = mock(DHLink.class);
		LinkConfiguration configuration = new LinkConfiguration();
		LinkFactory factory = mock(LinkFactory.class);
		parent.getAllDHChains().add(limb);
		when(limb.getNumberOfLinks()).thenReturn(1);
		when(limb.getDhLink(0)).thenReturn(joint);
		when(limb.getLinkConfiguration(0)).thenReturn(configuration);
		when(limb.getFactory()).thenReturn(factory);
		when(factory.getLink(configuration)).thenReturn(mock(AbstractLink.class));
		when(joint.getSlaveMobileBase()).thenReturn(follower);
		return limb;
	}

	@Override
	public void setMobileBase(CSGDatabaseInstance db, MobileBase base) {
		// Offline fixture; skip script loading and render threads;
	}

	@Override
	protected CSG createFiducialPin(CSGDatabaseInstance db) {
		pinLoads++;
		return new Cube(2, 2, 6).toCSG().movex(10).movey(-7).movez(11);
	}

	@Override
	protected IgenerateBody getIgenerateBody(CSGDatabaseInstance db, MobileBase base) {
		return generator;
	}

	@Override
	protected IgenerateCad getIgenerateCad(CSGDatabaseInstance db, DHParameterKinematics limb) {
		return generator;
	}

	@Override
	protected ICadGenerator getConfigurationDisplay(CSGDatabaseInstance db) {
		return fallback;
	}

	@Override
	public IMobileBaseUI getUi() {
		return display;
	}

	@Override
	public File getCadScriptFromMobileBase(MobileBase base) {
		return null;
	}

	@Override
	public File getCadScriptFromLimnb(DHParameterKinematics limb) {
		return null;
	}
}
