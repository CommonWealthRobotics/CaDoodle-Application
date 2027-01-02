package com.commonwealthrobotics.robot;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;

import com.neuronrobotics.bowlerstudio.scripting.external.ThonnyExternalEditor;

final class RobotFirmwareLauncher {
	private RobotFirmwareLauncher() {
	}

	static void browse(File folder) throws IOException {
		if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
			throw new IOException("The system file browser is unavailable");
		Desktop.getDesktop().open(folder);
	}

	static void thonny(File folder) throws IOException {
		ThonnyExternalEditor.launchFolder(folder);
	}
}
