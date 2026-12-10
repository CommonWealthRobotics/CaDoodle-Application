package com.commonwealthrobotics.numbers;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.RulerManager;
import com.commonwealthrobotics.controls.ResizeValidation;
import com.neuronrobotics.bowlerstudio.BowlerStudio;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.transform.Affine;
import eu.mihosoft.vrl.v3d.Vector3d;

class ThreedNumberThreadingTest {
//	@BeforeAll
//	static void startFx() throws Exception {
//		CountDownLatch started = new CountDownLatch(1);
//		com.sun.javafx.application.PlatformImpl.startup(started::countDown);
//		assertTrue(started.await(15, TimeUnit.SECONDS));
//	}

	private static void onFx(Runnable action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(action, null);
		BowlerStudio.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static ThreedNumber number(Runnable callback) {
		return new ThreedNumber(new Affine(), new Affine(), callback, TextFieldDimension.None, new RulerManager(null),
				4, new Vector3d(0, 0, 1));
	}

	@Test
	void rejectedResizeStaysEditableAndAcceptsNegativeBoundary() throws Exception {
		AtomicInteger calls = new AtomicInteger();
		CountDownLatch accepted = new CountDownLatch(1);
		onFx(() -> {
			ThreedNumber number = number(() -> {
				calls.incrementAndGet();
				accepted.countDown();
			});
			number.setValueValidator(ResizeValidation::isValidDimension);
			number.show();
			TextField field = (TextField) number.getTextField().get(0);
			for (String invalid : new String[]{"0", "-0.000"}) {
				field.setText(invalid);
				field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
				assertTrue(field.isVisible(), "Rejected resize must stay editable");
				assertEquals(0, calls.get(), "Rejected values must not reach the resize callback");
			}
			field.setText("-0.001");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
			assertFalse(field.isVisible());
			assertFalse(number.canceled);
			assertEquals(-0.001, number.getMostRecentValue());
		});
		assertTrue(accepted.await(15, TimeUnit.SECONDS));
		assertEquals(1, calls.get());
	}

	@Test
	void backgroundVisibilityChangesRunOnFx() throws Exception {
		AtomicReference<ThreedNumber> number = new AtomicReference<>();
		AtomicBoolean offThread = new AtomicBoolean();
		onFx(() -> {
			number.set(number(() -> {
			}));
			for (Node node : number.get().getTextField())
				node.visibleProperty().addListener((obs, before, after) -> {
					if (!Platform.isFxApplicationThread())
						offThread.set(true);
				});
			number.get().show();
		});
		number.get().hide();
		onFx(() -> {
			for (Node node : number.get().getTextField())
				assertFalse(node.isVisible());
		});
		number.get().show();
		onFx(() -> {
			for (Node node : number.get().getTextField())
				assertTrue(node.isVisible());
		});
		assertFalse(offThread.get(), "Visibility must only change on FX");
	}

	@Test
	void workerSeesEditsInPairedFieldWithoutEnter() throws Exception {
		AtomicReference<ThreedNumber> first = new AtomicReference<>();
		AtomicReference<ThreedNumber> second = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		CountDownLatch callback = new CountDownLatch(1);
		onFx(() -> {
			first.set(number(() -> {
			}));
			second.set(number(() -> {
				try {
					assertEquals(35.0, first.get().getMostRecentValue());
					assertEquals(40.0, second.get().getMostRecentValue());
				} catch (Throwable t) {
					failure.set(t);
				} finally {
					callback.countDown();
				}
			}));
			first.get().show();
			second.get().show();
			((TextField) first.get().getTextField().get(0)).setText("35");
			TextField field = (TextField) second.get().getTextField().get(0);
			field.setText("40");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
		});
		assertTrue(callback.await(15, TimeUnit.SECONDS));
		if (failure.get() != null)
			throw new AssertionError(failure.get());
	}

	@Test
	void escapeCancelsBeforeDispatch() throws Exception {
		CountDownLatch callback = new CountDownLatch(1);
		onFx(() -> {
			ThreedNumber number = number(callback::countDown);
			number.show();
			TextField field = (TextField) number.getTextField().get(0);
			field.setText("35");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
			assertTrue(number.canceled);
			assertFalse(field.isVisible());
		});
		assertTrue(callback.await(15, TimeUnit.SECONDS));
	}

	@Test
	void unchangedEnterKeepsEditingAndAcceptsNextChangedValue() throws Exception {
		AtomicReference<ThreedNumber> number = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		AtomicInteger calls = new AtomicInteger();
		CountDownLatch callback = new CountDownLatch(1);
		onFx(() -> {
			number.set(number(() -> {
				calls.incrementAndGet();
				try {
					assertFalse(number.get().canceled);
					assertEquals(35.0, number.get().getMostRecentValue());
				} catch (Throwable t) {
					failure.set(t);
				} finally {
					callback.countDown();
				}
			}));
			number.get().show();
			TextField field = (TextField) number.get().getTextField().get(0);
			for (String sameValue : new String[]{"20", "20.000"}) {
				field.setText(sameValue);
				field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
				assertTrue(field.isVisible(), "Unchanged Enter must keep the editor open");
				assertFalse(number.get().canceled);
				assertEquals(0, calls.get());
			}
			field.setText("35");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
			assertFalse(field.isVisible());
		});
		assertTrue(callback.await(15, TimeUnit.SECONDS));
		assertEquals(1, calls.get());
		if (failure.get() != null)
			throw new AssertionError(failure.get());
	}

	@Test
	void cancellationDoesNotRejectNextEditingSession() throws Exception {
		AtomicReference<ThreedNumber> number = new AtomicReference<>();
		CountDownLatch canceledCallback = new CountDownLatch(1);
		CountDownLatch acceptedCallback = new CountDownLatch(1);
		onFx(() -> {
			number.set(number(() -> {
				if (number.get().canceled)
					canceledCallback.countDown();
				else
					acceptedCallback.countDown();
			}));
			number.get().show();
			TextField field = (TextField) number.get().getTextField().get(0);
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
		});
		assertTrue(canceledCallback.await(15, TimeUnit.SECONDS));
		onFx(() -> {
			number.get().show();
			TextField field = (TextField) number.get().getTextField().get(0);
			field.setText("35");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
			assertFalse(number.get().canceled);
			assertFalse(field.isVisible());
		});
		assertTrue(acceptedCallback.await(15, TimeUnit.SECONDS));
	}

	@Test
	void incompleteNumberIsRejectedWithoutRecursiveValidation() throws Exception {
		CountDownLatch callback = new CountDownLatch(1);
		onFx(() -> {
			ThreedNumber number = number(callback::countDown);
			number.show();
			TextField field = (TextField) number.getTextField().get(0);
			field.clear();
			field.setText("-");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
			assertEquals(20.0, number.getMostRecentValue());
			assertTrue(number.canceled);
			assertFalse(field.isVisible());
		});
		assertTrue(callback.await(15, TimeUnit.SECONDS));
	}

	@Test
	void enterCommitsTextOnFxBeforeWorkerCallback() throws Exception {
		AtomicReference<ThreedNumber> number = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		CountDownLatch callback = new CountDownLatch(1);
		onFx(() -> {
			number.set(number(() -> {
				try {
					assertFalse(Platform.isFxApplicationThread(), "Model callbacks must not block FX");
					assertEquals(35.0, number.get().getMostRecentValue());
					assertFalse(number.get().canceled);
				} catch (Throwable t) {
					failure.set(t);
				} finally {
					callback.countDown();
				}
			}));
			number.get().show();
			TextField field = (TextField) number.get().getTextField().get(0);
			field.setText("35");
			field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
			assertEquals(35.0, number.get().getMostRecentValue());
			assertFalse(field.isVisible(), "The edit must finish before dispatching the callback");
		});
		assertTrue(callback.await(15, TimeUnit.SECONDS));
		if (failure.get() != null)
			throw new AssertionError(failure.get());
	}
}
