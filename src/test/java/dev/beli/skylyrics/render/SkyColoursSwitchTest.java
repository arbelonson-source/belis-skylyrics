package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.SkyColors;
import org.junit.jupiter.api.Test;

/**
 * Switching Sky colours at night (the mod's own settings leave the sky in view) glides like the rest of the sky's
 * settings, and the Album colours start from the cover playing now. On main the aurora, nebula and stars took the new
 * colours in one frame, and going back to Album showed an old song's cover colour first, then slid from it.
 */
class SkyColoursSwitchTest {
	private static final float FRAME = 1 / 60f;
	private static final int LYRICS = 0x3366FF, OLD_COVER = 0xFF2020, COVER = 0x20E040;

	@Test
	void switchingToAlbumGlidesFromTheLyricsColourToTheCoverPlayingNow() throws Exception {
		SkyEffects sky = new SkyEffects(null, null, null, null);
		// An earlier song's cover was shown with Album, then Lyrics was picked and another song came on
		run(sky, SkyColors.ALBUM, OLD_COVER, 120);
		run(sky, SkyColors.LYRICS, COVER, 300);
		assertEquals(LYRICS, tint(sky));
		sky.skyColours(SkyColors.ALBUM, LYRICS, COVER, FRAME);
		assertTrue(apart(tint(sky), LYRICS) <= 6, "a frame after picking Album the sky has only begun to change: "
				+ hex(tint(sky)));
		int frames = 1, last = tint(sky), biggestStep = 0;
		while (tint(sky) != COVER && frames < 600) {
			sky.skyColours(SkyColors.ALBUM, LYRICS, COVER, FRAME);
			biggestStep = Math.max(biggestStep, apart(tint(sky), last));
			// Never on its way to the old song's colour: the red channel only falls from the lyrics colour's to the cover's
			assertTrue((tint(sky) >> 16 & 255) <= (LYRICS >> 16 & 255) + 1, "headed for an old cover: " + hex(tint(sky)));
			last = tint(sky);
			frames++;
		}
		assertEquals(COVER, tint(sky), "it ends on the cover's colour itself");
		assertEquals(90, frames, 3, "over the sky's usual one and a half seconds");
		assertTrue(biggestStep <= 12, "no frame jumps: the biggest step was " + biggestStep);
	}

	@Test
	void switchingAwayFromAlbumGlidesBackToTheLyricsColour() throws Exception {
		SkyEffects sky = new SkyEffects(null, null, null, null);
		run(sky, SkyColors.ALBUM, COVER, 120);
		assertEquals(COVER, tint(sky));
		sky.skyColours(SkyColors.LYRICS, LYRICS, COVER, FRAME);
		assertTrue(apart(tint(sky), COVER) <= 6, "a frame after picking Lyrics the sky still shows the cover's colour: "
				+ hex(tint(sky)));
		run(sky, SkyColors.LYRICS, COVER, 120);
		assertEquals(LYRICS, tint(sky));
	}

	@Test
	void switchingToClassicTurnsTheColoursBackGradually() throws Exception {
		SkyEffects sky = new SkyEffects(null, null, null, null);
		run(sky, SkyColors.LYRICS, COVER, 120);
		float full = follow(sky);
		assertEquals(SkyPalette.follow(LYRICS), full, 1e-6f);
		sky.skyColours(SkyColors.CLASSIC, LYRICS, COVER, FRAME);
		assertTrue(follow(sky) > 0.95f * full, "a frame after picking Classic the colours have only begun to turn back: "
				+ follow(sky));
		run(sky, SkyColors.CLASSIC, COVER, 120);
		assertEquals(0, follow(sky), "Classic in the end: the aurora's own colours");
		run(sky, SkyColors.LYRICS, COVER, 1);
		assertTrue(follow(sky) < 0.05f * full, "and back again just as gradually: " + follow(sky));
	}

	@Test
	void aSkyThatWasHiddenComesBackInTheCoverColourPlayingNow() throws Exception {
		SkyEffects sky = new SkyEffects(null, null, null, null);
		run(sky, SkyColors.ALBUM, OLD_COVER, 120);
		// Day, a pause or the Nether: the sky isn't drawn while the next song's cover comes in
		sky.hideSky();
		sky.skyColours(SkyColors.ALBUM, LYRICS, COVER, FRAME);
		assertEquals(COVER, tint(sky), "back at night with the cover playing now, not sliding over from the last song's");
		// While it shows, a new cover is still eased towards
		sky.skyColours(SkyColors.ALBUM, LYRICS, OLD_COVER, FRAME);
		assertTrue(apart(tint(sky), COVER) <= 12, "a cover change while the sky shows still glides: " + hex(tint(sky)));
	}

	@Test
	void aSteadyChoiceGivesExactlyItsColours() throws Exception {
		for (SkyColors mode : SkyColors.values()) {
			SkyEffects sky = new SkyEffects(null, null, null, null);
			run(sky, mode, COVER, 200);
			assertEquals(mode == SkyColors.ALBUM ? COVER : LYRICS, tint(sky), mode.name());
			assertEquals(mode == SkyColors.CLASSIC ? 0 : SkyPalette.follow(tint(sky)), follow(sky), 0f, mode.name());
		}
	}

	private static void run(SkyEffects sky, SkyColors mode, int cover, int frames) {
		for (int i = 0; i < frames; i++) {
			sky.skyColours(mode, LYRICS, cover, FRAME);
		}
	}

	/** The biggest difference of one channel between two colours. */
	private static int apart(int a, int b) {
		int most = 0;
		for (int shift = 0; shift <= 16; shift += 8) {
			most = Math.max(most, Math.abs((a >> shift & 255) - (b >> shift & 255)));
		}
		return most;
	}

	private static String hex(int rgb) {
		return String.format("#%06X", rgb);
	}

	private static int tint(SkyEffects sky) throws Exception {
		return (int) field(sky, "tint");
	}

	private static float follow(SkyEffects sky) throws Exception {
		return (float) field(sky, "follow");
	}

	private static Object field(Object o, String name) throws Exception {
		java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}
}
