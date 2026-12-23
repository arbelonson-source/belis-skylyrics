package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;

/** The glow around the words by day: dark against the open sky, but under a roof as light as at night. */
class NoonGlowTest {
	private static final float NIGHT = LyricsRenderer.daylight(-1f, 0f);

	/** The glow copies of one frame, as their colour and opacity (0xAARRGGBB); the depth copies (2) are left out. */
	private static final class Glow implements LyricsRenderer.Canvas {
		final List<Integer> copies = new ArrayList<>();

		@Override
		public void push(float x, float y, float scale, float angle) {
		}

		@Override
		public void pop() {
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			// Lines draw their glow copies one step behind the words, the Arc (Retro) its glow ring three steps behind
			if (behind == 1 || behind == 3) {
				copies.add(argb);
			}
		}
	}

	@TempDir
	Path dir;

	@AfterEach
	void forget() throws Exception {
		RendererRig.forgetConfig();
	}

	private static SkyLyricsConfig glowing(String look) {
		SkyLyricsConfig cfg = Themes.ALL.stream().filter(t -> t.id().equals(look)).findFirst().orElseThrow().preview();
		cfg.glow = 0.8f;
		cfg.glowPick = false;
		return cfg;
	}

	/** The glow copies of one frame halfway through a line, with {@code day} of daylight and {@code view} of open sky. */
	private List<Integer> glow(SkyLyricsConfig cfg, float day, float view) throws Exception {
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			rig.rgb = cfg.color;
			rig.show(RendererRig.song(1, 3));
			rig.daylight(day);
			rig.skyView(view);
			rig.frame(5100);
			rig.now += 2_000_000_000L;
			Glow glow = new Glow();
			rig.canvas = glow;
			rig.frame(6900);
			assertFalse(glow.copies.isEmpty(), "no glow drawn");
			return glow.copies;
		}
	}

	@Test
	void underARoofAtNoonTheGlowIsAsAtNight() throws Exception {
		// On the dark ceiling a glow mixed three quarters to black can hardly be seen; at night in the same room it shines
		for (String look : new String[] {"minimal", "retro"}) {
			assertEquals(glow(glowing(look), NIGHT, 0f), glow(glowing(look), 1f, 0f), look);
		}
	}

	@Test
	void underTheOpenSkyAtNoonTheGlowIsStillDark() throws Exception {
		for (String look : new String[] {"minimal", "retro"}) {
			SkyLyricsConfig cfg = glowing(look);
			int dark = LyricsRenderer.mix(WorldWords.neon(cfg.color), 0x000000, 0.75f);
			for (int argb : glow(cfg, 1f, 1f)) {
				assertEquals(dark, argb & 0xFFFFFF, look + ": " + Integer.toHexString(argb));
			}
			assertNotEquals(glow(glowing(look), 1f, 1f), glow(glowing(look), 1f, 0f), look);
		}
	}
}
