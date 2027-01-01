package com.commonwealthrobotics.robot;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Locale;

final class RobotFirmwareLauncher {
	private RobotFirmwareLauncher() {
	}

	static void browse(File folder) throws IOException {
		if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
			throw new IOException("The system file browser is unavailable");
		Desktop.getDesktop().open(folder);
	}

	static void thonny(File folder) throws IOException {
		Path profile = Files.createTempDirectory("cadoodle-thonny-");
		ProcessBuilder process = command(executable(), folder, profile);
		process.inheritIO().start();
	}

	static ProcessBuilder command(String executable, File folder, Path profile) throws IOException {
		File absolute = folder.getCanonicalFile();
		if (!absolute.isDirectory())
			throw new IOException("Firmware folder is unavailable: " + absolute);
		// Thonny has no folder CLI option; an isolated profile opens its Files view
		String configuration = "[general]\nsingle_instance = False\n\n[run]\nworking_directory = "
				+ pythonString(absolute.getPath()) + "\n\n[view]\nFilesView.visible = True\n";
		Files.createDirectories(profile);
		Files.write(profile.resolve("configuration.ini"), configuration.getBytes(StandardCharsets.UTF_8));
		ProcessBuilder process = new ProcessBuilder(Collections.singletonList(executable));
		process.directory(absolute);
		process.environment().put("THONNY_USER_DIR", profile.toAbsolutePath().toString());
		return process;
	}

	private static String pythonString(String value) {
		return "'" + value.replace("\\", "\\\\").replace("'", "\\'").replace("\r", "\\r").replace("\n", "\\n") + "'";
	}

	private static String executable() {
		String configured = System.getProperty("cadoodle.thonny.executable");
		if (configured != null && !configured.trim().isEmpty())
			return configured;
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("mac")) {
			File application = new File("/Applications/Thonny.app/Contents/MacOS/thonny");
			if (application.isFile())
				return application.getAbsolutePath();
		}
		return os.contains("win") ? "thonny.exe" : "thonny";
	}
}
