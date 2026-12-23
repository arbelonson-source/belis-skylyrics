package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.media.Track;

/**
 * The top bar's own work in a steady frame (the song paused on a line, nothing changing): choosing what it shows, its
 * sizes and the clock, the line's width and layout as the frame looks them up, and the visual order of the clock and
 * the frame rate. The game's own drawing (the pill, the text handed to it) needs a running game and isn't counted.
 */
class TopBarFrameGarbageTest {
	private static final MethodHandles.Lookup LOOKUP;
	private static final MethodHandle CURRENT_LINE, SONG_INFO, CONTENT_WIDTH, LAID, SIZES, TITLE_CUT, CLOCK_STYLE, SIZES_CLOCK, TEXT, SUNG;

	static {
		try {
			LOOKUP = MethodHandles.privateLookupIn(NowPlayingHud.class, MethodHandles.lookup());
			Class<?> content = Class.forName("dev.beli.skylyrics.render.NowPlayingHud$Content");
			Class<?> laid = Class.forName("dev.beli.skylyrics.render.NowPlayingHud$Laid");
			Class<?> sizes = Class.forName("dev.beli.skylyrics.render.NowPlayingHud$Sizes");
			Class<?> cut = Class.forName("dev.beli.skylyrics.render.NowPlayingHud$TitleCut");
			CURRENT_LINE = LOOKUP.findVirtual(NowPlayingHud.class, "currentLine", MethodType.methodType(content, SkyLyricsConfig.class, Lyrics.class))
					.asType(MethodType.methodType(Object.class, NowPlayingHud.class, SkyLyricsConfig.class, Lyrics.class));
			SONG_INFO = LOOKUP.findVirtual(NowPlayingHud.class, "songInfo", MethodType.methodType(content, Track.class, LyricsService.State.class))
					.asType(MethodType.methodType(Object.class, NowPlayingHud.class, Track.class, LyricsService.State.class));
			CONTENT_WIDTH = LOOKUP.findVirtual(NowPlayingHud.class, "contentWidth", MethodType.methodType(float.class, Font.class, Style.class, float.class, content))
					.asType(MethodType.methodType(float.class, NowPlayingHud.class, Font.class, Style.class, float.class, Object.class));
			LAID = LOOKUP.findVirtual(NowPlayingHud.class, "laid", MethodType.methodType(laid, Font.class, Style.class, float.class, String.class))
					.asType(MethodType.methodType(Object.class, NowPlayingHud.class, Font.class, Style.class, float.class, String.class));
			SIZES = LOOKUP.findVirtual(NowPlayingHud.class, "sizes", MethodType.methodType(sizes, Font.class, SkyLyricsConfig.class, int.class))
					.asType(MethodType.methodType(Object.class, NowPlayingHud.class, Font.class, SkyLyricsConfig.class, int.class));
			TITLE_CUT = LOOKUP.findStatic(NowPlayingHud.class, "titleCut", MethodType.methodType(cut, Font.class, Style.class, String.class, String.class, float.class))
					.asType(MethodType.methodType(Object.class, Font.class, Style.class, String.class, String.class, float.class));
			CLOCK_STYLE = LOOKUP.findVirtual(sizes, "clockStyle", MethodType.methodType(Style.class)).asType(MethodType.methodType(Style.class, Object.class));
			TEXT = LOOKUP.findVirtual(content, "text", MethodType.methodType(String.class)).asType(MethodType.methodType(String.class, Object.class));
			SUNG = LOOKUP.findVirtual(content, "sung", MethodType.methodType(float.class)).asType(MethodType.methodType(float.class, Object.class));
			SIZES_CLOCK = LOOKUP.findVirtual(sizes, "clock", MethodType.methodType(String.class)).asType(MethodType.methodType(String.class, Object.class));
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private static final Font FONT = new LinesFrameGarbageTest.SixFont();
	private static final int GUI_WIDTH = 480;
	private static final String FPS = "144 fps";

	/** What the bar's frame looks at, kept so the JIT can't drop the work. */
	private static Object seen;
	private static float width;

	/** A frame showing the line being sung, as {@code draw} goes through it. */
	private static void lineFrame(PausedSong song) throws Throwable {
		NowPlayingHud hud = song.hud;
		SkyLyricsConfig cfg = song.cfg;
		Lyrics lyrics = song.service.snapshot().forSong(song.tracker.track()).lyrics();
		Object line = CURRENT_LINE.invokeExact(hud, cfg, lyrics);
		Object sizes = SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH);
		Style style = LyricsFont.base(cfg);
		float scale = cfg.smoothFont ? 0.75f : 1;
		width = (float) CONTENT_WIDTH.invokeExact(hud, FONT, style, scale, line);
		seen = NowPlayingHud.visual((String) SIZES_CLOCK.invokeExact(sizes), (Style) CLOCK_STYLE.invokeExact(sizes));
		seen = NowPlayingHud.visual(FPS, style);
		// drawLyric looks the laid-out line up again
		seen = LAID.invokeExact(hud, FONT, style, scale, (String) TEXT.invokeExact(line));
	}

	/** A frame showing the song's name and artist, as at a song change. */
	private static void titleFrame(PausedSong song) throws Throwable {
		NowPlayingHud hud = song.hud;
		SkyLyricsConfig cfg = song.cfg;
		Object info = SONG_INFO.invokeExact(hud, PausedSong.TRACK, LyricsService.State.READY);
		Object sizes = SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH);
		Style style = LyricsFont.base(cfg);
		width = (float) CONTENT_WIDTH.invokeExact(hud, FONT, style, 0.75f, info);
		seen = NowPlayingHud.visual((String) SIZES_CLOCK.invokeExact(sizes), (Style) CLOCK_STYLE.invokeExact(sizes));
		seen = NowPlayingHud.visual(FPS, style);
		// A narrow pill: the name is cut and the artist follows it
		seen = TITLE_CUT.invokeExact(FONT, style, PausedSong.TRACK.title(), PausedSong.TRACK.artist(), 150.4f);
	}

