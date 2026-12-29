package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Affine;

class RobotFiducialDisplayTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void detectsOnlyCurrentNonMarkerRobotReferencesAndDeduplicatesThem() {
		CSG first = body("first");
		CSG limb = body("first");
		CSG second = body("second");
		CSG ordinary = new Cube(2).toCSG();
		CSG legacy = marker("removed");
		assertEquals(new LinkedHashSet<>(Arrays.asList("first", "second")),
				RobotFiducialDisplay.activeRobots(Arrays.asList(first, limb, second, ordinary, legacy)));
		assertTrue(RobotFiducialDisplay.isMarker(legacy));
		assertFalse(RobotFiducialDisplay.isMarker(first));
	}

	@Test
	void managerMarkerIsDisplayedWithoutAnyFiducialOperationAndStateIsUntouched() {
		CSG body = body("robot");
		CSG canonical = marker("robot");
		List<CSG> state = Collections.unmodifiableList(Collections.singletonList(body));
		List<String> requested = new ArrayList<>();
		List<CSG> result = RobotFiducialDisplay.collect(state, name -> {
			requested.add(name);
			return Collections.singletonList(canonical);
		});
		assertEquals(Collections.singletonList("robot"), requested);
		assertEquals(Collections.singletonList(canonical), result);
		assertEquals(Collections.singletonList(body), state);
		assertFalse(body.isHole());
	}

	@Test
	void projectDisplayIncludesTheBuildersEntireBodySubtree() {
		CaDoodleFile file = new CaDoodleFile();
		MobileBase root = new MobileBase();
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		MobileBaseCadManager manager = mock(MobileBaseCadManager.class);
		when(builder.getMobileBase()).thenReturn(root);
		when(builder.getCadManager()).thenReturn(manager);
		CSG parent = marker("robot");
		CSG follower = marker("follower");
		when(manager.getFiducials(file.getCsgDBinstance(), root)).thenReturn(Arrays.asList(parent, follower));
		file.getRobots().put("robot", builder);
		assertEquals(Arrays.asList(parent, follower),
				RobotFiducialDisplay.collect(file, Arrays.asList(body("robot"), body("robot"))));
		assertEquals(Arrays.asList(parent, follower), RobotFiducialDisplay
				.collect(Arrays.asList(body("robot"), body("alias")), name -> Arrays.asList(parent, follower)));
	}

	@Test
	void legacyMarkersCannotKeepRemovedRobotsAliveAfterUndo() {
		CSG legacy = marker("robot");
		assertTrue(RobotFiducialDisplay.collect(Collections.singletonList(legacy), name -> {
			fail("Removed robot must not query stale builders");
			return Collections.emptyList();
		}).isEmpty());
		assertTrue(RobotFiducialDisplay.collect(Collections.emptyList(), name -> {
			fail("Empty state must not query stale builders");
			return Collections.emptyList();
		}).isEmpty());
		assertTrue(RobotFiducialDisplay
				.collect(Collections.singletonList(body("missing")), name -> Collections.emptyList()).isEmpty());
	}

	@Test
	void legacyMarkerIsReplacedByExactlyOneCanonicalView() {
		CSG canonical = marker("robot");
		List<CSG> state = Arrays.asList(body("robot"), marker("robot"), body("robot"));
		assertEquals(Collections.singletonList(canonical),
				RobotFiducialDisplay.collect(state, name -> Collections.singletonList(canonical)));
		assertEquals(3, state.size());
	}

	@Test
	void displaySharesRootAndHasNoInputHandlersOrIndependentPose() throws Exception {
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		CSG marker = marker("robot");
		Affine root = new Affine();
		marker.setManipulator(root);
		Runnable cleanup = RobotFiducialDisplay.attach(engine, Collections.singletonList(marker));
		ArgumentCaptor<Node> nodes = ArgumentCaptor.forClass(Node.class);
		verify(engine).addUserNode(nodes.capture());
		MeshView view = (MeshView) nodes.getValue();
		assertTrue(marker.isHole());
		assertTrue(view.isMouseTransparent());
		assertNull(view.getOnMousePressed());
		assertEquals(Collections.singletonList(root), view.getTransforms());
		assertSame(root, marker.getManipulator());
		assertEquals(0.55, ((PhongMaterial) view.getMaterial()).getDiffuseColor().getOpacity(), 1e-6);
		root.setTx(37);
		root.setTy(-9);
		assertEquals(37, view.localToParent(0, 0, 0).getX(), 1e-6);
		assertEquals(-9, view.localToParent(0, 0, 0).getY(), 1e-6);
		cleanup.run();
		cleanup.run();
		verify(engine, times(1)).removeUserNode(view);
	}

	@Test
	void cleanupOfAnOldSceneCannotRemoveRebuiltViews() {
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		CSG marker = marker("robot");
		Runnable first = RobotFiducialDisplay.attach(engine, Collections.singletonList(marker));
		first.run();
		Runnable second = RobotFiducialDisplay.attach(engine, Collections.singletonList(marker));
		ArgumentCaptor<Node> nodes = ArgumentCaptor.forClass(Node.class);
		verify(engine, times(2)).addUserNode(nodes.capture());
		Node oldView = nodes.getAllValues().get(0);
		Node newView = nodes.getAllValues().get(1);
		assertNotSame(oldView, newView);
		first.run();
		verify(engine, times(1)).removeUserNode(oldView);
		verify(engine, never()).removeUserNode(newView);
		second.run();
		verify(engine).removeUserNode(newView);
		RobotFiducialDisplay.attach(engine, Collections.emptyList()).run();
		verifyNoMoreInteractions(engine);
	}

	private static CSG body(String robot) {
		return new Cube(2).toCSG().setMobileBaseName(robot);
	}

	private static CSG marker(String robot) {
		return RobotFiducialGeometry.capture(Collections.singletonList(new Cube(2).toCSG())).createHole("fiducial",
				robot);
	}
}
