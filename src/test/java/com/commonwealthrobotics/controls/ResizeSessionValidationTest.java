package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerkernel.Bezier3d.Manipulation;
import com.neuronrobotics.bowlerstudio.BowlerStudio;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.Bounds;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import javafx.scene.transform.Affine;

class ResizeSessionValidationTest {
	private static final double[] INVALID = {0.0, -0.0, 0.0009, -0.0009, Double.NaN, Double.POSITIVE_INFINITY,
			Double.NEGATIVE_INFINITY};

//	@BeforeAll
//	static void startFX() throws Exception {
//		CountDownLatch started = new CountDownLatch(1);
//		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
//		assertTrue(started.await(15, TimeUnit.SECONDS));
//	}

	@Test
	void invalidNumericDimensionsDoNotMutateHandlesOrSave() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			when(f.frontMid.handle.isSelected()).thenReturn(true);
			List<TransformNR> before = f.snapshot();
			for (int axis = 0; axis < 3; axis++) {
				for (double invalid : INVALID) {
					double[] target = {20, 30, 40};
					target[axis] = invalid;
					assertThrows(IllegalArgumentException.class, () -> f.manager.set(target[0], target[1], target[2]));
					f.assertSnapshot(before);
					verify(f.save, never()).run();
					verify(f.updateLines, never()).run();
				}
			}
		});
	}

	@Test
	void numericResizeSynchronizesCornersAndPreservesNegativeDimensions() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			when(f.frontMid.handle.isSelected()).thenReturn(true);
			f.manager.addResizeListener(f.frontMid.handle, event -> {
				throw new AssertionError("Numeric batches must not preview partial handle updates");
			});
			f.manager.set(-0.001, 30, 40);
			assertEquals(-0.001, f.manager.getBoundsDynamic().getTotalX(), 1e-9);
			assertEquals(-0.001, f.rightFront.handle.getCurrentInReferenceFrame().getX(), 1e-9);
			assertEquals(30, f.leftRear.handle.getCurrentInReferenceFrame().getY(), 1e-9);
			assertEquals(-0.0005, f.topCenter.handle.getCurrentInReferenceFrame().getX(), 1e-9);
			verify(f.save).run();
		});
	}

	@Test
	void previewFactorsAreValidatedInsteadOfClamped() {
		ResizeSessionManager manager = mock(ResizeSessionManager.class, CALLS_REAL_METHODS);
		assertEquals(-0.00001, manager.notZero(-0.00001));
		assertEquals(0.00001, manager.notZero(0.00001));
		for (double invalid : new double[]{0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
			assertThrows(IllegalArgumentException.class, () -> manager.notZero(invalid));
	}

	@Test
	void everyHandleRejectsCollapsedDragBeforeTransformingGeometry() throws Exception {
		onFx(() -> {
			for (int index = 0; index < 9; index++) {
				Fixture f = new Fixture();
				ResizingHandle handle = f.handles.get(index).handle;
				f.manager.beginResize(handle);
				List<TransformNR> before = f.snapshot();
				f.manager.addResizeListener(handle, event -> {
					TransformNR leftOffset = f.leftFront.handle.manipulator.getCurrentPose();
					TransformNR rearOffset = f.rightRear.handle.manipulator.getCurrentPose();
					f.leftFront.handle.setInReferenceFrame(-leftOffset.getX(), 30 - leftOffset.getY(),
							-leftOffset.getZ());
					f.rightRear.handle.setInReferenceFrame(-rearOffset.getX(), -rearOffset.getY(), -rearOffset.getZ());
					f.manager.rescaleMeshes(new Affine(), new Transform());
				});
				handle.manipulator.setInReferenceFrame(1, 0, 0);
				f.assertSnapshot(before);
				verify(f.save, never()).run();
				verify(f.session, never()).getCurrentStateSelected();
			}
		});
	}

	@Test
	void signedMinimumAndLargerNegativeDimensionsPassValidation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			List<TransformNR> before = f.snapshot();
			for (int axis = 0; axis < 3; axis++) {
				for (double valid : new double[]{0.001, -0.001, -10}) {
					double[] target = {20, 30, 40};
					target[axis] = valid;
					f.manager.validateResize(target[0], target[1], target[2]);
				}
			}
			f.assertSnapshot(before);
			verify(f.save, never()).run();
		});
	}

	@Test
	void uniformResizeRejectsDerivedAxisBelowMinimumBeforeMutation() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			when(f.topCenter.handle.isSelected()).thenReturn(true);
			when(f.topCenter.handle.isUniform()).thenReturn(true);
			List<TransformNR> before = f.snapshot();
			// Requested height is valid; uniform scaling would make X only 0.0005;
			assertThrows(IllegalArgumentException.class, () -> f.manager.set(20, 30, 0.001));
			f.assertSnapshot(before);
			verify(f.save, never()).run();
			verify(f.updateLines, never()).run();
		});
	}

	@Test
	void rejectedDragRestoresEveryAnchorAndOffset() throws Exception {
		onFx(() -> {
			for (double invalid : INVALID) {
				Fixture f = new Fixture();
				f.manager.beginResize(f.frontMid.handle);
				List<TransformNR> before = f.snapshot();
				f.manager.addResizeListener(f.frontMid.handle, event -> {
					f.leftFront.handle.manipulator.setInReferenceFrame(-20, 2, 0);
					f.topCenter.handle.setInReferenceFrame(11, 16, 39);
					ResizeValidation.requireDimensions(20, 30, invalid);
					f.manager.rescaleMeshes(new Affine(), new Transform());
				});
				f.frontMid.handle.manipulator.setInReferenceFrame(-20, 0, 0);
				f.assertSnapshot(before);
				verify(f.save, never()).run();
				verify(f.session, never()).getCurrentStateSelected();
			}
		});
	}

	@Test
	void invalidPreviewTransformRestoresHandlesBeforeTransformingGeometry() throws Exception {
		onFx(() -> {
			for (double invalid : new double[]{0, Double.NaN, Double.POSITIVE_INFINITY}) {
				Fixture f = new Fixture();
				CSG geometry = mock(CSG.class);
				when(f.session.getCurrentStateSelected()).thenReturn(Collections.singletonList(geometry));
				f.manager.beginResize(f.frontMid.handle);
				List<TransformNR> before = f.snapshot();
				f.frontMid.handle.manipulator.setInReferenceFrame(2, 0, 0);
				f.topCenter.handle.setInReferenceFrame(12, 17, 45);
				Transform transform = new Transform();
				transform.getInternalMatrix().m00 = invalid;
				f.manager.rescaleMeshes(new Affine(), transform);
				f.assertSnapshot(before);
				verify(geometry, never()).transformed(any(Transform.class));
				verify(f.save, never()).run();
			}
		});
	}

	@Test
	void rejectedDragRestoresMostRecentAcceptedPreviewRatherThanStart() throws Exception {
		onFx(() -> {
			Fixture f = new Fixture();
			f.manager.beginResize(f.frontMid.handle);
			f.manager.addResizeListener(f.frontMid.handle, event -> {
				double offset = f.frontMid.handle.manipulator.getCurrentPose().getX();
				f.leftFront.handle.manipulator.setInReferenceFrame(offset, 0, 0);
				f.rightFront.handle.manipulator.setInReferenceFrame(offset, 0, 0);
				f.topCenter.handle.setInReferenceFrame(10 + offset / 2, 15, 45);
				ResizeValidation.requireDimensions(20 + offset, 30, 45);
				f.manager.rescaleMeshes(new Affine(), new Transform().scale((20 + offset) / 20, 1, 45.0 / 40));
			});
			f.frontMid.handle.manipulator.setInReferenceFrame(5, 0, 0);
			assertEquals(25, f.manager.getBoundsDynamic().getTotalX(), 1e-9);
			assertEquals(45, f.manager.getBoundsDynamic().getTotalZ(), 1e-9);
			List<TransformNR> accepted = f.snapshot();
			f.frontMid.handle.manipulator.setInReferenceFrame(-20, 0, 0);
			f.assertSnapshot(accepted);
			f.frontMid.handle.manipulator.setInReferenceFrame(-25, 0, 0);
			assertEquals(-5, f.manager.getBoundsDynamic().getTotalX(), 1e-9);
			verify(f.save, never()).run();
		});
	}

	private static final class Fixture {
		final ResizeSessionManager manager = mock(ResizeSessionManager.class, CALLS_REAL_METHODS);
		final SelectionSession session = mock(SelectionSession.class);
		final Runnable save = mock(Runnable.class);
		final Runnable updateLines = mock(Runnable.class);
		final Handle topCenter = new Handle(10, 15, 40, new Vector3d(0, 0, 1));
		final Handle rightFront = new Handle(20, 0, 0, new Vector3d(1, 1, 0));
		final Handle rightRear = new Handle(0, 0, 0, new Vector3d(1, 1, 0));
		final Handle leftFront = new Handle(20, 30, 0, new Vector3d(1, 1, 0));
		final Handle leftRear = new Handle(0, 30, 0, new Vector3d(1, 1, 0));
		final Handle frontMid = new Handle(20, 15, 0, new Vector3d(1, 0, 0));
		final Handle rearMid = new Handle(0, 15, 0, new Vector3d(1, 0, 0));
		final Handle leftMid = new Handle(10, 30, 0, new Vector3d(0, 1, 0));
		final Handle rightMid = new Handle(10, 0, 0, new Vector3d(0, 1, 0));
		final List<Handle> handles = Arrays.asList(topCenter, rightFront, rightRear, leftFront, leftRear, frontMid,
				rearMid, leftMid, rightMid);

		Fixture() throws Exception {
			String[] names = {"topCenter", "rightFront", "rightRear", "leftFront", "leftRear", "frontMid", "rearMid",
					"leftMid", "rightMid"};
			List<ResizingHandle> controls = new ArrayList<>();
			for (int i = 0; i < names.length; i++) {
				ResizingHandle handle = handles.get(i).handle;
				put(manager, names[i], handle);
				controls.add(handle);
				handle.manipulator.addSaveListener(save);
			}
			put(manager, "controls", controls);
			put(manager, "session", session);
			put(manager, "bounds", new Bounds(new Vector3d(0, 0, 0), new Vector3d(20, 30, 40)));
			put(manager, "controlSprites", mock(ControlSprites.class));
			put(manager, "updateLines", updateLines);
			put(manager, "lastAccepted", Optional.empty());
			when(session.getSelected()).thenReturn(new LinkedHashSet<CSG>());
			when(session.getCurrentStateSelected()).thenReturn(Collections.<CSG>emptyList());
		}

		List<TransformNR> snapshot() {
			List<TransformNR> result = new ArrayList<>();
			for (Handle handle : handles) {
				result.add(handle.anchor.copy());
				result.add(handle.handle.manipulator.getCurrentPose().copy());
			}
			return result;
		}

		void assertSnapshot(List<TransformNR> expected) {
			List<TransformNR> actual = snapshot();
			for (int i = 0; i < expected.size(); i++) {
				assertEquals(expected.get(i).getX(), actual.get(i).getX(), 1e-9, "X at snapshot entry " + i);
				assertEquals(expected.get(i).getY(), actual.get(i).getY(), 1e-9, "Y at snapshot entry " + i);
				assertEquals(expected.get(i).getZ(), actual.get(i).getZ(), 1e-9, "Z at snapshot entry " + i);
			}
		}
	}

	private static final class Handle {
		final ResizingHandle handle = mock(ResizingHandle.class);
		TransformNR anchor;

		Handle(double x, double y, double z, Vector3d orientation) {
			anchor = new TransformNR(x, y, z);
			handle.manipulator = new Manipulation(new Affine(), orientation, new TransformNR());
			handle.manipulator.setFrameOfReference(() -> new TransformNR());
			when(handle.getLocationInReferenceFrame()).thenAnswer(invocation -> anchor.copy());
			when(handle.getCurrentInReferenceFrame()).thenAnswer(invocation -> {
				TransformNR offset = handle.manipulator.getCurrentPose();
				return new TransformNR(anchor.getX() + offset.getX(), anchor.getY() + offset.getY(),
						anchor.getZ() + offset.getZ());
			});
			doAnswer(invocation -> {
				Object[] args = invocation.getArguments();
				anchor = new TransformNR((Double) args[0], (Double) args[1], (Double) args[2]);
				return null;
			}).when(handle).setInReferenceFrame(anyDouble(), anyDouble(), anyDouble());
		}
	}

	private static void put(Object target, String name, Object value) throws Exception {
		Field field = ResizeSessionManager.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private interface FxAction {
		void run() throws Exception;
	}

	private static void onFx(FxAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			action.run();
			return null;
		});
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}
}
