package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;

/**
 * The Record card's own work in a steady frame (the song paused on a line): following the line being sung and the ones
 * before and after it, cutting the title, the artist and those lines to the card, and the times under the progress
 * line. The game's own drawing needs a running game and isn't counted.
 */
class RecordCardFrameGarbageTest {
	private static final Font FONT = new LinesFrameGarbageTest.SixFont();
	/** The room the card's text has, in its own units, and its dimmed lines'. */
	private static final float ROOM = 130, SIDE_ROOM = 175;
	private static Object seen;
	private static float width;

	/** The card's strip as it keeps it: the line being sung, and the ones before and after it. */
	private static final Field LYRIC = field("lyric"), ABOVE = field("above"), BELOW = field("below");
	private static final Field[] SIDES = {ABOVE, BELOW};
	private static final Style BOLD = Style.EMPTY.withFont(LyricsFont.BOLD);

	private static Field field(String name) {
		try {
			Field f = RecordCard.class.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (NoSuchFieldException e) {
			throw new AssertionError(e);
		}
	}

	private static String field(RecordCard card, String name) throws ReflectiveOperationException {
		return (String) field(name).get(card);
	}

	/** A frame of the card with its three-line strip, as {@code draw} and {@code drawLyric} go through it. */
	private static void frame(RecordCard card, PausedSong song) throws Throwable {
		SkyLyricsConfig cfg = song.cfg;
		Style style = LyricsFont.base(cfg);
		seen = NowPlayingHud.visual(NowPlayingHud.clip(FONT, BOLD, PausedSong.TRACK.title(), ROOM), BOLD);
		seen = NowPlayingHud.visual(NowPlayingHud.clip(FONT, style, PausedSong.TRACK.artist(), ROOM), style);
		long played = song.tracker.positionMs(song.tracker.snapshot()), length = PausedSong.TRACK.lengthMs();
		String left = card.timeLeftShown(played, length);
		width = LyricsFont.cachedWidth(FONT, style, left);
		seen = NowPlayingHud.visual(left, style);
		card.follow(cfg);
		for (Field side : SIDES) {
			String line = (String) side.get(card);
			String cut = NowPlayingHud.clip(FONT, style, line, SIDE_ROOM);
			width = LyricsFont.cachedWidth(FONT, style, cut);
			seen = NowPlayingHud.visual(cut, style);
		}
		String lyric = (String) LYRIC.get(card);
		width = LyricsFont.cachedWidth(FONT, style, lyric);
		seen = NowPlayingHud.visual(lyric, style);
	}

	@Test
	void aSteadyFrameBuildsNothing() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			RecordCard card = new RecordCard(song.tracker, null, song.hud);
			long plain = PausedSong.perFrame("Record card, three lines", () -> frame(card, song));
			assertTrue(plain < 40, plain + " bytes a frame");
			song.cfg.uppercase = true;
			long capitals = PausedSong.perFrame("Record card, three lines in capitals", () -> frame(card, song));
			assertTrue(capitals < 40, capitals + " bytes a frame");
		}
	}

	/** The kept lines and times are what a new card shows, and follow All caps both ways. */
	@Test
	void theKeptLinesAndTimesAreWhatANewCardShows() throws Throwable {
		try (PausedSong song = new PausedSong()) {
			RecordCard card = new RecordCard(song.tracker, null, song.hud);
			for (int i = 0; i < 3; i++) {
				card.follow(song.cfg);
			}
			assertEquals("Every word is written in the stars above", field(card, "lyric"));
			assertEquals("Neon skyline over the water tonight", field(card, "above"));
			assertEquals("Paper lanterns drifting slowly home", field(card, "below"));
			song.cfg.uppercase = true;
			card.follow(song.cfg);
			assertEquals("EVERY WORD IS WRITTEN IN THE STARS ABOVE", field(card, "lyric"));
			assertEquals("NEON SKYLINE OVER THE WATER TONIGHT", field(card, "above"));
			assertEquals("PAPER LANTERNS DRIFTING SLOWLY HOME", field(card, "below"));
			song.cfg.uppercase = false;
			card.follow(song.cfg);
			assertEquals("Neon skyline over the water tonight", field(card, "above"));
			assertEquals("Paper lanterns drifting slowly home", field(card, "below"));
			float through = song.hud.singingThrough(song.cfg);
			assertTrue(through > 0 && through < 1, "partway through the line: " + through);

			// The first line has none before it
			PausedSong.set(dev.beli.skylyrics.media.MediaTracker.class, song.tracker, "snapshot",
					new dev.beli.skylyrics.media.Snapshot(PausedSong.TRACK, 2000, false, System.nanoTime()));
			card.follow(song.cfg);
			assertEquals("Neon skyline over the water tonight", field(card, "lyric"));
			assertNull(field(card, "above"));
			assertEquals("Every word is written in the stars above", field(card, "below"));

			assertEquals(LyricsFont.ltr("-2:14"), card.timeLeftShown(67_000, 201_000));
			assertEquals(LyricsFont.ltr("-2:13"), card.timeLeftShown(68_000, 201_000), "the next second");
			assertEquals(LyricsFont.ltr("-2:14"), card.timeLeftShown(67_500, 201_000));
			assertEquals(LyricsFont.ltr("-0:20"), card.timeLeftShown(67_000, 87_000), "another song length");
			assertEquals(LyricsFont.ltr("0:00"), card.timeLeftShown(250_000, 201_000), "played to the end");
		}
	}
}
