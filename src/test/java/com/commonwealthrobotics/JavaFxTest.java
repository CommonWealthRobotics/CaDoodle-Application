package com.commonwealthrobotics;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;

import com.sun.javafx.application.PlatformImpl;

import javafx.application.Platform;

public abstract class JavaFxTest {
	private static boolean initialized;

	@BeforeAll
	protected static synchronized void initializeJavaFx() throws Exception {
		if (initialized)
			return;
		FutureTask<Void> startup = new FutureTask<>(() -> Platform.setImplicitExit(false), null);
		PlatformImpl.startup(startup);
		startup.get(15, TimeUnit.SECONDS);
		initialized = true;
	}
}
