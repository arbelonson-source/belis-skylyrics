package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;

/** Two reports of one song are one song (also from a Mac player), two different songs stay two, and saved timings are still found. */
class TrackIdentityTest {
	private static final String NFC = "Beyoncé";
	private static final String NFD = "Beyoncé";

	private static Track of(String title, String artist, String album, long length, String player) {
		return new Track(title, artist, album, length, "", player);
	}

	@Test
	void composedAndDecomposedAccentsAreOneSong() {
		Track a = of("Halo", NFC, "I Am", 261_000, "spotify");
		Track b = of("Halo", NFD, "I Am", 261_000, "mac");
		assertTrue(a.sameSong(b));
		assertTrue(b.sameSong(a));
		assertEquals(SkyLyricsConfig.songKey(a), SkyLyricsConfig.songKey(b));
		Track c = of("Café", "X", "", 0, "a");
		Track d = of("Café", "X", "", 0, "b");
		assertTrue(c.sameSong(d));
	}

	@Test
	void aPlayerFlippingBetweenFormsDoesNotLookLikeANewSong() {
		Track a = of("Halo", NFC, "", 261_000, "spotify");
		Track b = of("Halo", NFD, "", 261_000, "spotify");
		assertEquals(a, b);
		assertEquals(a.hashCode(), b.hashCode());
	}

	@Test
	void aTimingSavedForTheDecomposedNameIsFoundForTheComposedOne() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.setSongOffset(of("Halo", NFD, "", 0, "mac"), 250);
		assertEquals(250, cfg.songOffset(of("Halo", NFC, "", 0, "spotify")));
		assertEquals(250, cfg.songOffset(of("HALO", NFD.toUpperCase(java.util.Locale.ROOT), "", 0, "x")));
	}

	@Test
	void invisibleCharactersAndSpacesDoNotMakeAnotherSong() {
		Track a = of("Paper Moon", "Nova Lane", "", 0, "a");
		assertTrue(a.sameSong(of("Paper Moon", "Nova Lane", "", 0, "b")));
		assertTrue(a.sameSong(of("﻿Paper​ Moon ", "Nova Lane", "", 0, "b")));
		assertTrue(a.sameSong(of("Paper  Moon", "Nova　Lane", "", 0, "b")));
		assertTrue(a.sameSong(of("Paper Moon‎", "Nova Lane", "", 0, "b")));
	}

	@Test
	void keyIgnoresCaseSpacesAndPlayerButNotTheSong() {
		Track a = of("Paper Moon", "Nova Lane", "Night", 200_000, "spotify");
		assertEquals(SkyLyricsConfig.songKey(a), SkyLyricsConfig.songKey(of("paper  moon ", "NOVA LANE", "Single", 201_000, "vlc")));
		assertFalse(SkyLyricsConfig.songKey(a).equals(SkyLyricsConfig.songKey(of("Paper Moons", "Nova Lane", "Night", 200_000, "spotify"))));
	}

	@Test
	void fullWidthLettersStayAnotherSpelling() {
		Track a = of("Paper Moon", "Nova Lane", "", 0, "a");
		Track b = of("Ｐaper Moon", "Nova Lane", "", 0, "a");
		assertFalse(a.sameSong(b));
	}

	@Test
	void anotherAlbumIsAnotherSongForTheTrackButOneForTheTiming() {
		Track a = of("Paper Moon", "Nova Lane", "Night", 200_000, "spotify");
		Track b = of("Paper Moon", "Nova Lane", "Greatest Hits", 201_000, "vlc");
		assertFalse(a.sameSong(b));
		assertEquals(SkyLyricsConfig.songKey(a), SkyLyricsConfig.songKey(b));
	}
}
