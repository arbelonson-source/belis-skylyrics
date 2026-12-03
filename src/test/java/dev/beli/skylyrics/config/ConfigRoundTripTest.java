package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.SafeFile;

/** What is written to the settings file and read back, whatever the computer's language and the letters in the values. */
class ConfigRoundTripTest {
	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private static Track song(String title, String artist) {
		return new Track(title, artist, "", 0, "", "x");
	}

	/** Mutation: write the settings text with String.format(default locale) or read the player name with toLowerCase() (no Locale.ROOT) and this goes red. */
	@Test
	void numbersAndNonAsciiValuesComeBackFromTheFileOnAComputerThatWritesDecimalCommas() throws Exception {
		Locale before = Locale.getDefault();
		for (Locale locale : List.of(Locale.GERMANY, Locale.FRANCE, Locale.forLanguageTag("ru-RU"), Locale.forLanguageTag("tr-TR"))) {
			Locale.setDefault(locale);
			try {
				SkyLyricsConfig c = new SkyLyricsConfig();
				c.glow = 0.35f;
				c.size = 1.25f;
				c.worldFade = 1.7f;
				c.height = -7.5f;
				c.syncOffsetMs = -250;
				c.preferredPlayer = "İSPOTİFY"; // Turkish dotted capitals: lower case must not follow the computer's language
				c.recentSearches = new java.util.ArrayList<>(List.of("Привет, мир 🎵", "日本語 ŞĞ"));
				Track russian = song("Группа крови", "Кино");
				c.setSongOffset(russian, 400);
				Files.deleteIfExists(file());
				c.save(file());

				String text = Files.readString(file(), StandardCharsets.UTF_8);
				assertFalse(text.contains("0,35") || text.contains("1,25"), locale + ": " + text);
				SkyLyricsConfig again = SkyLyricsConfig.load(file(), SafeFile::readText);
				assertEquals(0.35f, again.glow, 1e-6f, locale.toString());
				assertEquals(1.25f, again.size, 1e-6f, locale.toString());
				assertEquals(1.7f, again.worldFade, 1e-6f, locale.toString());
				assertEquals(-7.5f, again.height, 1e-6f, locale.toString());
				assertEquals(-250, again.syncOffsetMs, locale.toString());
				assertEquals("İSPOTİFY".toLowerCase(Locale.ROOT), again.preferredPlayer, locale.toString());
				assertEquals(List.of("Привет, мир 🎵", "日本語 ŞĞ"), again.recentSearches, locale.toString());
				assertEquals(400, again.songOffset(russian), locale.toString());
				assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), locale.toString());
			} finally {
				Locale.setDefault(before);
			}
		}
	}

	/** Mutation: have load() hand the text to the parser through a charset that keeps the BOM char (or strip nothing and parse with a strict reader) and the settings reset. */
	@Test
	void aFileSavedByNotepadWithAByteOrderMarkIsReadAndKeptAsItWas() throws Exception {
		String json = "{\"glow\":0.4,\"syncOffsetMs\":300,\"preferredPlayer\":\"spotify\",\"songOffsets\":{\"кино - группа крови\":250}}";
		Files.write(file(), ("﻿" + json).getBytes(StandardCharsets.UTF_8));
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), SafeFile::readText);
		assertEquals(0.4f, c.glow, 1e-6f);
		assertEquals(300, c.syncOffsetMs);
		assertEquals("spotify", c.preferredPlayer);
		assertEquals(250, c.songOffset(song("Группа крови", "Кино")));
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), "a byte order mark is no damage");
		c.syncOffsetMs = 100;
		c.save(file());
		JsonObject disk = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
		assertEquals(100, disk.get("syncOffsetMs").getAsInt());
		assertEquals(250, disk.getAsJsonObject("songOffsets").get("кино - группа крови").getAsInt());
	}

	/** Mutation: in mergeWithDisk skip removing keys that are in the base but gone from this game, and the file grows past 500. */
	@Test
	void theSongTimingsOnDiskStayAtTheLimitWhenNewSongsPushOldOnesOut() throws Exception {
		SkyLyricsConfig c = new SkyLyricsConfig();
		for (int i = 0; i < 500; i++) {
			c.setSongOffset(song("Song " + i, "Band"), 100);
		}
		c.save(file());
		for (int i = 500; i < 503; i++) {
			c.setSongOffset(song("Song " + i, "Band"), 100);
			c.save(file());
		}
		JsonObject offsets = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("songOffsets");
		assertEquals(500, offsets.size());
		assertTrue(offsets.has("band - song 502"));
		assertFalse(offsets.has("band - song 0"), "the oldest went out of the file too");
		assertEquals(500, SkyLyricsConfig.load(file(), SafeFile::readText).songOffsets.size());
	}
}
