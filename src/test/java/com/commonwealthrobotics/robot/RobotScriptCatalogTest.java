package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.parallel.ParallelGroup;

class RobotScriptCatalogTest {
	@TempDir
	Path directory;

	@Test
	void collectsProjectControllerBodyLimbsParallelToolsAndNestedBasesWithoutExecutingScripts() throws Exception {
		CaDoodleFile project = mock(CaDoodleFile.class);
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		File controller = Files.createFile(directory.resolve("robot-launch.groovy")).toFile();
		when(builder.getControllerScript(project)).thenReturn(controller);
		MobileBase base = base("body");
		MobileBase follower = base("hand");
		when(builder.getMobileBase()).thenReturn(base);
		DHParameterKinematics limb = mock(DHParameterKinematics.class);
		when(limb.getScriptingName()).thenReturn("arm");
		when(limb.getGitCadEngine()).thenReturn(ref("arm.groovy"));
		when(limb.getGitDhEngine()).thenReturn(ref("ik.groovy"));
		when(base.getAllDHChains()).thenReturn(new ArrayList<>(Collections.singletonList(limb)));
		when(limb.getNumberOfLinks()).thenReturn(2);
		when(limb.getFollowerMobileBase(0)).thenReturn(follower);
		when(limb.getFollowerMobileBase(1)).thenReturn(base);
		ParallelGroup parallel = mock(ParallelGroup.class);
		when(base.getParallelGroupNames()).thenReturn(Collections.singleton("tool"));
		when(base.getParallelGroup("tool")).thenReturn(parallel);
		when(parallel.getGitCadToolEngine()).thenReturn(ref("tool.groovy"));
		List<Exception> errors = new ArrayList<>();
		List<RobotScriptCatalog.Script> scripts = RobotScriptCatalog.collect(project, builder, errors::add);
		assertTrue(errors.isEmpty());
		assertEquals(8, scripts.size());
		assertEquals(controller, scripts.get(0).resolve());
		List<String> paths = new ArrayList<>();
		for (RobotScriptCatalog.Script script : scripts)
			paths.add(script.filename.get());
		assertEquals(Arrays.asList("robot-launch.groovy", "body-cad.groovy", "body-walk.groovy", "tool.groovy",
				"arm.groovy", "ik.groovy", "hand-cad.groovy", "hand-walk.groovy"), paths);
		verify(builder).getControllerScript(project);
	}

	@Test
	void controllerFailureDoesNotHideOtherScripts() throws Exception {
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		CaDoodleFile project = mock(CaDoodleFile.class);
		when(builder.getControllerScript(project)).thenThrow(new java.io.IOException("missing controller"));
		MobileBase robot = base("robot");
		when(builder.getMobileBase()).thenReturn(robot);
		List<Exception> errors = new ArrayList<>();
		List<RobotScriptCatalog.Script> scripts = RobotScriptCatalog.collect(project, builder, errors::add);
		assertEquals(1, errors.size());
		assertFalse(scripts.get(0).source.isPresent());
		assertTrue(scripts.get(1).source.isPresent());
		assertTrue(scripts.get(2).source.isPresent());
		assertEquals("ik", scripts.get(3).type);
		assertFalse(scripts.get(3).source.isPresent());
	}

	@Test
	void incompleteReferencesAreExplicitlyUnavailable() {
		for (String[] ref : new String[][]{null, {}, {"repo"}, {null, "file"}, {"repo", null}, {" ", "file"},
				{"repo", " "}}) {
			RobotScriptCatalog.Script script = RobotScriptCatalog.git("ik", "arm", ref);
			assertFalse(script.filename.isPresent());
			assertFalse(script.source.isPresent());
			assertThrows(java.io.IOException.class, script::resolve);
		}
	}

	@Test
	void keepsDistinctRepositoriesAndSnapshotsMutableReferenceArrays() {
		String[] reference = ref("nested/solver.groovy");
		RobotScriptCatalog.Script first = RobotScriptCatalog.git("ik", "left", reference);
		reference[1] = "changed.groovy";
		RobotScriptCatalog.Script second = RobotScriptCatalog.git("ik", "right",
				new String[]{"other", "nested/solver.groovy"});
		assertEquals("nested/solver.groovy", first.filename.get());
		assertNotSame(first, second);
		assertTrue(first.source.isPresent());
		assertTrue(second.source.isPresent());
	}

	private static MobileBase base(String name) {
		MobileBase base = mock(MobileBase.class);
		when(base.getScriptingName()).thenReturn(name);
		when(base.getGitCadEngine()).thenReturn(ref(name + "-cad.groovy"));
		when(base.getGitWalkingEngine()).thenReturn(ref(name + "-walk.groovy"));
		when(base.getAllDHChains()).thenReturn(new ArrayList<>());
		when(base.getParallelGroupNames()).thenReturn(Collections.emptySet());
		return base;
	}

	private static String[] ref(String path) {
		return new String[]{"https://example.invalid/robot.git", path};
	}
}
