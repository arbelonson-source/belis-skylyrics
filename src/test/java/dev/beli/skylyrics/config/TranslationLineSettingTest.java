package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** "Translation line": off until the player turns it on, and a settings file from before it existed leaves it off. */
class TranslationLineSettingTest {
	private static SkyLyricsConfig load(String json) {
		return SkyLyricsConfig.parse("{" + json + "}").config();
	}

	@Test
	void offByDefaultAndInAnOlderFile() {
		assertFalse(new SkyLyricsConfig().worldSecond);
		assertFalse(load("\"layout\": \"WORLD\", \"showRomaji\": true").worldSecond);
	}

	@Test
	void aSavedOnStaysOn() {
		assertTrue(load("\"worldSecond\": true").worldSecond);
		assertFalse(load("\"worldSecond\": false").worldSecond);
	}

	@Test
	void pickingALookLeavesItAsThePlayerSetIt() {
		for (Themes.Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			cfg.worldSecond = true;
			Themes.apply(theme, cfg);
			assertTrue(cfg.worldSecond, theme.id());
		}
	}
}
