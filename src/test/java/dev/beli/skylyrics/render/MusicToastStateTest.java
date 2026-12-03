package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MusicToastStateTest {
	@Test
	void notShowingBeforeTheToastWasEverUpdated() {
		assertFalse(MusicToastState.showing(false, 0, 0));
	}

	@Test
	void showingWhileUpdatesAreRecentAndGoneWhenTheyStop() {
		long t = 10_000_000_000L;
		assertTrue(MusicToastState.showing(true, t, t + MusicToastState.WINDOW_NANOS));
		assertFalse(MusicToastState.showing(true, t, t + MusicToastState.WINDOW_NANOS + 1));
	}
}
