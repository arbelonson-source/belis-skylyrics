package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.SafeFile;

/**
 * Two artists have a song of the same name and only one has its own timing. Moving the Timing slider back to zero (the
 * global timing, which the slider writes straight to {@code syncOffsetMs}) while that one plays must leave the other with
 * no timing of its own: it plays at plain zero, before and after the game is started again.
 */
class SameTitleGlobalResetTest {
	@TempDir
	Path dir;

	private static Track track(String artist) {
		return new Track("Paper Moon", artist, "", 180_000, "", "spotify");
	}

	private static SkyLyricsConfig open(Path file) {
		return SkyLyricsConfig.load(file, SafeFile::readText);
	}

	@Test
	void resettingGlobalTimingGivesTheOtherArtistNoTimingOfItsOwn() throws Exception {
		Path file = dir.resolve("skylyrics.json");
		Track adjusted = track("Nova Lane");
		Track other = track("Iron Field");

		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.syncOffsetMs = 800;
		cfg.setSongOffset(adjusted, 1200);
		cfg.save(file);
		// Both songs are read (the other one too) before the reset, as when the player skips between them
		assertEquals(2000, cfg.offsetFor(adjusted));
		assertEquals(800, cfg.offsetFor(other));

		cfg.syncOffsetMs = 0; // the Timing slider back to the middle while the adjusted song plays
		cfg.save(file);

		assertEquals(Map.of(SkyLyricsConfig.songKey(adjusted), 1200), cfg.songOffsets);
		assertEquals(1200, cfg.offsetFor(adjusted));
		assertEquals(0, cfg.songOffset(other));
		assertEquals(0, cfg.offsetFor(other));

		// Started again: the same on disk
		SkyLyricsConfig again = open(file);
		assertEquals(0, again.syncOffsetMs);
		assertEquals(Map.of(SkyLyricsConfig.songKey(adjusted), 1200), again.songOffsets);
		assertFalse(again.songOffsets.containsKey(SkyLyricsConfig.songKey(other)));
		assertEquals(1200, again.offsetFor(adjusted));
		assertEquals(0, again.offsetFor(other));
	}

	@Test
	void theOtherArtistPlayedAfterTheResetStillHasNone() throws Exception {
		Path file = dir.resolve("skylyrics.json");
		Track adjusted = track("Nova Lane");
		Track other = track("Iron Field");

		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.syncOffsetMs = -600;
		cfg.setSongOffset(adjusted, 400);
		cfg.syncOffsetMs = 0;
		// The "This song" slider read for the other artist shows zero; leaving it at zero saves nothing for it
		cfg.setSongOffset(other, cfg.songOffset(other));
		cfg.save(file);

		SkyLyricsConfig again = open(file);
		assertEquals(Map.of(SkyLyricsConfig.songKey(adjusted), 400), again.songOffsets);
		assertEquals(0, again.offsetFor(other));
		assertEquals(400, again.offsetFor(adjusted));
	}
}
