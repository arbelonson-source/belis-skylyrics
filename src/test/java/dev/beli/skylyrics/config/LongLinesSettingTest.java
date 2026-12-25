package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** "Long lines: two arcs": off until the player turns it on, and a settings file from before it existed leaves it off. */
class LongLinesSettingTest {
	private static SkyLyricsConfig load(String json) {
		return SkyLyricsConfig.parse("{" + json + "}").config();
	}

	@Test
	void offByDefaultAndInAnOlderFile() {
		assertFalse(new SkyLyricsConfig().arcSplitLong);
		assertFalse(load("\"layout\": \"ARC\", \"showRomaji\": true").arcSplitLong);
	}

	@Test
	void aSavedOnStaysOn() {
		assertTrue(load("\"arcSplitLong\": true").arcSplitLong);
		assertFalse(load("\"arcSplitLong\": false").arcSplitLong);
	}

	@Test
	void pickingALookLeavesItAsThePlayerSetIt() {
		for (Themes.Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			cfg.arcSplitLong = true;
			Themes.apply(theme, cfg);
			assertTrue(cfg.arcSplitLong, theme.id());
		}
	}
}
