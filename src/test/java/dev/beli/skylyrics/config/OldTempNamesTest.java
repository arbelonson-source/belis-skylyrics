package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.SpotifyWebSource;
import dev.beli.skylyrics.util.Leftovers;
import dev.beli.skylyrics.util.SafeFile;

/**
 * 0.8.0 and 0.7.8 saved the settings, the Spotify sign-in and the Windows music reader's script through a temp file of one
 * fixed name each ({@code skylyrics.json.tmp}, {@code spotify-login.json.tmp}, {@code windows-media.ps1.tmp}). A save cut
 * off (the game killed) or refused (0.8.0's settings save when Windows, an antivirus or OneDrive held the file; 0.7.8's
 * sign-in save the same way) left it there, the sign-in's with its token in it. This version saves through unique names
 * only, so nothing replaced or removed the old one any more: it is cleaned up a day later, like this version's own.
 */
class OldTempNamesTest {
	@TempDir
	Path dir;

	private Path aged(String name, String text) throws IOException {
		Path p = Files.writeString(dir.resolve(name), text);
		Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() - 2 * Leftovers.AGE_MS));
		return p;
	}

	@Test
	void theSettingsTempOf080IsRemovedADayLater() throws Exception {
		Path file = Files.writeString(dir.resolve("skylyrics.json"), "{\"glow\": 0.4}");
		Path old = aged("skylyrics.json.tmp", "{\"glow\": 0.3}");
		SkyLyricsConfig c = SkyLyricsConfig.load(file, SafeFile::readText);
		assertEquals(0.4f, c.glow, 1e-6f);
		assertFalse(Files.exists(old));
	}

	@Test
	void theSignInTempOf080WithItsTokenIsRemovedADayLater() throws Exception {
		Path old = aged("spotify-login.json.tmp", "{\"clientId\":\"0123456789abcdef0123456789abcdef\",\"refreshToken\":\"an-old-token\",\"scopes\":\"\"}");
		new SpotifyWebSource(() -> "", dir.resolve("spotify-login.json"));
		assertFalse(Files.exists(old));
	}

	@Test
	void theWindowsReadersScriptTempOf080IsRemovedADayLater() throws Exception {
		Path old = aged("windows-media.ps1.tmp", "# 0.8.0's helper");
		Leftovers.cleanTemps(dir, "windows-media.ps1", System.currentTimeMillis()); // what the reader runs before it starts the helper
		assertFalse(Files.exists(old));
	}

	@Test
	void aFreshOneMayBeAnOlderGamesSaveUnderWayAndStays() throws Exception {
		Path file = Files.writeString(dir.resolve("skylyrics.json"), "{}");
		Path settings = Files.writeString(dir.resolve("skylyrics.json.tmp"), "{}");
		Path signIn = Files.writeString(dir.resolve("spotify-login.json.tmp"), "{}");
		SkyLyricsConfig.load(file, SafeFile::readText);
		new SpotifyWebSource(() -> "", dir.resolve("spotify-login.json"));
		assertTrue(Files.exists(settings));
		assertTrue(Files.exists(signIn));
	}

	@Test
	void onlyTheExactOldNamesAreTouched() throws Exception {
		Path file = Files.writeString(dir.resolve("skylyrics.json"), "{}");
		Path[] others = {aged("skylyrics.json.bak.tmp", "x"), aged("my-skylyrics.json.tmp", "x"), aged("skylyrics.json.tmp.bad", "x"),
				aged("skylyrics.tmp", "x"), aged("skylyrics.json.bad", "x")};
		SkyLyricsConfig.load(file, SafeFile::readText);
		for (Path p : others) {
			assertTrue(Files.exists(p), p.getFileName().toString());
		}
	}
}
