package com.commonwealthrobotics.robot;

import static com.commonwealthrobotics.robot.ElbowTestFixture.assertPosition;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.controls.DottedLine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.bowlerstudio.threed.BowlerStudio3dEngine;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import javafx.application.Platform;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.control.TextField;

class LimbElbowControlTest extends JavaFxTest {
	@Test
	void draggingDisplaysTwoMeasuredLinesAndCommitsOnlyOnceAtRelease() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(3)) {
			AtomicInteger begins = new AtomicInteger(), saves = new AtomicInteger();
			AtomicReference<ModifyLimb> operation = new AtomicReference<>();
			CompletableFuture<Void> saved = new CompletableFuture<>();
			TransformNR tip = f.tip();
			LimbElbowControl control = onFx(() -> {
				LimbElbowControl view = new LimbElbowControl(engine(), mock(RulerManager.class), () -> true, () -> {
					begins.incrementAndGet();
					operation.set(f.begin());
				}, () -> {
				}, elbow -> {
					operation.get().setElbow(elbow);
					return () -> {
						operation.get().commitCurrentPose();
						saves.incrementAndGet();
						saved.complete(null);
					};
				}, () -> fail("A changed drag should save"));
				update(view, f);
				assertEquals(0, visibleMeasurements(view));
				assertTrue(view.beginDrag());
				TransformNR plane = LimbElbowGeometry.capture(f.limb).get().getPlaneToWorld();
				for (int x : new int[]{30, 45, 60}) {
					assertTrue(view.dragTo(plane.times(new TransformNR(x, -80, 0))));
					update(view, f);
					assertPosition(tip, f.tip());
					assertEquals(2, visibleMeasurements(view));
					assertEquals(2,
							view.nodes().stream().filter(n -> n instanceof DottedLine && n.isVisible()).count());
				}
				assertEquals(0, saves.get());
				view.release();
				view.release();
				return view;
			});
			saved.get(15, TimeUnit.SECONDS);
			onFx(() -> {
				assertEquals(1, begins.get());
				assertEquals(1, saves.get());
				assertArrayEquals(new double[3], f.limb.getCurrentJointSpaceTarget(), 1e-9);
				assertPosition(tip, f.tip());
				control.hide();
				return null;
			});
		}
	}

	@Test
	void cancelAndSuppressionRestoreGeometryWithoutSaving() throws Exception {
		try (ElbowTestFixture f = new ElbowTestFixture(3)) {
			onFx(() -> {
				AtomicInteger cancellations = new AtomicInteger();
				AtomicBoolean enabled = new AtomicBoolean(true);
				LimbElbowControl view = new LimbElbowControl(engine(), mock(RulerManager.class), enabled::get, () -> {
				}, () -> {
				}, elbow -> {
					fail("Cancelled gestures must not save");
					return () -> {
					};
				}, cancellations::incrementAndGet);
				double radius = f.limb.getDhLink(1).getRadius();
				TransformNR tip = f.tip();
				for (boolean suppress : new boolean[]{false, true}) {
					update(view, f);
					assertTrue(view.beginDrag());
					TransformNR plane = LimbElbowGeometry.capture(f.limb).get().getPlaneToWorld();
					assertTrue(view.dragTo(plane.times(new TransformNR(30, -70, 0))));
					if (suppress) {
						enabled.set(false);
						update(view, f);
					} else {
						view.cancelDrag();
					}
					view.release();
					assertEquals(radius, f.limb.getDhLink(1).getRadius(), 1e-9);
					assertPosition(tip, f.tip());
					assertFalse(view.isDragging());
				}
				assertEquals(2, cancellations.get());
				assertFalse(view.beginDrag());
				assertTrue(view.nodes().stream().noneMatch(Node::isVisible));
				return null;
			});
		}
	}

	@Test
	void shorterLimbsHideTheHandleAndClickWithoutMotionDoesNotCommit() throws Exception {
		try (ElbowTestFixture shortLimb = new ElbowTestFixture(2); ElbowTestFixture f = new ElbowTestFixture(3)) {
			onFx(() -> {
				LimbElbowControl view = new LimbElbowControl(engine(), mock(RulerManager.class), () -> true, () -> {
				}, () -> {
				}, elbow -> {
					fail("A click must not save");
					return () -> {
					};
				}, () -> {
				});
				update(view, shortLimb);
				assertTrue(view.nodes().stream().noneMatch(Node::isVisible));
				assertFalse(view.beginDrag());
				update(view, f);
				assertTrue(view.beginDrag());
				view.release();
				assertFalse(view.isDragging());
				return null;
			});
		}
	}

	@Test
	void switchingLimbsCancelsThePreviousPreviewBeforeBindingTheNextLimb() throws Exception {
		try (ElbowTestFixture first = new ElbowTestFixture(3); ElbowTestFixture second = new ElbowTestFixture(4)) {
			onFx(() -> {
				AtomicInteger cancellations = new AtomicInteger();
				LimbElbowControl view = new LimbElbowControl(engine(), mock(RulerManager.class), () -> true, () -> {
				}, () -> {
				}, elbow -> () -> fail("Switching selection must not save"), cancellations::incrementAndGet);
				double initialRadius = first.limb.getDhLink(1).getRadius();
				update(view, first);
				assertTrue(view.beginDrag());
				TransformNR plane = LimbElbowGeometry.capture(first.limb).get().getPlaneToWorld();
				assertTrue(view.dragTo(plane.times(new TransformNR(40, -80, 0))));
				update(view, second);
				assertEquals(initialRadius, first.limb.getDhLink(1).getRadius(), 1e-9);
				assertEquals(1, cancellations.get());
				assertFalse(view.isDragging());
				assertTrue(view.beginDrag());
				view.cancelDrag();
				return null;
			});
		}
	}

	@Test
	void pickingUsesTheElbowPlaneInsteadOfTheWorkplaneAndRejectsParallelRays() {
		TransformNR plane = new TransformNR(50, -25, 12, new RotationNR(35, -20, 75));
		TransformNR origin = plane.times(new TransformNR(5, 7, -20));
		TransformNR point = plane.times(new TransformNR(15, 17, 20));
		assertPosition(plane.times(new TransformNR(10, 12, 0)), LimbElbowControl.intersect(plane, origin, point).get());
		assertFalse(LimbElbowControl.intersect(plane, origin, plane.times(new TransformNR(15, 17, -20))).isPresent());
		assertFalse(LimbElbowControl.intersect(plane, origin, plane.times(new TransformNR(15, 17, -40))).isPresent());
	}

	private static BowlerStudio3dEngine engine() {
		BowlerStudio3dEngine engine = mock(BowlerStudio3dEngine.class);
		when(engine.screenToSceneMMscale(any(Point3D.class))).thenReturn(1.0);
		return engine;
	}

	private static long visibleMeasurements(LimbElbowControl control) {
		return control.nodes().stream().filter(n -> n instanceof TextField && n.isVisible()).count();
	}

	private static void update(LimbElbowControl control, ElbowTestFixture f) {
		control.update(f.limb, 1000, 800, -400, new TransformNR(0, 0, -400), 60, false);
	}

	private static <T> T onFx(Callable<T> action) throws Exception {
		FutureTask<T> task = new FutureTask<>(action);
		Platform.runLater(task);
		return task.get(30, TimeUnit.SECONDS);
	}
}
