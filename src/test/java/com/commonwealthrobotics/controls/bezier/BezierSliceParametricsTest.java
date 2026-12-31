package com.commonwealthrobotics.controls.bezier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.ActiveProject;
import com.commonwealthrobotics.controls.SelectionSession;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.BezierLoftOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.CalibrationStand;
import com.neuronrobotics.bowlerkernel.Bezier3d.BezierEditor;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.bowlerstudio.threed.SceneStyleConfig;
import com.neuronrobotics.bowlerstudio.threed.VirtualCameraMobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.bowlerstudio.util.FileChangeWatcher;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Vector3d;
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance;
import eu.mihosoft.vrl.v3d.parametrics.LengthParameter;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.ComboBox;

class BezierSliceParametricsTest {
	private static CaDoodleFile document() throws Exception {
		return new CaDoodleFile()
				.setSelf(Files.createTempDirectory("bezier-slice-ui-").resolve("project.doodle").toFile());
	}

	private static BezierLoftOperation operation(CaDoodleFile file) {
		BezierLoftOperation op = new BezierLoftOperation();
		op.setCaDoodleFile(file);
		return op;
	}

	@Test
	void sharedBindingsDeduplicateAndPreserveOtherListeners() throws Exception {
		CaDoodleFile file = document();
		CSGDatabaseInstance db = file.getCsgDBinstance();
		BezierLoftOperation op = operation(file);
		LengthParameter parameter = op.slices();
		AtomicInteger upstream = new AtomicInteger(), regenerated = new AtomicInteger();
		AtomicBoolean enabled = new AtomicBoolean(true);
		db.addParameterListener(parameter.getName(), (key, value) -> upstream.incrementAndGet());
		int existing = db.getParamListeners(parameter.getName()).size();
		BezierSliceBindings bindings = new BezierSliceBindings();
		bindings.bind(db, parameter.getName(), op, enabled::get, regenerated::incrementAndGet);
		bindings.bind(db, parameter.getName(), op, enabled::get, regenerated::incrementAndGet);
		assertTrue(bindings.owns(db, parameter.getName()));
		assertFalse(bindings.owns(db, "unrelated_CaDoodle_radius"));
		assertEquals(existing + 1, db.getParamListeners(parameter.getName()).size());
		parameter.setMM(20);
		assertEquals(1, regenerated.get());
		assertEquals(1, upstream.get());
		enabled.set(false);
		parameter.setMM(21);
		assertEquals(1, regenerated.get());
		bindings.clear();
		assertEquals(existing, db.getParamListeners(parameter.getName()).size());
		parameter.setMM(22);
		assertEquals(3, upstream.get());
		assertEquals(1, regenerated.get());
	}

	@Test
	void projectChangeDetachesOnlyOwnedRegenerationListeners() throws Exception {
		CaDoodleFile first = document(), second = document();
		BezierLoftOperation a = operation(first), b = operation(second);
		AtomicInteger count = new AtomicInteger(), other = new AtomicInteger();
		LengthParameter original = a.slices();
		first.getCsgDBinstance().addParameterListener(original.getName(), (key, value) -> other.incrementAndGet());
		BezierSliceBindings bindings = new BezierSliceBindings();
		bindings.bind(first.getCsgDBinstance(), original.getName(), a, () -> true, count::incrementAndGet);
		bindings.bind(second.getCsgDBinstance(), b.slices().getName(), b, () -> true, count::incrementAndGet);
		original.setMM(15);
		assertEquals(0, count.get());
		assertEquals(1, other.get());
		b.slices().setMM(18);
		assertEquals(1, count.get());
	}

	@Test
	void sessionRegistersOnceAcrossSolidAndHoleAndGuardsInitialization() throws Exception {
		CaDoodleFile file = spy(document());
		doReturn(1.0).when(file).getPercentInitialized();
		ActiveProject project = mock(ActiveProject.class);
		when(project.isOpen()).thenReturn(true);
		when(project.get()).thenReturn(file);
		SelectionSession session = mock(SelectionSession.class);
		field(session, "ap", project);
		field(session, "bezierSliceBindings", new BezierSliceBindings());
		BezierLoftOperation op = operation(file);
		doReturn(new ArrayList<CaDoodleOperation>(Collections.singletonList(op))).when(file).getOperations();
		FileChangeWatcher watcher = mock(FileChangeWatcher.class);
		File watchedFile = op.getFile();
		when(watcher.getFileToWatch()).thenReturn(watchedFile);
		HashMap<FileChangeWatcher, CaDoodleOperation> watchers = new HashMap<>();
		watchers.put(watcher, op);
		field(session, "myWatchers", watchers);
		String key = op.slices().getName();
		CSG solid = mock(CSG.class), hole = mock(CSG.class);
		when(solid.getParameters(file.getCsgDBinstance()))
				.thenReturn(new HashSet<>(Arrays.asList(key, "upstream_CaDoodle_radius")));
		when(hole.getParameters(file.getCsgDBinstance())).thenReturn(Collections.singleton(key));
		Method setup = SelectionSession.class.getDeclaredMethod("setUpParametrics", java.util.List.class,
				CaDoodleOperation.class);
		setup.setAccessible(true);
		setup.invoke(session, Arrays.asList(solid, hole), op);
		setup.invoke(session, Arrays.asList(solid, hole), op);
		op.slices().setMM(18);
		verify(session, times(1)).submit(any(Runnable.class));
		doReturn(true).when(file).isRegenerating();
		op.slices().setMM(19);
		verify(session, times(1)).submit(any(Runnable.class));
		doReturn(false).when(file).isRegenerating();
		doReturn(0.5).when(file).getPercentInitialized();
		op.slices().setMM(20);
		verify(session, times(1)).submit(any(Runnable.class));
	}

