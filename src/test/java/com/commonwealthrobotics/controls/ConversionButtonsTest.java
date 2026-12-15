package com.commonwealthrobotics.controls;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import javafx.scene.control.Button;

class ConversionButtonsTest {
	@Test
	void clickingAnOperationDisablesTheEntireConversionSet() throws Exception {
		new javafx.embed.swing.JFXPanel();
		SelectionSession session = mock(SelectionSession.class);
		List<Button> buttons = Arrays.asList(mock(Button.class), mock(Button.class), mock(Button.class),
				mock(Button.class), mock(Button.class));
		String[] fields = {"breakUpButton", "simplifyButton", "convertToBlenderButton", "convertToFreeCADButton",
				"convertToOpenSCADButton"};
		for (int i = 0; i < fields.length; i++) {
			Field field = SelectionSession.class.getDeclaredField(fields[i]);
			field.setAccessible(true);
			field.set(session, buttons.get(i));
		}
		doCallRealMethod().when(session).disableConversionButtons();
		OperationCompletion.onUiAndWait(session::disableConversionButtons);
		for (Button button : buttons)
			verify(button).setDisable(true);
		Field waiting = SelectionSession.class.getDeclaredField("conversionButtonsAwaitSelection");
		waiting.setAccessible(true);
		assertTrue(waiting.getBoolean(session));
	}
}
