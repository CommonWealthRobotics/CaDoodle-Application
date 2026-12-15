package com.commonwealthrobotics;

final class OperationProgress {
	private OperationProgress() {
	}

	static void await(Thread operation, long delayMillis, Runnable progress, Runnable close) {
		try {
			Thread.sleep(delayMillis);
			while (operation.isAlive()) {
				progress.run();
				operation.join(100);
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} finally {
			close.run();
		}
	}
}
