package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * A song played from a file had no lyrics anywhere; the player put a timed .lrc beside it and pressed Retry, which showed
 * it. After the game is started again (a new lyrics service over the same lyrics folder) the same song shows the file's
 * lines at once: no Retry, and no site asked, although the site's "no lyrics" answer is still saved. Nothing here depends
 * on the Minecraft version.
 */
class LocalLyricRestartTest {
	private static final String FILE_LINES = "[00:01.00]A made-up line from the file\n[00:04.00]Another made-up line";

	@TempDir
	Path cache;
	@TempDir
	Path music;

	private final List<Track> asked = new CopyOnWriteArrayList<>();
	private LyricsService first;
	private LyricsService second;

	@AfterEach
	void stop() {
		if (first != null) {
			first.shutdown();
		}
		if (second != null) {
			second.shutdown();
		}
	}

	private LyricsService start() {
		return new LyricsService(track -> {
			asked.add(track);
			return LrclibClient.Result.NOT_FOUND;
		}, cache, failures -> 30);
	}

	private static void waitFor(String what, BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	private static String firstLine(LyricsService service) {
		List<LyricLine> lines = service.lyrics().lines();
		return lines.isEmpty() ? "" : lines.get(0).text();
	}

	@Test
	void aRecoveredLocalLyricShowsAfterARestartWithoutRetry() throws Exception {
		Path audio = Files.writeString(music.resolve("Made Up Song.flac"), "");
		Track song = new Track("Made Up Song", "Made Up Band", "", 200_000, "", "vlc", audio.toUri().toString());

		first = start();
		first.load(song);
		waitFor("no lyrics", () -> first.state() == LyricsService.State.NOT_FOUND);
		assertEquals(1, asked.size());

		Files.writeString(music.resolve("Made Up Song.lrc"), FILE_LINES);
		first.retry();
		waitFor("the file's lyrics after Retry", () -> firstLine(first).contains("from the file"));
		first.shutdown();
		int askedBefore = asked.size();

		// The game started again: the same song, the same lyrics folder
		second = start();
		second.load(song);
		waitFor("the file's lyrics after the restart", () -> second.state() == LyricsService.State.READY);
		assertEquals("A made-up line from the file", firstLine(second));
		assertTrue(second.lyrics().synced());
		assertEquals(askedBefore, asked.size(), "a site was asked although the file was there");
	}
}
