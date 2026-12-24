package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.minecraft.client.gui.Font;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;

/**
 * The room the top bar keeps on its right for the frame rate ("144 fps"): it was always three digits wide, so on a fast
 * game showing 1000 fps or more the text ran a digit past the bar's box, off a narrow screen's edge and into the effect
 * icons the box is kept clear of. Once a frame rate with more digits has shown, the room holds them, and keeps holding
 * them when the rate dips again, so the bar doesn't twitch around 1000.
 */
class BarFpsRoomTest {
	private static final MethodHandle SIZES, STATS_W, FIT;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(NowPlayingHud.class, MethodHandles.lookup());
			Class<?> sizes = Class.forName("dev.beli.skylyrics.render.NowPlayingHud$Sizes");
			SIZES = lookup.findVirtual(NowPlayingHud.class, "sizes", MethodType.methodType(sizes, Font.class, SkyLyricsConfig.class, int.class))
					.asType(MethodType.methodType(Object.class, NowPlayingHud.class, Font.class, SkyLyricsConfig.class, int.class));
			STATS_W = lookup.findVirtual(sizes, "statsW", MethodType.methodType(float.class)).asType(MethodType.methodType(float.class, Object.class));
			FIT = lookup.findVirtual(sizes, "fit", MethodType.methodType(TopBarLayout.Fit.class))
					.asType(MethodType.methodType(TopBarLayout.Fit.class, Object.class));
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private static final Font FONT = new LinesFrameGarbageTest.SixFont();
	/** A narrow screen, where the pill is as wide as the room beside the stats lets it be. */
	private static final int NARROW = 320;

	private static float statsW(PausedSong song, int guiWidth) throws Throwable {
		return (float) STATS_W.invokeExact(SIZES.invokeExact(song.hud, FONT, song.cfg, guiWidth));
	}

	/** How far right the frame rate's text reaches when the bar draws {@code fps}, past the stats' start. */
	private static float textReach(PausedSong song, int fps) {
		float scale = song.cfg.smoothFont ? 0.75f : 1;
		// The signal bars and their gap to the text (NowPlayingHud's SIGNAL_W and SIGNAL_TEXT_GAP)
		float signal = song.cfg.barPing ? TopBarLayout.EQ_W + 5 : 0;
		return signal + LyricsFont.width(FONT, LyricsFont.base(song.cfg), fps + " fps") * scale;
	}

	@Test
	void aFourDigitFrameRateFitsInTheRoomKeptForIt() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			for (boolean smooth : new boolean[] {true, false}) {
				song.cfg.smoothFont = smooth;
				song.hud.noteFps(144);
				assertTrue(textReach(song, 144) <= statsW(song, NARROW) + 1e-3f, "three digits fit, smooth " + smooth);
				song.hud.noteFps(1240);
				assertTrue(textReach(song, 1240) <= statsW(song, NARROW) + 1e-3f,
						"1240 fps reaches " + textReach(song, 1240) + " but the bar keeps " + statsW(song, NARROW) + ", smooth " + smooth);
			}
		}
	}

	@Test
	void theRoomStaysWhenTheRateDipsUnder1000Again() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			song.hud.noteFps(1003);
			float wide = statsW(song, NARROW);
			song.hud.noteFps(998);
			assertEquals(wide, statsW(song, NARROW), 1e-6f, "no twitch at 1000");
			song.hud.noteFps(60);
			assertEquals(wide, statsW(song, NARROW), 1e-6f);
		}
	}

	@Test
	void aSlowerGameKeepsTheThreeDigitRoom() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			float before = statsW(song, NARROW);
			song.hud.noteFps(240);
			song.hud.noteFps(-1);
			assertEquals(before, statsW(song, NARROW), 1e-6f);
			assertEquals(textReach(song, 999), before, 1e-3f, "the room is exactly three digits and the unit, as before");
		}
	}

	@Test
	void theWiderRoomStillKeepsTheBarOnANarrowScreen() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			song.hud.noteFps(1240);
			Object sizes = SIZES.invokeExact(song.hud, FONT, song.cfg, NARROW);
			TopBarLayout.Fit fit = (TopBarLayout.Fit) FIT.invokeExact(sizes);
			float statsW = (float) STATS_W.invokeExact(sizes);
			if (fit.stats()) {
				float right = TopBarLayout.barRight(NARROW, song.cfg.barSize, fit.pill(), statsW, true);
				assertTrue(right <= NARROW - TopBarLayout.EDGE + 1e-3f, "the stats end " + right + " inside the screen's edge");
			}
		}
	}
}
