package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.ICaDoodleStateUpdate;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class PhysicsDocumentListenersTest {
	@Test
	void documentListenersCanBeReboundDuringNotification() {
		CaDoodleFile file = new CaDoodleFile();
		ICaDoodleStateUpdate rebinding = mock(ICaDoodleStateUpdate.class);
		ICaDoodleStateUpdate previous = mock(ICaDoodleStateUpdate.class);
		ICaDoodleStateUpdate replacement = mock(ICaDoodleStateUpdate.class);
		doAnswer(call -> {
			file.removeListener(previous);
			file.addListener(replacement);
			file.addListener(replacement);
			return null;
		}).when(rebinding).onWorkplaneChange(any(TransformNR.class));
		file.addListener(rebinding).addListener(previous);
		assertDoesNotThrow(() -> file.setWorkplane(new TransformNR()));
		verify(previous).onWorkplaneChange(any(TransformNR.class));
		verify(replacement, never()).onWorkplaneChange(any(TransformNR.class));
		assertDoesNotThrow(() -> file.setWorkplane(new TransformNR()));
		verify(previous).onWorkplaneChange(any(TransformNR.class));
		verify(replacement).onWorkplaneChange(any(TransformNR.class));
	}
}
