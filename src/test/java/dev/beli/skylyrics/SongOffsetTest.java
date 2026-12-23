package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.media.Track;

class SongOffsetTest {
	private static Track track(String title, String artist, String player) {
		return new Track(title, artist, "", 180_000, "", player);
	}

	@Test
	void eachSongKeepsItsOwnTiming() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.syncOffsetMs = 200;
		Track a = track("Paper Moon", "Nova Lane", "spotify");
		Track b = track("Glass River", "Nova Lane", "spotify");
		cfg.setSongOffset(a, 300);
		assertEquals(500, cfg.offsetFor(a));
		assertEquals(200, cfg.offsetFor(b));
	}

	@Test
	void sameSongFromAnotherPlayerFindsItsTiming() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.setSongOffset(track("Paper Moon", "Nova Lane", "spotify"), -400);
		assertEquals(-400, cfg.songOffset(track("paper moon", "NOVA LANE", "firefox")));
	}

	@Test
	void backToZeroForgetsTheSongButKeepsGlobalTiming() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.syncOffsetMs = 200;
		Track a = track("Paper Moon", "Nova Lane", "spotify");
		cfg.setSongOffset(a, 300);
		assertEquals(500, cfg.offsetFor(a));

		cfg.setSongOffset(a, 0);

		assertTrue(cfg.songOffsets.isEmpty());
		assertEquals(200, cfg.offsetFor(a));
	}

	@Test
	void noSongMeansNoChange() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.setSongOffset(Track.NONE, 300);
		assertTrue(cfg.songOffsets.isEmpty());
		assertEquals(0, cfg.songOffset(Track.NONE));
	}

	/**
	 * A reader gives an advert, or a player that sends no title, as a song with no name of its own (not {@link Track#NONE}
	 * itself). A timing key pressed then was saved under "-", and every later advert and nameless song took it on.
	 */
	@Test
	void aSongWithNoNameIsNoSongForTiming() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Track advert = new Track("", "", "", 0, "", "spotify");
		Track untitled = new Track("", "Nova Lane", "", 0, "", "firefox");
		assertTrue(advert.isNone() && untitled.isNone());
		cfg.setSongOffset(advert, 300);
		cfg.setSongOffset(untitled, 200);
		assertTrue(cfg.songOffsets.isEmpty(), "saved: " + cfg.songOffsets);
		cfg.songOffsets.put(SkyLyricsConfig.songKey(advert), 300); // one an earlier version saved
		assertEquals(0, cfg.songOffset(new Track("", "", "", 0, "", "spotify")));
	}

	@Test
	void oldestSongsAreDroppedFirst() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		for (int i = 0; i < 510; i++) {
			cfg.setSongOffset(track("Song " + i, "Band", "x"), 100);
		}
		assertEquals(500, cfg.songOffsets.size());
		assertFalse(cfg.songOffsets.containsKey(SkyLyricsConfig.songKey(track("Song 0", "Band", "x"))));
		assertTrue(cfg.songOffsets.containsKey(SkyLyricsConfig.songKey(track("Song 509", "Band", "x"))));
	}

	@Test
	void timingIsCapped() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Track a = track("Paper Moon", "Nova Lane", "spotify");
		cfg.setSongOffset(a, 99_000);
		assertEquals(5000, cfg.songOffset(a));
	}

	@Test
	void theSongKeyIsMadeOncePerTrackNotEveryFrame() {
		Track a = track("Paper Moon", "Nova Lane", "spotify");
		assertSame(SkyLyricsConfig.songKey(a), SkyLyricsConfig.songKey(a));
		assertEquals("nova lane - paper moon", SkyLyricsConfig.songKey(a));
		Track b = track("Glass River", "Nova Lane", "spotify");
		assertEquals("nova lane - glass river", SkyLyricsConfig.songKey(b));
		assertEquals("nova lane - paper moon", SkyLyricsConfig.songKey(a));
	}
}
