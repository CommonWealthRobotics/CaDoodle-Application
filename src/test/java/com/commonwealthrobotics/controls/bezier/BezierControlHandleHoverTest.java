package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.Mockito.*;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Vector3d;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;

class BezierControlHandleHoverTest {
	private static final Color X_RED = Color.rgb(255, 130, 130);
	private BezierControlHandle handle;

	@BeforeAll
	static void startFx() {
		new javafx.embed.swing.JFXPanel();
	}

	@BeforeEach
	void createHandle() throws Exception {
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
		when(engine.getFlyingCamera()).thenReturn(camera);
		when(camera.getCamerFrame()).thenReturn(new TransformNR());
		when(engine.screenToSceneMMscale(any())).thenReturn(1.0);
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile file = mock(CaDoodleFile.class);
		when(project.get()).thenReturn(file);
		when(file.getWorkplane()).thenReturn(new TransformNR());
		AtomicReference<BezierControlHandle> reference = new AtomicReference<>();
		fx(() -> reference.set(new BezierControlHandle(project, engine, point -> {
		}, () -> {
		})));
		handle = reference.get();
	}

	@AfterEach
	void disposeHandle() throws Exception {
		fx(() -> handle.dispose());
	}

	@Test
	void eachSurfaceHighlightsOnEnterAndRestoresItsOwnColourOnExit() throws Exception {
		List<MeshView> surfaces = handle.meshes();
		assertHoverRestores(surfaces.get(0), Color.BLACK);
		assertHoverRestores(surfaces.get(1), X_RED);
		assertHoverRestores(surfaces.get(2), Color.GREEN);
		assertHoverRestores(surfaces.get(3), Color.BLUE);
	}

	@Test
	void xRestingRedIsLighterAndDistinctFromTheSharedHighlight() throws Exception {
		fx(() -> {
			Color x = color(handle.meshes().get(1));
			assertNotEquals(BezierHoverMesh.HIGHLIGHT_COLOR, x);
			assertTrue(luminance(x) > luminance(BezierHoverMesh.HIGHLIGHT_COLOR),
					() -> "X " + x + " must be lighter than highlight " + BezierHoverMesh.HIGHLIGHT_COLOR);
		});
	}

	@Test
	void hidingAHighlightedArrowRestoresItsColour() throws Exception {
		fx(() -> {
			for (MeshView mesh : handle.meshes()) {
				handle.update(new Vector3d(0, 0, 0), true);
				Color resting = color(mesh);
				fire(mesh, MouseEvent.MOUSE_ENTERED);
				assertEquals(BezierHoverMesh.HIGHLIGHT_COLOR, color(mesh));
				handle.update(new Vector3d(0, 0, 0), false);
				assertEquals(resting, color(mesh));
			}
		});
	}

	private static double luminance(Color color) {
		return 0.2126 * color.getRed() + 0.7152 * color.getGreen() + 0.0722 * color.getBlue();
	}

	private static void assertHoverRestores(MeshView mesh, Color resting) throws Exception {
		fx(() -> {
			assertEquals(resting, color(mesh));
			fire(mesh, MouseEvent.MOUSE_ENTERED);
			assertEquals(BezierHoverMesh.HIGHLIGHT_COLOR, color(mesh));
			fire(mesh, MouseEvent.MOUSE_EXITED);
			assertEquals(resting, color(mesh));
		});
	}

	private static Color color(Node node) {
		return ((PhongMaterial) ((MeshView) node).getMaterial()).getDiffuseColor();
	}

	private static void fire(Node node, EventType<MouseEvent> type) {
		Event.fireEvent(node, new MouseEvent(type, 0, 0, 0, 0, MouseButton.NONE, 0, false, false, false, false, false,
				false, false, false, false, false, new PickResult(node, Point3D.ZERO, 1)));
	}

	private static void fx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
