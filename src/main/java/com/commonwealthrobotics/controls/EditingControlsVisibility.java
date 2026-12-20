package com.commonwealthrobotics.controls;

/** Keeps queued control layouts from crossing a temporary visibility change. */
final class EditingControlsVisibility {
	private boolean suppressed;
	private long revision;

	synchronized boolean setSuppressed(boolean value) {
		if (suppressed == value)
			return false;
		suppressed = value;
		revision++;
		return true;
	}

	synchronized boolean isSuppressed() {
		return suppressed;
	}

	synchronized long revision() {
		return revision;
	}

	synchronized boolean accepts(long token) {
		return !suppressed && revision == token;
	}
}
