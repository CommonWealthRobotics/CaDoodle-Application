package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;

class ControllerGroundVitaminTest {
	@TempDir
	Path directory;
	private final Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();

	@Test
	void microbitDefaultsKeepOnlyJoystickOnGroundAndEnableFiducialPins() {
		ControllerOption option = microbit();
		assertEquals(1, option.getGroundVitamins().size());
		assertEquals("microbit", option.getGroundVitamins().get(0).getType());
		assertEquals("joystickBitV2Kit", option.getGroundVitamins().get(0).getSize());
		assertTrue(option.hasFiducialPins());
		assertEquals(1, option.getVitamins(new TransformNR(300, 400, 500), "controller").size());
		assertEquals("elecfreak", option.getVitamins(new TransformNR(), "controller").get(0).getSize());
		assertEquals(1, gson.fromJson(gson.toJson(option), ControllerOption.class).getGroundVitamins().size());
	}

	@Test
	void otherControllersAndExplicitEmptyAccessoriesDoNotGetMicrobitDefaults() {
		assertTrue(gson.fromJson("{type:'Other'}", ControllerOption.class).getGroundVitamins().isEmpty());
		assertTrue(gson.fromJson("{type:'Micro:BIT ElecFreak',groundVitamins:[]}", ControllerOption.class)
				.getGroundVitamins().isEmpty());
	}

	@Test
	void accessoriesTouchGroundWithoutChangingSourceAndBomTracksOnlyCurrentShapes() throws Exception {
		CaDoodleFile file = spy(new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile()));
		VitaminBomManager bom = spy(new VitaminBomManager(directory.toFile()));
		doReturn(Collections.emptyMap()).when(bom).getConfiguration(anyString());
		Field bomField = CaDoodleFile.class.getDeclaredField("bom");
		bomField.setAccessible(true);
		bomField.set(file, bom);
		List<CSG> state = new ArrayList<>();
		doReturn(state).when(file).getCurrentState();
		CSG source = new Cube(10).toCSG().movez(-23);
		double originalMin = source.getMinZ();
		for (int replay = 0; replay < 2; replay++) {
			state.clear();
			int i = 0;
			for (ControllerGroundVitamin accessory : microbit().getGroundVitamins()) {
				CSG part = accessory.place(source, file.getCsgDBinstance(), "accessory_" + i++);
				assertEquals(0, part.getMinZ(), 0.000001);
				assertTrue(part.getManipulator().isIdentity());
				assertFalse(part.getMobileBaseName().isPresent());
				state.add(part);
			}
			assertEquals(1, file.getBom().getBomItemCount());
			assertEquals("joystickBitV2Kit", file.getBom().getByName("accessory_0").getSize());
			assertEquals(0,
					file.getBom().getVitamins().stream().filter(v -> "ElecFreakPin".equals(v.getType())).count());
		}
		assertEquals(originalMin, source.getMinZ(), 0.000001);
		assertFalse(source.hasManipulator());
		state.clear();
		assertEquals(0, file.getBom().getBomItemCount());
	}

	@Test
	void catalogGroundPlacementSurvivesSerializationAndPositiveSourceHeight() {
		ControllerOption option = gson.fromJson(
				"{type:'Other',groundVitamins:[" + "{type:'ElecFreakPin',size:'RoundRound',x:73,y:-41}]}",
				ControllerOption.class);
		ControllerOption restored = gson.fromJson(gson.toJson(option), ControllerOption.class);
		CaDoodleFile file = new CaDoodleFile().setSelf(directory.resolve("custom.doodle").toFile());
		CSG part = restored.getGroundVitamins().get(0).place(new Cube(10).toCSG().movez(100), file.getCsgDBinstance(),
				"pin");
		assertEquals(68, part.getMinX(), 0.000001);
		assertEquals(-46, part.getMinY(), 0.000001);
		assertEquals(0, part.getMinZ(), 0.000001);
	}

	private ControllerOption microbit() {
		return gson.fromJson("{type:'Micro:BIT ElecFreak',vitaminType:['microbit']," + "vitaminSize:['elecfreak']}",
				ControllerOption.class);
	}
}
