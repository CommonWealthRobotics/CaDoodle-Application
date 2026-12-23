package com.neuronrobotics.bowlerstudio.creature;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import com.commonwealthrobotics.JavaFxTest;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.AddRobotLimb;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import javafx.scene.image.WritableImage;

class LimbOptionColdPreviewTest extends JavaFxTest {
	private static final File FIXTURES = new File("src/test/resources/robot-options");
	@TempDir
	Path directory;
	private File previousWorkspace;
	private final List<FixtureOption> created = new ArrayList<>();

	@BeforeEach
	void isolatedCache() {
		previousWorkspace = ScriptingEngine.getWorkspace();
		ScriptingEngine.setWorkspace(directory.toFile());
	}

	@AfterEach
	void cleanup() throws Exception {
		for (FixtureOption option : created) {
			for (MobileBaseBuilder builder : option.builders) {
				MobileBase base = builder.getMobileBase();
				for (DHParameterKinematics limb : base.getAllDHChains())
					limb.disconnect();
				base.disconnect();
				cadManagers().remove(base);
				Path temporaryRobot = new File(base.getGitSelfSource()[0]).toPath();
				try (java.util.stream.Stream<Path> files = Files.walk(temporaryRobot)) {
					for (Path file : files.sorted(java.util.Comparator.reverseOrder())
							.collect(java.util.stream.Collectors.toList()))
						Files.deleteIfExists(file);
				}
			}
		}
		ScriptingEngine.setWorkspace(previousWorkspace);
	}

	@ParameterizedTest
	@ValueSource(strings = {"Mg92b Leg", "Mg92b Arm", "Mg92b Steerable Wheel", "Servo Fixed Wheel", "Vex Fixed Wheel"})
	void coldCatalogPreviewBuildsWithoutControllersAndReusesDiskCache(String name) throws Exception {
		CaDoodleFile project = new CaDoodleFile();
		FixtureOption option = option(name, project);
		assertTrue(project.getRobots().isEmpty());
		option.build(project);
		assertNotNull(option.getImage());
		assertNotNull(option.getIndicator());
		assertFalse(option.getIndicator().getPolygons().isEmpty());
		assertTrue(project.getRobots().isEmpty());
		assertEquals(1, option.builders.size());
		MobileBaseBuilder preview = option.builders.get(0);
		assertTrue(preview.getControllers().isEmpty());
		assertEquals(1, preview.getMobileBase().getAllDHChains().size());
		AddRobotLimb operation = preview.getLimbs().get(0);
		assertTemplateChannels(option, operation);
		preview.build(project.getCsgDBinstance());
		assertTemplateChannels(option, operation);

		String cacheName = option.getType() + option.getName();
		assertTrue(Files.size(directory.resolve("uicache").resolve(cacheName + ".png")) > 0);
		assertTrue(Files.size(directory.resolve("uicache").resolve(cacheName + ".stl")) > 0);
		FixtureOption cached = option(name, project);
		cached.build(project);
		assertTrue(cached.builders.isEmpty(), "A warm cache must not regenerate kinematics or CAD");
		assertNotNull(cached.getImage());
		assertNotNull(cached.getIndicator());
		assertTrue(project.getRobots().isEmpty());
	}

	private void assertTemplateChannels(FixtureOption option, AddRobotLimb operation) {
		assertTrue(operation.getActuatorIndexOrder().isEmpty());
		assertTrue(operation.getActuatorAssignments().isEmpty());
		DHParameterKinematics limb = operation.getKinematics();
		assertNotNull(limb);
		for (int i = 0; i < limb.getNumberOfLinks(); i++) {
			assertEquals(option.indices.get(i).intValue(), limb.getLinkConfiguration(i).getHardwareIndex());
			assertEquals(option.devices.get(i), limb.getLinkConfiguration(i).getDeviceScriptingName());
		}
	}

	private FixtureOption option(String name, CaDoodleFile project) throws Exception {
		String json = new String(Files.readAllBytes(new File(FIXTURES, "limbOptions.json").toPath()),
				StandardCharsets.UTF_8);
		FixtureOption[] options = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().fromJson(json,
				FixtureOption[].class);
		FixtureOption option = Arrays.stream(options).filter(candidate -> name.equals(candidate.getName())).findFirst()
				.get();
		option.project = project;
		ThumbnailImage thumbnail = mock(ThumbnailImage.class);
		when(thumbnail.get(any(CSGDatabaseInstance.class), anyList(), any(File.class)))
				.thenReturn(new WritableImage(8, 8));
		option.setImageengine(thumbnail);
		created.add(option);
		return option;
	}

	@SuppressWarnings("unchecked")
	private static HashMap<MobileBase, MobileBaseCadManager> cadManagers() throws Exception {
		Field field = MobileBaseCadManager.class.getDeclaredField("cadmap");
		field.setAccessible(true);
		return (HashMap<MobileBase, MobileBaseCadManager>) field.get(null);
	}

	private static class FixtureOption extends LimbOption {
		CaDoodleFile project;
		final List<MobileBaseBuilder> builders = new ArrayList<>();
		final List<Integer> indices = new ArrayList<>();
		final List<String> devices = new ArrayList<>();

		@Override
		public DHParameterKinematics getDefaultDHPKinematics(CSGDatabaseInstance db, String name) throws Exception {
			Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
					.parse(new File(FIXTURES, getSourceFile()));
			// Exercise real catalog kinematics; external CAD and solver scripts are test boundaries;
			for (String tag : new String[]{"cadEngine", "kinematics"}) {
				NodeList nodes = document.getElementsByTagName(tag);
				while (nodes.getLength() > 0)
					nodes.item(0).getParentNode().removeChild(nodes.item(0));
			}
			DHParameterKinematics limb = new DHParameterKinematics(null,
					(org.w3c.dom.Element) document.getElementsByTagName("appendage").item(0));
			limb.setScriptingName(name);
			for (int i = 0; i < limb.getNumberOfLinks(); i++) {
				indices.add(limb.getLinkConfiguration(i).getHardwareIndex());
				devices.add(limb.getLinkConfiguration(i).getDeviceScriptingName());
			}
			MobileBaseBuilder builder = project.getRobots().get("tmp");
			builders.add(builder);
			MobileBaseCadManager renderer = mock(MobileBaseCadManager.class);
			when(renderer.generateCad(db, limb)).thenReturn(new ArrayList<CSG>(Arrays.asList(new Cube(2).toCSG())));
			cadManagers().put(builder.getMobileBase(), renderer);
			return limb;
		}
	}
}
