package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.TapSession.Page;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.render.LyricsRenderer;

/** Tap to sync from opening it to Undo, on a pretend player: what is saved, for which song, and what the player is told. */
class TapSessionTest {
	private static final long MS = 1_000_000L;
	private static final Track SONG = new Track("Paper Moon", "Nova Lane", "", 180_000, "", "spotify");
	private static final Track OTHER = new Track("Glass River", "Nova Lane", "", 180_000, "", "spotify");

	private final SkyLyricsConfig cfg = new SkyLyricsConfig();
	private int saves;
	private Track track = SONG;
	private Lyrics lyrics = lines(20);
	private boolean playing = true, placed = true;
	/** The song's position in ms, which the clock runs with. */
	private long position;
	private long clock = 50_000 * MS;
	private final TapSession tap = new TapSession(() -> new TapSession.Song(track, lyrics, "No lyrics found for this song. Try Retry.", position, playing, placed),
			cfg, () -> saves++, () -> clock);

	private static Lyrics lines(int n) {
		List<LyricLine> lines = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			lines.add(new LyricLine(5_000 + i * 4_000L, "made-up line " + i));
		}
		return new Lyrics(lines, true, false);
	}

	private void playTo(long ms) {
		while (position < ms) {
			long step = Math.min(50, ms - position);
			position += step;
			clock += step * MS;
			tap.frame();
		}
	}

	/** Taps on the shown lines as they are sung, each {@code off} ms before its stamp, until it is settled. */
	private void tapAlong(long off, int taps) {
		tap.frame();
		for (int i = 0; i < taps; i++) {
			String line = tap.line();
			long stamp = lyrics.lines().stream().filter(l -> l.text().equals(line)).findFirst().orElseThrow().timeMs();
			playTo(stamp - off);
			assertEquals(line, tap.line(), "the line still shows when it is sung");
			tap.tap();
		}
	}

	@Test
	void threeTapsPutThisSongInTimeAndNoOther() {
		tapAlong(1_200, 3);
		assertEquals(Page.DONE, tap.page());
		assertEquals("In time now", tap.words());
		assertEquals("This song: +1.20 s", tap.under());
		assertEquals(1_200, cfg.songOffset(SONG));
		assertEquals(0, cfg.songOffset(OTHER));
		assertEquals(0, cfg.syncOffsetMs, "the timing of every song stays");
		assertEquals(1, saves);
	}

	@Test
	void theLyricsThenShowEachLineTheUsualMomentBeforeItIsSung() {
		cfg.syncOffsetMs = 250;
		cfg.setSongOffset(SONG, -700);
		tapAlong(1_200, 3);
		assertEquals(950, cfg.songOffset(SONG), "with the 0.25 s every song has, 1.2 s");
		// A line stamped T is sung at T - 1200; it shows 150 ms before that, as every line of a song in time does
		long sung = 60_000 - 1_200;
		assertEquals(60_000, LyricsRenderer.songTime(sung - LyricsRenderer.LEAD_MS, cfg, SONG));
	}

	@Test
	void nothingChangesBeforeTheTapsAgree() {
		cfg.setSongOffset(SONG, 300);
		Map<String, Integer> was = Map.copyOf(cfg.songOffsets);
		tapAlong(1_200, 2);
		assertEquals(Page.ASK, tap.page());
		assertEquals(2, tap.agreed());
		assertEquals(was, cfg.songOffsets);
		assertEquals(0, saves);
	}

	@Test
	void undoPutsTheOldTimingBackOnce() {
		cfg.setSongOffset(SONG, 300);
		tapAlong(-900, 3);
		assertEquals(-900, cfg.songOffset(SONG));
		tap.undo();
		assertEquals(Page.UNDONE, tap.page());
		assertEquals(300, cfg.songOffset(SONG));
		assertEquals("This song: +0.30 s", tap.under());
		assertEquals(2, saves);
		cfg.setSongOffset(SONG, 100);
		tap.undo();
		assertEquals(100, cfg.songOffset(SONG), "a second Undo does nothing");
	}

	@Test
	void undoForgetsASongThatHadNoTimingOfItsOwn() {
		tapAlong(1_200, 3);
		assertEquals(1, cfg.songOffsets.size());
		tap.undo();
		assertTrue(cfg.songOffsets.isEmpty());
	}

	@Test
	void undoAfterTheNextSongStartedIsStillForTheSongThatWasTapped() {
		tapAlong(1_200, 3);
		track = OTHER;
		position = 0;
		tap.frame();
		assertEquals(Page.DONE, tap.page(), "how it went stays up");
		assertTrue(tap.song().contains("Paper Moon"), tap.song());
		assertEquals("", tap.sungNow(), "no line of the song before");
		tap.undo();
		assertEquals(0, cfg.songOffset(SONG));
		assertEquals(0, cfg.songOffset(OTHER));
	}

	@Test
	void theNextSongStartsTheTapsOver() {
		tapAlong(1_200, 2);
		track = OTHER;
		position = 0;
		tap.frame();
		assertEquals(0, tap.agreed(), "taps on two songs never count together");
		assertEquals(Page.ASK, tap.page());
		tapAlong(-800, 3);
		assertEquals(-800, cfg.songOffset(OTHER));
		assertEquals(0, cfg.songOffset(SONG));
	}

	@Test
	void anAlbumThatComesLateIsStillTheSameSong() {
		tapAlong(1_200, 2);
		track = new Track("Paper Moon", "Nova Lane", "Late Album", 180_000, "cover", "spotify");
		tap.frame();
		assertEquals(2, tap.agreed());
	}

	@Test
	void aSongInTimeIsLeftAsItIs() {
		cfg.setSongOffset(SONG, 500);
		tapAlong(460, 3);
		assertEquals(Page.ALREADY, tap.page());
		assertEquals(500, cfg.songOffset(SONG));
		assertEquals("Nothing was changed", tap.under());
		assertEquals(0, saves);
	}

	@Test
	void aPausedSongTakesNoTaps() {
		tap.frame();
		playTo(3_800);
		playing = false;
		tap.tap();
		assertEquals(0, tap.agreed());
		assertEquals("The music is paused", tap.note());
		clock += 4_000 * MS;
		assertEquals("", tap.note(), "the note goes by itself");
		playing = true;
		tapAlong(1_200, 3);
		assertEquals(Page.DONE, tap.page());
	}

	@Test
	void itSaysNoKindlyAndWhy() {
		lyrics = Lyrics.NONE;
		tap.frame();
		assertEquals(Page.CANT, tap.page());
		assertEquals("No lyrics found for this song. Try Retry.", tap.words(), "what the Music tab says");
		lyrics = new Lyrics(lines(20).lines(), false, false);
		tap.frame();
		assertEquals("This song has too few timed lines to tap along to", tap.words());
		lyrics = lines(20);
		placed = false;
		tap.frame();
		assertEquals("This player doesn't say how far into the song it is, so taps can't set the timing", tap.words());
		tap.tap();
		tap.skip();
		tap.undo();
		assertEquals(Page.CANT, tap.page());
		assertEquals("", tap.under());
		assertNull(tap.line());
		assertTrue(cfg.songOffsets.isEmpty());
		assertEquals(0, saves);
		// The lyrics come in, or the player says where it is: it goes on by itself
		placed = true;
		tap.frame();
		assertEquals(Page.ASK, tap.page());
		assertEquals("made-up line 0", tap.line());
	}

	@Test
	void nothingPlaying() {
		track = Track.NONE;
		tap.frame();
		assertEquals(Page.CANT, tap.page());
		assertEquals("", tap.song());
		tap.tap();
		assertTrue(cfg.songOffsets.isEmpty());
	}

	@Test
	void aPressRightAfterTheLastTapIsNotForTheNewButtons() {
		tapAlong(1_200, 2);
		assertFalse(tap.settling());
		tapAlong(1_200, 1);
		assertTrue(tap.settling());
		clock += 999 * MS;
		assertTrue(tap.settling());
		clock += 2 * MS;
		assertFalse(tap.settling());
	}

	@Test
	void tapsAllOverChangeNothingAndCanBeTriedAgain() {
		tap.frame();
		for (long error : new long[] {0, -900, 900, -1_800, 1_800, 2_700}) {
			String line = tap.line();
			playTo(lyrics.lines().stream().filter(l -> l.text().equals(line)).findFirst().orElseThrow().timeMs() + error);
			tap.tap();
		}
		assertEquals(Page.MIXED, tap.page());
		assertTrue(cfg.songOffsets.isEmpty());
		assertEquals(0, saves);
		tap.again();
		assertEquals(Page.ASK, tap.page());
		assertEquals(0, tap.agreed());
		tapAlong(1_200, 3);
		assertEquals(1_200, cfg.songOffset(SONG));
	}

	@Test
	void lyricsOfAnotherRecordingAreSaidToBeSo() {
		tapAlong(-5_600, 3);
		assertEquals(Page.TOO_FAR, tap.page());
		assertTrue(cfg.songOffsets.isEmpty());
	}

	@Test
	void skippingShowsAnotherLine() {
		tap.frame();
		String first = tap.line();
		tap.skip();
		assertNotEquals(first, tap.line());
		assertEquals(0, tap.agreed());
	}

	@Test
	void afterwardsTheLineBeingSungShowsInItsNewTime() {
		tapAlong(1_200, 3);
		playTo(41_000 - 1_200 + 500); // half a second into the singing of the line stamped 41.0
		assertEquals("made-up line 9", tap.sungNow());
	}
}
