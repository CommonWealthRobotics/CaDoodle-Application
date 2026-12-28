package com.neuronrobotics.bowlerstudio.physics;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.MaterialMassCalculator;
import com.neuronrobotics.sdk.addons.kinematics.IVitaminHolder;
import com.neuronrobotics.sdk.addons.kinematics.VitaminFrame;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

class CaDoodleLinkMassTest {
	private static MaterialMassCalculator materials() {
		return new MaterialMassCalculator(new JsonParser().parse(
				"{\"FDM\":{\"PLA\":{\"density_g_cm3\":1.24},\"20\":{\"effective_density_multiplier\":0.35}},\"Metal\":{\"Steel\":{\"density_g_cm3\":7.8}}}")
				.getAsJsonObject());
	}

	@Test
	void materialMassUsesTableInfillAndIndependentPerShapeDefaults() {
		MaterialMassCalculator calculator = materials();
		CSG printed = new Cube(10).toCSG();
		printed.setVolume(0);
		assertEquals(434, calculator.densityKgPerCubicMeter(printed), 1e-10);
		assertEquals(0.000434, calculator.massKg(printed), 1e-12);
		CSG metal = new Cube(10).toCSG().setMaterialType("Metal").setMaterial("Steel");
		assertEquals(0.0078, calculator.massKg(metal), 1e-12);
		CSG unknown = new Cube(10).toCSG().setMaterialType("Unknown");
		assertEquals(0.001, calculator.massKg(unknown), 1e-12);
		printed.setMaterialDensity(0.7);
		assertEquals(0.0007, calculator.massKg(printed), 1e-12);
		printed.setMassKG(0.25);
		assertEquals(0.25, calculator.massKg(printed), 0);
	}

	@Test
	void vitaminsUseTheirOwningFramesAndMeasuredCenterWithoutMovingCollisionShape() {
		VitaminLocation tip = vitamin("tip", VitaminFrame.DefaultFrame, new TransformNR(20, 0, 0));
		VitaminLocation origin = vitamin("origin", VitaminFrame.LinkOrigin, new TransformNR(20, 0, 0));
		VitaminLocation previous = vitamin("motor", VitaminFrame.previousLinkTip, new TransformNR(20, 0, 0));
		IVitaminHolder holder = mock(IVitaminHolder.class);
		when(holder.getVitamins()).thenReturn(new ArrayList<VitaminLocation>(Arrays.asList(tip, origin, previous)));
		KinematicVitaminPlacement placement = new KinematicVitaminPlacement(vitamin -> {
			CSG shape = new Cube(10).toCSG().setMassKG(0.2);
			shape.getStorage().set("massCentroid", new Transform().movex(2));
			return shape;
		});
		Map<VitaminFrame, List<CSG>> parts = placement.placeLink(holder, new TransformNR(-100, 0, 0));
		assertEquals(20, parts.get(VitaminFrame.DefaultFrame).get(0).getCenter().x, 1e-10);
		assertEquals(-80, parts.get(VitaminFrame.LinkOrigin).get(0).getCenter().x, 1e-10);
		assertEquals(20, parts.get(VitaminFrame.previousLinkTip).get(0).getCenter().x, 1e-10);
		CSG source = parts.get(VitaminFrame.LinkOrigin).get(0);
		TransformNR toBody = new TransformNR(100, 10, 0, new RotationNR(0, 0, 90));
		CSG bodyGeometry = source.transformed(TransformFactory.nrToCSG(toBody));
		MeshMassProperties actual = KinematicVitaminPlacement.massProperties(source, bodyGeometry, toBody, 434);
		Vector3d expected = new Vector3d(-78, 0, 0).transformed(TransformFactory.nrToCSG(toBody));
		assertCenter(actual, expected);
		assertEquals(0.2, actual.getMassKg(), 1e-12);
		assertEquals(-80, source.getCenter().x, 1e-10);
	}


	@Test
	void ordinaryShapesIgnoreStaleMeasuredCentroid() {
		CSG shape = new Cube(10).toCSG().movex(5);
		shape.getStorage().set("massCentroid", new Transform().movex(999));
		MeshMassProperties original = KinematicVitaminPlacement.massProperties(shape, shape, new TransformNR(), 434);
		assertCenter(original, new Vector3d(5, 0, 0));
	}


	private static VitaminLocation vitamin(String name, VitaminFrame frame, TransformNR location) {
		VitaminLocation vitamin = new VitaminLocation(false, name, "fixture", "small", location);
		vitamin.setFrame(frame);
		return vitamin;
	}

	private static void assertCenter(MeshMassProperties properties, Vector3d expected) {
		Vector3d actual = properties.getCenterMillimeters();
		assertEquals(expected.x, actual.x, 1e-9);
		assertEquals(expected.y, actual.y, 1e-9);
		assertEquals(expected.z, actual.z, 1e-9);
	}
}
