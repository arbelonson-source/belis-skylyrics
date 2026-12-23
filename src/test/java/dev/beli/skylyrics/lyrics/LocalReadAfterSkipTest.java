package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/**
 * Skipping a song stops its lookup by interrupting the lyrics worker. When that lands just as the worker starts reading the
 * song's .lrc, the read is given up before its own thread has begun. That must not leave the reader thinking a read still
 * hangs on the disk: then every later song's .lrc was skipped for the rest of the session and the sites were asked instead.
 */
class LocalReadAfterSkipTest {
	@Test
	void aReadStoppedBeforeItStartedDoesNotTurnAwayLaterReads() throws InterruptedException {
		LocalLrc.Timed timed = new LocalLrc.Timed(uri -> "lines", LocalLrc.READ_TIMEOUT_MS);
		// Loads the classes (and the logger) first, as the game has long before any skip: loading them on an interrupted thread fails
		assertEquals("lines", timed.read("file:///music/Song.flac"));
		for (int i = 0; i < 200; i++) {
			Thread.currentThread().interrupt(); // the song changed just as its file was to be read
			timed.read("file:///music/Song.flac");
			Thread.interrupted();
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
			while (timed.stuck() && System.nanoTime() - until < 0) {
				Thread.sleep(1);
			}
			assertFalse(timed.stuck(), "round " + i + ": a read that never ran still counts as hanging");
			assertEquals("lines", timed.read("file:///music/Song.flac"), "round " + i + ": the next song's file");
		}
	}
}
