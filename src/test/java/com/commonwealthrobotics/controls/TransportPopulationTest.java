package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashMap;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BoundsComputFailure;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.application.Platform;
import javafx.scene.shape.MeshView;

/**
 * A display update must survive a single unrenderable part: robot rebuilds can
 * leave CSGs with no mesh or no cached bounds, which previously threw an
 * anonymous NullPointerException and froze the viewport and timeline marker.
 */
class TransportPopulationTest {
	@BeforeAll
	static void startFx() {
		com.sun.javafx.application.PlatformImpl.startup(() -> {
		});
		Platform.setImplicitExit(false);
	}

	@Test
	void cachedBoundsAreUsedWithoutRecomputation() throws Exception {
		Fixture f = new Fixture();
		Bounds cached = bounds();
		f.cache.put("part", cached);
		f.session.populateTransport(Arrays.asList(f.part), f.transport);
		assertSame(cached, f.transport.get(f.part).bouds);
		verify(f.file, never()).getBounds(anyList());
	}


	@Test
	void partWithoutMeshIsSkipped() throws Exception {
		Fixture f = new Fixture();
		when(f.part.newMesh()).thenReturn(null);
		f.session.populateTransport(Arrays.asList(f.part), f.transport);
		assertTrue(f.transport.isEmpty(), "a part with no mesh must be skipped, not abort the update");
	}

	@Test
	void partWhoseBoundsCannotBeComputedIsSkipped() throws Exception {
		Fixture f = new Fixture();
		when(f.file.getBounds(anyList())).thenThrow(new BoundsComputFailure("no geometry"));
		f.session.populateTransport(Arrays.asList(f.part), f.transport);
		assertTrue(f.transport.isEmpty(), "a part with no computable bounds must be skipped, not abort the update");
	}

	@Test
	void hiddenAndGroupedPartsAreNotDisplayed() throws Exception {
		Fixture f = new Fixture();
		when(f.part.isHide()).thenReturn(true);
		f.session.populateTransport(Arrays.asList(f.part), f.transport);
		assertTrue(f.transport.isEmpty());
	}

	private static Bounds bounds() {
		return new Cube(1).toCSG().getBounds();
	}

	private static class Fixture {
		final SelectionSession session = mock(SelectionSession.class, CALLS_REAL_METHODS);
		final ActiveProject project = mock(ActiveProject.class);
		final CaDoodleFile file = mock(CaDoodleFile.class);
		final CSG part = mock(CSG.class);
		final HashMap<String, Bounds> cache = new HashMap<>();
		final HashMap<CSG, SelectionSession.MeshHolder> transport = new HashMap<>();

		Fixture() throws Exception {
			set(session, "ap", project);
			set(session, "halosEnabled", false);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			when(file.getBoundsCache()).thenReturn(cache);
			when(part.getName()).thenReturn("part");
			when(part.isHide()).thenReturn(false);
			when(part.isInGroup()).thenReturn(false);
			when(part.newMesh()).thenReturn(new MeshView());
			when(file.getBounds(anyList())).thenReturn(bounds());
		}
	}

	private static void set(Object target, String name, Object value) throws Exception {
		Field field = SelectionSession.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}
}
