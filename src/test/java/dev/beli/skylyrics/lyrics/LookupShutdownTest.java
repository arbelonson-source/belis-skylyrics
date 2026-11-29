package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * Shutting the lookup down (the game closing) interrupts a lookup under way. That is not Lyrics being turned off: the song
 * is not parked to wait for them, it stays as it was (LyricsRaceTest checks the state right after a shutdown, and a lookup
 * that happened to have started when it came parked its song, so that test failed now and then).
 */
class LookupShutdownTest {
	@TempDir
	Path cache;

	@Test
	void aLookupStoppedByShutdownDoesNotParkItsSong() throws Exception {
		CountDownLatch asked = new CountDownLatch(1);
		LyricsSource slow = t -> {
			asked.countDown();
			new CountDownLatch(1).await(10, TimeUnit.SECONDS); // never answers; the shutdown interrupts it
			return LrclibClient.Result.NOT_FOUND;
		};
		LyricsService service = new LyricsService(new FallbackSource(slow, t -> LrclibClient.Result.NOT_FOUND), cache, attempt -> 60_000);
		service.load(new Track("B", "Nova Lane", "", 180_000, "", "spotify"));
		assertTrue(asked.await(10, TimeUnit.SECONDS), "the lookup started");
		assertTrue(service.shutdownAndWait(10, TimeUnit.SECONDS));
		assertEquals(LyricsService.State.LOADING, service.state(), "the song was not parked as if Lyrics were off");
	}
}