	@Test
	void calibrationChildrenBindSeparateSlicesAndStopSchedulingWhenParentIsRemoved() throws Exception {
		CaDoodleFile file = spy(document());
		doReturn(1.0).when(file).getPercentInitialized();
		ActiveProject project = mock(ActiveProject.class);
		when(project.isOpen()).thenReturn(true);
		when(project.get()).thenReturn(file);
		SelectionSession session = mock(SelectionSession.class);
		field(session, "ap", project);
		field(session, "bezierSliceBindings", new BezierSliceBindings());
		BezierLoftOperation first = operation(file), second = operation(file);
		CalibrationStand stand = mock(CalibrationStand.class);
		when(stand.getLofts()).thenReturn(Arrays.asList(first, second));
		doReturn(new ArrayList<CaDoodleOperation>(Collections.singletonList(stand))).when(file).getOperations();
		HashMap<FileChangeWatcher, CaDoodleOperation> watchers = new HashMap<>();
		for (BezierLoftOperation child : stand.getLofts()) {
			FileChangeWatcher watcher = mock(FileChangeWatcher.class);
			doReturn(child.getFile()).when(watcher).getFileToWatch();
			watchers.put(watcher, stand);
		}
		field(session, "myWatchers", watchers);
		CSG solid = mock(CSG.class);
		CSGDatabaseInstance database = file.getCsgDBinstance();
		doReturn(new HashSet<>(Arrays.asList(first.slices().getName(), second.slices().getName()))).when(solid)
				.getParameters(database);
		Method setup = SelectionSession.class.getDeclaredMethod("setUpParametrics", java.util.List.class,
				CaDoodleOperation.class);
		setup.setAccessible(true);
		setup.invoke(session, Collections.singletonList(solid), stand);
		setup.invoke(session, Collections.singletonList(solid), stand);
		first.slices().setMM(18);
		second.slices().setMM(19);
		verify(session, times(2)).submit(any(Runnable.class));
		doReturn(new ArrayList<CaDoodleOperation>()).when(file).getOperations();
		first.slices().setMM(20);
		second.slices().setMM(21);
		verify(session, times(2)).submit(any(Runnable.class));
	}

