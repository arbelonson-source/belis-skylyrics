package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * An LRCLIB copy made from a NetEase file, saved on disk by a version that still showed its credit lines ("作词 : …") as
 * sung: read back, it shows only the lyrics, without asking the lyrics sites again. Found synced lyrics are kept for
 * good, and Retry is only offered when none were found, so nothing else would ever clear them.
 */
class SavedCreditLinesTest {
	private static final Track SONG = new Track("Paper Lanterns", "Nova Lane", "Night Roads", 180_000, "", "spotify");
	private static final String AS_SAVED = "[00:00.00] 作词 : Somebody\n[00:00.21] 作曲 : Somebody\n[00:00.42] 编曲 : Somebody\n"
			+ "[00:12.00]A made-up first line\n[00:16.00]A made-up second line";

	@TempDir
	Path cache;

	private static void waitFor(java.util.function.BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	@Test
	void creditLinesInACopySavedBeforeAreNotSungEither() throws Exception {
		// What an older version saved: the copy as LRCLIB sent it
		LyricsService before = new LyricsService(t -> new LrclibClient.Result(AS_SAVED, null, false), cache);
		before.load(SONG);
		waitFor(() -> before.state() == LyricsService.State.READY, "the first lookup");
		before.shutdownAndWait(5, TimeUnit.SECONDS);

		AtomicInteger asked = new AtomicInteger();
		LyricsService now = new LyricsService(t -> {
			asked.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		}, cache);
		try {
			now.load(SONG);
			waitFor(() -> now.state() == LyricsService.State.READY, "the saved lyrics");
			assertEquals(List.of("A made-up first line", "A made-up second line"), now.lyrics().lines().stream().map(LyricLine::text).toList());
			now.awaitIdle(10, TimeUnit.SECONDS);
			assertEquals(0, asked.get(), "read from disk, not asked again");
		} finally {
			now.shutdownAndWait(5, TimeUnit.SECONDS);
		}
	}
}
