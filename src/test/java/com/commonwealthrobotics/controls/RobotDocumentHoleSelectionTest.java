package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.creature.RobotFiducialVisualizer;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotFiducialGeometry;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.scene.transform.Affine;

class RobotDocumentHoleSelectionTest extends com.commonwealthrobotics.JavaFxTest {
	@Test
	void motionAndResizeLockedDocumentHoleRemainsSelectableAndManufacturable() throws Exception {
		Affine root = new Affine();
		CSG hole = RobotFiducialGeometry.capture(RobotFiducialVisualizer.arrange(new Cube(2, 2, 6).toCSG()))
				.createHole("RobotFiducial-robot", "robot").setManipulator(root).setIsMotionLock(true)
				.setIsAlwaysShow(false).setNoScale(true).setIsLock(false);
		SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		doReturn(Collections.singletonList(hole)).when(session).getCurrentState();
		set(session, "selected", new LinkedHashSet<CSG>());
		set(session, "meshes", new HashMap<CSG, SelectionSession.MeshHolder>());
		assertEquals(Collections.singletonList(hole), session.getSelectable());
		Method select = SelectionSession.class.getDeclaredMethod("addToSelected", CSG.class);
		select.setAccessible(true);
		select.invoke(session, hole);
		assertEquals(Collections.singleton(hole), session.getSelected());
		assertTrue(hole.isHole());
		assertTrue(hole.isMotionLock());
		assertTrue(hole.isNoScale());
		assertFalse(hole.isLock());
		assertFalse(hole.isAlwaysShow());
		assertFalse(hole.newMesh().isMouseTransparent());
		assertSame(root, hole.getManipulator());
		assertFalse(hole.getStorage().contains("no-physics"));
		assertNotNull(hole.prepForManufacturing());
	}

	private static void set(SelectionSession session, String name, Object value) throws Exception {
		Field field = SelectionSession.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(session, value);
	}
}
