package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.SameOnEveryVersion;

/** Which songs share a saved lyrics file, what a file name can be made of, and saved text that isn't a lyrics file. */
@SameOnEveryVersion
class LyricsCacheKeyTest {
	@TempDir
	Path cache;

	private static void waitFor(BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out");
			Thread.sleep(10);
		}
	}

	private LyricsService play(Track t, LyricsSource source) throws Exception {
		LyricsService service = new LyricsService(source, cache);
		service.load(t);
		waitFor(() -> service.state() == LyricsService.State.READY);
		service.shutdownAndWait(10, TimeUnit.SECONDS);
		return service;
	}

	private List<Path> saved() throws Exception {
		try (var files = Files.list(cache)) {
			return files.filter(f -> f.getFileName().toString().endsWith(".json")).toList();
		}
	}

	private static Track track(String title, String artist) {
		return new Track(title, artist, "Album", 200_000, "", "spotify");
	}

	/** Mutation: drop {@code t.artist()} from the id in {@code cacheFile}: the second asks count fails (1, not 2). */
	@Test
	void sameSongInOtherCaseSharesTheFileButAnotherArtistDoesNot() throws Exception {
		AtomicInteger asks = new AtomicInteger();
		LyricsSource source = t -> {
			asks.incrementAndGet();
			return new LrclibClient.Result("[00:01.00]Line of " + t.artist(), null, false);
		};
		play(track("Hello", "Adele"), source);
		LyricsService again = play(track("HELLO", "adele"), source);
		assertEquals(1, asks.get(), "same song, other case: read from the folder");
		assertEquals("Line of Adele", again.lyrics().lines().get(0).text());
		LyricsService other = play(track("Hello", "Lionel Richie"), source);
		assertEquals(2, asks.get(), "same title, other artist: its own lookup");
		assertEquals("Line of Lionel Richie", other.lyrics().lines().get(0).text());
		assertEquals(2, saved().size());
	}

	/** Mutation: name the file after the title instead of the hash: the file-name pattern check fails. */
	@Test
	void oddNamesNeverMakeTheFileNameAndTheirTextComesBackWhole() throws Exception {
		String title = "../../evil\\:*?\"<>| 🎵 مرحبا é";
		String line = "שלום 😀 café";
		AtomicInteger asks = new AtomicInteger();
		LyricsSource source = t -> {
			asks.incrementAndGet();
			return new LrclibClient.Result("[00:01.00]" + line, null, false);
		};
		play(track(title, "A/B"), source);
		List<Path> files = saved();
		assertEquals(1, files.size());
		assertTrue(files.get(0).getFileName().toString().matches("[0-9a-f]{24}\\.json"), files.toString());
		assertEquals(cache, files.get(0).getParent());
		LyricsService again = play(track(title, "A/B"), x -> {
			throw new AssertionError("the saved lyrics are enough");
		});
		assertEquals(line, again.lyrics().lines().get(0).text());
		assertEquals(1, asks.get());
	}

	/** Mutation: let readCache rethrow instead of catching: the first junk file fails the lookup. */
	@Test
	void savedTextThatIsNotALyricsFileIsAMissAndIsWrittenOver() throws Exception {
		for (String junk : new String[] {"", "null", "[]", "\"x\"", "{\"synced\":5}", "{\"romaji\":{}}", "{\"synced\":{\"a\":1}}", "\u0000\u0000"}) {
			Track t = track("Junk " + junk.length() + junk.hashCode(), "Band");
			play(t, x -> new LrclibClient.Result("[00:01.00]Fresh", null, false)); // creates the file name
			Path file = saved().stream().max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified())).orElseThrow();
			Files.writeString(file, junk);
			AtomicInteger asks = new AtomicInteger();
			LyricsService s = play(t, x -> {
				asks.incrementAndGet();
				return new LrclibClient.Result("[00:01.00]Fresh", null, false);
			});
			assertEquals(1, asks.get(), "junk " + junk);
			assertEquals("Fresh", s.lyrics().lines().get(0).text(), "junk " + junk);
			assertTrue(Files.readString(file).contains("Fresh"), "written over: " + junk);
		}
	}
}
