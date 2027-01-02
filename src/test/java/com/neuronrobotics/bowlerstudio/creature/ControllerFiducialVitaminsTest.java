package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.physics.MeshMassProperties;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.Group;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotController;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.SetRobotFiducial;
import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;

class ControllerFiducialVitaminsTest {
	@TempDir
	Path directory;

	@Test
	void controllerReplacesOnlyItsRobotMarkerWithThreeMountedPurchasedPins() throws Exception {
		Fixture f = new Fixture();
		List<CSG> result = f.controller.process(f.input);
		List<CSG> pins = pins(result);
		assertEquals(3, pins.size());
		assertFalse(result.contains(f.marker));
		assertTrue(result.contains(f.otherMarker));
		assertTrue(f.input.contains(f.marker));
		double[][] centers = {{0, 0}, {8, 0}, {0, 8}};
		for (int i = 0; i < pins.size(); i++) {
			CSG pin = pins.get(i);
			assertEquals(centers[i][0], (pin.getMinX() + pin.getMaxX()) / 2, 1e-8);
			assertEquals(centers[i][1], (pin.getMinY() + pin.getMaxY()) / 2, 1e-8);
			assertEquals(-6, pin.getMinZ(), 1e-8);
			assertEquals(6, pin.getMaxZ(), 1e-8);
			assertSame(RobotBodyTransforms.root(f.base), pin.getManipulator());
			assertEquals("robot", pin.getMobileBaseName().get());
			assertFalse(pin.isHole());
			assertTrue(pin.isMotionLock());
			assertNull(pin.prepForManufacturing());
			assertEquals(0.001, MeshMassProperties.of(pin, 1000).getMassKg(), 1e-10);
		}
		assertFalse(f.source.getMobileBaseName().isPresent());
		assertFalse(f.source.hasManipulator());
		assertEquals(3, f.bom(result).getBomItemCount());
		assertTrue(f.bom(result).getVitamins().stream()
				.allMatch(v -> "ElecFreakPin".equals(v.getType()) && "RoundRound".equals(v.getSize())));
	}

	@Test
	void groupingBodyDoesNotMergePurchasedPinsOrSuppressItsManufacturing() throws Exception {
		Fixture f = new Fixture();
		List<CSG> state = f.controller.process(f.input);
		List<String> names = new ArrayList<>();
		names.add(f.body.getName());
		pins(state).forEach(pin -> names.add(pin.getName()));
		Group group = new Group().setNames(names);
		group.setCaDoodleFile(f.file);
		List<CSG> grouped = group.process(state);
		assertEquals(pins(state), pins(grouped));
		CSG result = grouped.stream().filter(CSG::isGroupResult).findFirst().get();
		assertNotNull(result.prepForManufacturing());
		assertFalse(result.isMotionLock());
		assertEquals(3, f.bom(grouped).getBomItemCount());
	}

	@Test
	void replayAndMultipleControllersKeepOnePinSetAndUndoStateRestoresMarker() throws Exception {
		Fixture f = new Fixture();
		List<CSG> first = f.controller.process(f.input);
		List<String> names = pins(first).stream().map(CSG::getName).collect(Collectors.toList());
		for (int replay = 0; replay < 2; replay++) {
			List<CSG> result = f.controller.process(f.input);
			assertEquals(names, pins(result).stream().map(CSG::getName).collect(Collectors.toList()));
			assertEquals(3, f.bom(result).getBomItemCount());
		}
		AddRobotController second = f.operation();
		List<CSG> both = second.process(first);
		assertEquals(pins(first), pins(both));
		assertEquals(3, f.bom(both).getBomItemCount());
		assertEquals(3, f.bom(first).getBomItemCount());
		assertEquals(0, f.bom(f.input).getBomItemCount());
		assertTrue(f.input.contains(f.marker));
	}

	@Test
	void relocatingFiducialMovesPinsWithRootWithoutCompensatingTheirLocalPattern() throws Exception {
		Fixture f = new Fixture();
		List<CSG> before = f.controller.process(f.input);
		SetRobotFiducial move = new SetRobotFiducial().setRobotName("robot").setLocation(new TransformNR(130, -40, 25));
		move.setCaDoodleFile(f.file);
		List<CSG> after = move.process(before);
		assertEquals(pins(before), pins(after));
		assertEquals(130, RobotBodyTransforms.worldFromRoot(f.base).getX(), 1e-8);
		for (CSG pin : pins(after)) {
			assertSame(RobotBodyTransforms.root(f.base), pin.getManipulator());
			assertEquals(0, (pin.getMinZ() + pin.getMaxZ()) / 2, 1e-8);
		}
		move.undo();
		assertEquals(0, RobotBodyTransforms.worldFromRoot(f.base).getX(), 1e-8);
		move.redo();
		assertEquals(130, RobotBodyTransforms.worldFromRoot(f.base).getX(), 1e-8);
		assertEquals(3, f.bom(after).getBomItemCount());
	}

	private static List<CSG> pins(List<CSG> shapes) {
		return shapes.stream().filter(s -> RobotFiducialGeometry.belongsTo(s, "robot")).collect(Collectors.toList());
	}

	private class Fixture {
		final CaDoodleFile file = spy(new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile()));
		final MobileBase base = new MobileBase();
		final MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		final CSG source = new Cube(2, 4, 12).toCSG().movex(11).movey(-4).movez(9).setMassKG(0.001);
		final CSG body = new Cube(50).toCSG().setName("body").setMobileBaseName("robot");
		final CSG marker = RobotFiducialGeometry.capture(Collections.singletonList(new Cube(3).toCSG()))
				.createHole("marker", "robot");
		final CSG otherMarker = RobotFiducialGeometry.capture(Collections.singletonList(new Cube(3).toCSG()))
				.createHole("other-marker", "other-robot");
		final List<CSG> input = new ArrayList<>(Arrays.asList(body, marker, otherMarker));
		final AddRobotController controller;

		Fixture() throws Exception {
			when(builder.getMobileBase()).thenReturn(base);
			file.getRobots().put("robot", builder);
			body.setManipulator(RobotBodyTransforms.root(base));
			VitaminBomManager bom = spy(new VitaminBomManager(directory.toFile()));
			doReturn(Collections.emptyMap()).when(bom).getConfiguration(anyString());
			Field field = CaDoodleFile.class.getDeclaredField("bom");
			field.setAccessible(true);
			field.set(file, bom);
			controller = operation();
		}

		AddRobotController operation() throws Exception {
			Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
			ControllerOption option = spy(gson.fromJson("{type:'Micro:BIT ElecFreak',groundVitamins:[],"
					+ "vitaminType:['microbit'],vitaminSize:['elecfreak']}", ControllerOption.class));
			CSGDatabaseInstance database = file.getCsgDBinstance();
			doReturn(source).when(option).getFiducialPinCSG(database);
			doReturn(new Cube(10).toCSG()).when(option).getVitaminCSG(database, 0);
			AddRobotController operation = new AddRobotController().setController(option)
					.setNames(Collections.singletonList("body")).setLocation(new TransformNR(65, 75, 85));
			operation.setCaDoodleFile(file);
			return operation;
		}

		VitaminBomManager bom(List<CSG> state) {
			doReturn(state).when(file).getCurrentState();
			return file.getBom();
		}
	}
}
