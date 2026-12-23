package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.SameOnEveryVersion;

/** The lyrics folder on disk: what stays when it is trimmed, two games sharing it, and a folder that can't be written. */
@SameOnEveryVersion
class LyricsCacheSafetyTest {
	private static final LrclibClient.Result FOUND = new LrclibClient.Result("[00:01.00]A made-up line", null, false);

	@TempDir
	Path cache;

	private static Track track(String title) {
		return new Track(title, "Made Up Band", "Made Up Album", 200_000, "", "spotify");
	}

	private static void waitFor(BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out");
			Thread.sleep(10);
		}
	}

	private LyricsService run(Path dir, Track t, LyricsSource source) throws Exception {
		LyricsService service = new LyricsService(source, dir);
		service.load(t);
		waitFor(() -> service.state() == LyricsService.State.READY);
		service.shutdownAndWait(10, TimeUnit.SECONDS);
		return service;
	}

	private Path onlyJson() throws Exception {
		try (var files = Files.list(cache)) {
			List<Path> all = files.filter(f -> f.getFileName().toString().endsWith(".json")).toList();
			assertEquals(1, all.size(), all.toString());
			return all.get(0);
		}
	}

	@Test
	void aSongPlayedAgainIsReadAsRecentAndSurvivesTheTrim() throws Exception {
		Track played = track("Played Again");
		run(cache, played, x -> FOUND);
		Path file = onlyJson();
		file.toFile().setLastModified(1_000_000L); // saved long ago: the oldest file in the folder
		for (int i = 0; i < 4; i++) {
			Path other = Files.writeString(cache.resolve(String.format("%024x.json", i)), "{}");
			other.toFile().setLastModified(2_000_000L + i); // newer than the song's save, but never played since
		}
		// played once more, from the folder (the site is not asked)
		run(cache, played, x -> {
			throw new AssertionError("the saved lyrics are enough");
		});
		assertTrue(file.toFile().lastModified() > System.currentTimeMillis() - 60_000, "reading counts as playing");
		LyricsService.tidyDisk(cache, 3);
		assertTrue(Files.exists(file), "the song played again stays");
		assertFalse(Files.exists(cache.resolve(String.format("%024x.json", 0))), "the oldest unplayed one goes");
	}

	@Test
	void aLeftoverTempFileOfAnotherGameIsNotTouchedAndTheSaveStillWorks() throws Exception {
		// Another game writing the same song uses a temp file too: if both used one name, the second's start would cut the
		// first's half-written text, and the first's move could then put that half file in place as the saved lyrics
		Path file = cache.resolve(String.format("%024x.json", 7));
		Path theirs = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(theirs, "{\"synced\":\"[00:01.00]Half a sa");
		LyricsService.writeCache(file, new LyricsService.CacheEntry("[00:01.00]Whole", null, false, 1L, 3));
		assertEquals("{\"synced\":\"[00:01.00]Half a sa", Files.readString(theirs), "their temp file is theirs");
		assertTrue(Files.readString(file).contains("Whole"));
	}

	@Test
	void aHalfWrittenFileIsAMissNotLyrics() throws Exception {
		run(cache, track("Half"), x -> FOUND);
		Path file = onlyJson();
		String whole = Files.readString(file);
		Files.writeString(file, whole.substring(0, whole.length() / 2));
		java.util.concurrent.atomic.AtomicInteger asks = new java.util.concurrent.atomic.AtomicInteger();
		LyricsService s = run(cache, track("Half"), x -> {
			asks.incrementAndGet();
			return FOUND;
		});
		assertEquals(1, asks.get());
		assertEquals("A made-up line", s.lyrics().lines().get(0).text());
		assertEquals(whole.length(), Files.readString(file).length());
	}

	@Test
	void aFolderThatCantBeWrittenStillGivesTheLyrics() throws Exception {
		Path blocker = Files.writeString(cache.resolve("not-a-folder"), "x");
		Path badDir = blocker.resolve("lyrics"); // making this folder fails: a file is in the way
		for (String title : new String[] {"One", "Two", "Three"}) {
			LyricsService s = run(badDir, track(title), x -> FOUND);
			assertEquals(LyricsService.State.READY, s.state(), title);
			assertEquals("A made-up line", s.lyrics().lines().get(0).text(), title);
		}
		assertFalse(Files.isDirectory(badDir));
	}
}
