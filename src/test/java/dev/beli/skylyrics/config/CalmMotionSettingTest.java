package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** "Calm motion": off until the player turns it on, and it is theirs: no look, code or older settings file changes it. */
class CalmMotionSettingTest {
	private static SkyLyricsConfig load(String json) {
		return SkyLyricsConfig.parse("{" + json + "}").config();
	}

	@Test
	void offByDefaultAndInAnOlderFile() {
		assertFalse(new SkyLyricsConfig().calmMotion);
		assertFalse(load("\"layout\": \"WORLD\", \"shootingStars\": true").calmMotion);
	}

	@Test
	void aSavedOnStaysOn() {
		assertTrue(load("\"calmMotion\": true").calmMotion);
		assertFalse(load("\"calmMotion\": false").calmMotion);
	}

	@Test
	void pickingALookOrPastingAFriendsLeavesItOn() {
		for (Themes.Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			cfg.calmMotion = true;
			Themes.apply(theme, cfg);
			assertTrue(cfg.calmMotion, theme.id());
		}
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.calmMotion = true;
		LookCode.copy(LookCode.decode(LookCode.encode(new SkyLyricsConfig())), cfg);
		assertTrue(cfg.calmMotion, "a pasted look");
	}
}
