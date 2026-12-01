package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.InLanguage;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.media.Track;

/** Lyrics read from the song's own .lrc file say so on the Music tab's Lyrics row, in every language the mod has. */
class LocalLrcStatusTest {
	private static final Track SONG = new Track("Paper Moon", "Nova Lane", "", 180_000, "", "mpv", "file:///music/paper-moon.flac");
	private static final Lyrics SITE = LrcParser.parseSynced("[00:01.00]A made-up line\n[00:05.00]Another made-up line");
	private static final String KEY = "skylyrics.ui.found_in_the_song_s_lrc_file";

	private static String status(Lyrics lyrics) {
		return SkyLyricsScreen.lyricsStatus(SONG, new LyricsService.Snapshot(SONG, lyrics, LyricsService.State.READY), true);
	}

	@Test
	void lyricsFromTheFileSayWhereTheyCameFrom() throws Exception {
		try (InLanguage en = InLanguage.of("en_us")) {
			assertEquals("Found, in the song's .lrc file", status(SITE.asFromFile()));
			assertEquals("Found, with timing", status(SITE), "lyrics from a site say what they always said");
		}
	}

	@Test
	void theWordsAreMarkedAndTheMarkSurvivesOnlyOnTheFilesOwnLyrics() {
		assertTrue(SITE.asFromFile().fromFile());
		assertFalse(SITE.fromFile());
		assertEquals(SITE.lines(), SITE.asFromFile().lines());
		assertFalse(SITE.sameAs(SITE.asFromFile()), "the same words from another place are not 'the same lyrics read again'");
		assertTrue(SITE.asFromFile().sameAs(SITE.asFromFile()));
	}

	@Test
	void everyLanguageFileHasTheText() throws Exception {
		Path lang = Path.of("src/main/resources/assets/skylyrics/lang");
		String english;
		try (Reader r = Files.newBufferedReader(lang.resolve("en_us.json"), StandardCharsets.UTF_8)) {
			english = new Gson().fromJson(r, JsonObject.class).get(KEY).getAsString();
		}
		try (Stream<Path> files = Files.list(lang)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
				try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
					JsonObject json = new Gson().fromJson(r, JsonObject.class);
					assertTrue(json.has(KEY), file + " has no text for lyrics from the song's own .lrc");
					assertTrue(json.get(KEY).getAsString().contains("lrc") || json.get(KEY).getAsString().contains("LRC"), file.toString());
					if (!file.getFileName().toString().equals("en_us.json")) {
						assertNotEquals(english, json.get(KEY).getAsString(), file + " is still English");
					}
				}
			}
		}
	}
}