	@Test
	void aSteadyFrameOfTheLineBuildsNothing() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			assertNotNull(song.hud.singingNow(song.cfg), "a line is being sung");
			long smooth = PausedSong.perFrame("Top bar, line, smooth letters", () -> lineFrame(song));
			assertTrue(smooth < 40, smooth + " bytes a frame");
			song.cfg.smoothFont = false;
			long pixel = PausedSong.perFrame("Top bar, line, Minecraft's letters", () -> lineFrame(song));
			assertTrue(pixel < 40, pixel + " bytes a frame");
		}
	}

	@Test
	void aSteadyFrameOfTheSongsNameBuildsNothing() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			long used = PausedSong.perFrame("Top bar, song name", () -> titleFrame(song));
			assertTrue(used < 40, used + " bytes a frame");
		}
	}

	/**
	 * A playing song moves on every millisecond, but the bar's line looks different only when another word is sung: the
	 * line it is given is made again only then, and colours the same words as one made fresh for that millisecond would.
	 */
	@Test
	void aPlayingLineIsMadeAgainOnlyWhenAnotherWordIsSung() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			for (boolean karaoke : new boolean[] {true, false}) {
				song.cfg.karaoke = karaoke;
				java.util.Set<Object> made = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
				float lastThrough = -1;
				// The second line, from 5 to 9 seconds into the song, a millisecond at a time
				for (long ms = 5000; ms < 9000; ms++) {
					at(song, ms);
					Object line = CURRENT_LINE.invokeExact(song.hud, song.cfg, PausedSong.LYRICS);
					assertNotNull(line, "a line at " + ms);
					made.add(line);
					float through = song.hud.singingThrough(song.cfg);
					assertTrue(through >= lastThrough, "how far through the line still moves on at " + ms);
					lastThrough = through;
					// A bar that never saw the millisecond before
					NowPlayingHud fresh = new NowPlayingHud(song.tracker, song.service, null);
					Object freshLine = CURRENT_LINE.invokeExact(fresh, song.cfg, PausedSong.LYRICS);
					assertEquals((String) TEXT.invokeExact(freshLine), (String) TEXT.invokeExact(line));
					assertEquals(fresh.singingThrough(song.cfg), through, "how far through at " + ms);
					LineLayout words = LineLayout.build((String) TEXT.invokeExact(line), 1, 4, (piece, rtl) -> piece.length());
					float sung = (float) SUNG.invokeExact(line), freshSung = (float) SUNG.invokeExact(freshLine);
					for (int i = 0; i < words.size(); i++) {
						assertEquals(words.sung(i, freshSung), words.sung(i, sung), "word " + i + " at " + ms);
					}
				}
				assertTrue(lastThrough > 0.9f, "near the end of the line: " + lastThrough);
				// "Every word is written in the stars above": 34 letters, each sung one at most once more
				int most = karaoke ? 36 : 1;
				assertTrue(made.size() <= most, made.size() + " lines made for 4000 milliseconds, karaoke " + karaoke);
			}
		}
	}

	private static void at(PausedSong song, long ms) throws Exception {
		PausedSong.set(dev.beli.skylyrics.media.MediaTracker.class, song.tracker, "snapshot",
				new dev.beli.skylyrics.media.Snapshot(PausedSong.TRACK, ms - LyricsRenderer.LEAD_MS, false, System.nanoTime()));
	}

	/** What is kept from frame to frame changes with what it was worked out from. */
	@Test
	void theKeptSizesAndLinesFollowTheSettings() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			NowPlayingHud hud = song.hud;
			SkyLyricsConfig cfg = song.cfg;
			Object smooth = SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH);
			assertEquals(smooth, (Object) SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH));
			assertEquals(Style.EMPTY.withFont(LyricsFont.BOLD), (Style) CLOCK_STYLE.invokeExact(smooth));
			cfg.smoothFont = false;
			Object pixel = SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH);
			assertEquals(Style.EMPTY.withBold(true), (Style) CLOCK_STYLE.invokeExact(pixel));
			assertNotEquals(smooth, pixel);
			cfg.smoothFont = true;
			Object narrow = SIZES.invokeExact(hud, FONT, cfg, 200);
			assertNotEquals(smooth, narrow, "another screen width");
			cfg.barStats = false;
			assertNotEquals(smooth, (Object) SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH), "no frame rate");
			cfg.barStats = true;
			cfg.barClock = false;
			assertEquals("", (String) SIZES_CLOCK.invokeExact((Object) SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH)), "no clock");
			cfg.barClock = true;
			cfg.barSize = 1.5f;
			assertNotEquals(smooth, (Object) SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH), "a bigger bar");
			cfg.barSize = 1;
			assertEquals(smooth, (Object) SIZES.invokeExact(hud, FONT, cfg, GUI_WIDTH), "and back");

			// The line in capitals, and back, as a new bar would show it
			String line = hud.singingNow(cfg);
			assertEquals("Every word is written in the stars above", line);
			cfg.uppercase = true;
			assertEquals("EVERY WORD IS WRITTEN IN THE STARS ABOVE", hud.singingNow(cfg));
			cfg.uppercase = false;
			assertEquals(line, hud.singingNow(cfg));
			Style style = LyricsFont.base(cfg);
			Object laid = LAID.invokeExact(hud, FONT, style, 0.75f, line);
			assertEquals(laid, (Object) LAID.invokeExact(hud, FONT, style, 0.75f, line));
			assertNotEquals(laid, (Object) LAID.invokeExact(hud, FONT, style, 1f, line), "another text scale");
			assertNotEquals(laid, (Object) LAID.invokeExact(hud, FONT, Style.EMPTY.withBold(true), 0.75f, line), "another style");
			assertNotEquals(laid, (Object) LAID.invokeExact(hud, FONT, style, 0.75f, "Another line entirely"), "another line");
			Object again = LAID.invokeExact(hud, FONT, style, 0.75f, line);
			assertEquals(fingerprint(laid), fingerprint(again), "the same layout");
		}
	}

	private static String fingerprint(Object laid) throws Throwable {
		LineLayout layout = (LineLayout) LOOKUP.findVirtual(laid.getClass(), "layout", MethodType.methodType(LineLayout.class)).invoke(laid);
		FormattedCharSequence[] seqs = (FormattedCharSequence[]) LOOKUP.findVirtual(laid.getClass(), "seqs",
				MethodType.methodType(FormattedCharSequence[].class)).invoke(laid);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < layout.size(); i++) {
			sb.append(layout.texts[i]).append('@').append(layout.x[i]).append('+').append(layout.w[i]).append(':');
			seqs[i].accept((v, st, cp) -> {
				sb.appendCodePoint(cp);
				return true;
			});
			sb.append(' ');
		}
		return sb.append(layout.extent).toString();
	}
}
