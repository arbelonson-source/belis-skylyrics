package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.media.HeardLibrary;
import dev.beli.skylyrics.media.SpotifyWebSource;
import dev.beli.skylyrics.render.CoverCache;

/**
 * The first start of a new player: no cache folder, no sign-in file, no recent-songs file. What the client builds at start
 * (in the order SkyLyricsClient.onInitializeClient builds it) must create nothing yet (a folder or file is made when there
 * is something to keep) and must say nothing at warn or error level (players paste latest.log when they ask for help).
 */
class FirstStartWritesNothingTest {
	@TempDir
	Path game;

	@Test
	void theFirstStartMakesNoFolderOrFileAndWritesNoErrorLine() throws Exception {
		Path cache = game.resolve(".cache").resolve("skylyrics");
		try (LogCapture log = new LogCapture()) {
			SpotifyWebSource spotify = new SpotifyWebSource(() -> "", cache.resolve("spotify-login.json"), () -> false);
			HeardLibrary heard = new HeardLibrary(cache.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
			LyricsService lyrics = new LyricsService((track) -> LrclibClient.Result.NOT_FOUND, cache, () -> true, () -> false, t -> false);
			CoverCache covers = new CoverCache(cache.resolve("covers"));
			// The cache tidy-up queued at start has run before anything is judged
			assertTrue(lyrics.shutdownAndWait(5, TimeUnit.SECONDS), "the lyrics worker stopped");
			covers.close();
			assertEquals(0, heard.size(), "no recent songs yet");
			assertTrue(spotify.awaitSaved(1000), "no save is waiting");

			List<String> bad = log.lines().stream().filter(l -> l.startsWith("WARN") || l.startsWith("ERROR")).toList();
			assertTrue(bad.isEmpty(), "a first start logs no warning or error: " + bad);
		}
		try (Stream<Path> left = Files.walk(game)) {
			List<Path> made = left.filter(p -> !p.equals(game)).toList();
			assertTrue(made.isEmpty(), "a first start made files or folders before they were needed: " + made);
		}
	}
}
