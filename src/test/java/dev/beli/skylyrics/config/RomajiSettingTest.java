package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The Romaji setting: off until the player turns it on, and a settings file from before it existed leaves it off. */
class RomajiSettingTest {
	private static SkyLyricsConfig load(String json) {
		return SkyLyricsConfig.parse("{" + json + "}").config();
	}

	@Test
	void romajiIsOffByDefault() {
		assertFalse(new SkyLyricsConfig().showRomaji);
	}

	@Test
	void aSettingsFileFromBeforeRomajiLeavesItOff() {
		assertFalse(load("\"karaoke\": false, \"showPlainLyrics\": false").showRomaji);
		assertFalse(load("").showRomaji);
	}

	@Test
	void aSavedOnStaysOn() {
		assertTrue(load("\"showRomaji\": true").showRomaji);
		assertFalse(load("\"showRomaji\": false").showRomaji);
	}
}