	@Test
	void nonStandUpdateReconcilesExistingAndRecoveredChildrenWithoutRenderer() throws Exception {
		new javafx.embed.swing.JFXPanel();
		FutureTask<Void> task = new FutureTask<>(() -> {
			CaDoodleFile file = spy(document());
			doReturn(1.0).when(file).getPercentInitialized();
			ActiveProject project = mock(ActiveProject.class);
			when(project.isOpen()).thenReturn(true);
			when(project.get()).thenReturn(file);
			SelectionSession session = mock(SelectionSession.class);
			when(session.isEditingControlsSuppressed()).thenReturn(true);
			field(session, "ap", project);
			field(session, "bezierSliceBindings", new BezierSliceBindings());
			field(session, "bezierSourceChanges", new HashMap<BezierLoftOperation, BezierSourceChanges>());
			BezierHandleControllers controllers = new BezierHandleControllers();
			field(session, "bezierHandleControllers", controllers);
			BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
			VirtualCameraMobileBase camera = mock(VirtualCameraMobileBase.class);
			when(engine.getFlyingCamera()).thenReturn(camera);
			when(camera.getCamerFrame()).thenReturn(new TransformNR());
			when(engine.screenToSceneMMscale(any())).thenReturn(1.0 / SceneStyleConfig.getDouble("handle.scale", 0.75));
			field(session, "engine", engine);
			BezierLoftOperation first = editableOperation(file), recovered = editableOperation(file);
			CalibrationStand stand = mock(CalibrationStand.class);
			when(stand.getLofts()).thenReturn(Collections.singletonList(first));
			when(stand.getNamesAddedInThisOperation()).thenReturn(Collections.singletonList("support"));
			CaDoodleOperation event = mock(CaDoodleOperation.class);
			doReturn(new ArrayList<CaDoodleOperation>(Arrays.asList(stand, event))).when(file).getOperations();
			doReturn(2).when(file).getCurrentIndex();
			HashMap<FileChangeWatcher, CaDoodleOperation> watchers = new HashMap<>();
			for (BezierLoftOperation child : Arrays.asList(first, recovered)) {
				FileChangeWatcher watcher = mock(FileChangeWatcher.class);
				doReturn(child.getFile()).when(watcher).getFileToWatch();
				watchers.put(watcher, stand);
			}
			field(session, "myWatchers", watchers);
			CSG shape = mock(CSG.class);
			when(shape.getName()).thenReturn("support");
			CSGDatabaseInstance database = file.getCsgDBinstance();
			doReturn(Collections.singleton(first.slices().getName())).when(shape).getParameters(database);
			Method setup = SelectionSession.class.getDeclaredMethod("setUpUpdatedParametrics", java.util.List.class,
					CaDoodleOperation.class, CaDoodleFile.class);
			setup.setAccessible(true);
			try {
				setup.invoke(session, Collections.singletonList(shape), event, file);
				assertEquals(1, controllers.getControllers().size());
				BezierHandleController original = controllers.getControllers().get(0);
				assertSame(first, original.getOperation());
				first.slices().setMM(18);
				verify(session).submit(any(Runnable.class));

				when(stand.getLofts()).thenReturn(Arrays.asList(first, recovered));
				doReturn(new HashSet<>(Arrays.asList(first.slices().getName(), recovered.slices().getName())))
						.when(shape).getParameters(database);
				setup.invoke(session, Collections.singletonList(shape), event, file);
				assertEquals(2, controllers.getControllers().size());
				assertSame(original, controllers.getControllers().get(0));
				assertSame(recovered, controllers.getControllers().get(1).getOperation());
				assertSame(stand, BezierOperationOwnership.ownerOf(file.getOperations(), recovered).get());
				first.slices().setMM(19);
				recovered.slices().setMM(20);
				verify(session, times(3)).submit(any(Runnable.class));

				doReturn(new ArrayList<CaDoodleOperation>()).when(file).getOperations();
				first.slices().setMM(21);
				recovered.slices().setMM(22);
				verify(session, times(3)).submit(any(Runnable.class));
			} finally {
				controllers.clear();
			}
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	@Test
	void updateSetupIgnoresForeignAndClosedProjects() throws Exception {
		ActiveProject project = mock(ActiveProject.class);
		CaDoodleFile current = mock(CaDoodleFile.class), foreign = mock(CaDoodleFile.class);
		when(project.isOpen()).thenReturn(true);
		when(project.get()).thenReturn(current);
		SelectionSession session = mock(SelectionSession.class);
		field(session, "ap", project);
		CalibrationStand stand = mock(CalibrationStand.class);
		Method setup = SelectionSession.class.getDeclaredMethod("setUpUpdatedParametrics", java.util.List.class,
				CaDoodleOperation.class, CaDoodleFile.class);
		setup.setAccessible(true);
		setup.invoke(session, Collections.emptyList(), stand, foreign);
		when(project.isOpen()).thenReturn(false);
		setup.invoke(session, Collections.emptyList(), stand, current);
		verify(stand, never()).getLofts();
		verify(current, never()).getOperations();
		verify(foreign, never()).getOperations();
	}

	private static BezierLoftOperation editableOperation(CaDoodleFile file) {
		BezierLoftOperation operation = spy(operation(file));
		BezierEditor editor = mock(BezierEditor.class);
		when(editor.getStartPoint()).thenReturn(new Vector3d(0, 0, 0));
		when(editor.getEndPoint()).thenReturn(new Vector3d(100, 0, 0));
		when(editor.getControlOne()).thenReturn(new Vector3d(10, 20, 30));
		when(editor.getControlTwo()).thenReturn(new Vector3d(80, 20, 30));
		doReturn(Optional.of(editor)).when(operation).getEditor();
		return operation;
	}

	@Test
	void integerControlAcceptsTypedCountsBeyondPresetsAndRejectsInvalidValues() throws Exception {
		new javafx.embed.swing.JFXPanel();
		FutureTask<Void> task = new FutureTask<>(() -> {
			LengthParameter parameter = operation(document()).slices();
			AtomicInteger edits = new AtomicInteger();
			parameter.getInstance().addParameterListener(parameter.getName(), (key, value) -> edits.incrementAndGet());
			ComboBox<Integer> control = BezierSliceControl.create(parameter, () -> {
			});
			control.setValue(control.getConverter().fromString("512"));
			control.fireEvent(new ActionEvent());
			assertEquals(512, parameter.getMM());
			assertEquals(1, edits.get());
			assertTrue(control.getItems().contains(512));
			for (String invalid : Arrays.asList("1", "-4", "2.5", "NaN", "Infinity", "2147483648", "")) {
				control.getEditor().setText(invalid);
				control.setValue(control.getConverter().fromString(invalid));
				control.fireEvent(new ActionEvent());
				assertEquals(512, parameter.getMM());
				assertEquals(1, edits.get());
			}
			control.setValue(16);
			control.fireEvent(new ActionEvent());
			assertEquals(16, parameter.getMM());
			assertEquals(2, edits.get());
			return null;
		});
		Platform.runLater(task);
		task.get(30, TimeUnit.SECONDS);
	}

	private static void field(Object target, String name, Object value) throws Exception {
		Field field = SelectionSession.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}
}
