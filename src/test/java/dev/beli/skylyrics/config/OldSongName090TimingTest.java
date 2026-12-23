package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;

import dev.beli.skylyrics.media.AsRead;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.SafeFile;

/**
 * Since v0.9.0 some browser videos are read as another artist and title: "(Clipe Oficial)" goes, a dash other than "-",
 * "\u2013" and "\u2014" splits "Artist \u2010 Song", a full-width "\uFF5C" too, a Chinese "Artist【Song】【官方MV】" names its song.
 * A timing v0.9.0 saved for such a song is still found, for that song only. The v0.9.0 names here are worked out by hand from
 * v0.9.0's TitleCleaner ({@code git show v0.9.0:src/client/java/dev/beli/skylyrics/media/TitleCleaner.java}). Made-up songs.
 */
class OldSongName090TimingTest {
	private static final String FIREFOX = "org.mpris.MediaPlayer2.firefox.instance_1_42";

	@TempDir
	Path dir;

	/** A settings file as v0.9.0 wrote it, with this timing for the song v0.9.0 named {@code title} by {@code artist}. */
	private static String fileBy090(String title, String artist, int ms) {
		JsonObject offsets = new JsonObject();
		offsets.addProperty(SkyLyricsConfig.makeKey(new Track(title, artist, "", 0, "", "")), ms);
		JsonObject file = new JsonObject();
		file.addProperty("keysMigrated", true);
		file.add("songOffsets", offsets);
		return file.toString();
	}

	private static SkyLyricsConfig by090(String title, String artist, int ms) {
		return SkyLyricsConfig.parse(fileBy090(title, artist, ms)).config();
	}

	/**
	 * Today's song for what a {@code player} sent is named otherwise than v0.9.0 named it ({@code title090} by {@code artist090}),
	 * and also otherwise than v0.8.0 did (so the v0.8.0 name doesn't find it either), and still finds the timing v0.9.0 saved.
	 */
	private static void findsIt(Track now, String player, String sentTitle, String sentArtist, String title090, String artist090) {
		String key090 = SkyLyricsConfig.makeKey(new Track(title090, artist090, "", 0, "", ""));
		assertNotEquals(key090, SkyLyricsConfig.songKey(now), "the name changed since v0.9.0");
		String[] named080 = TitleCleaner080.clean(sentTitle, sentArtist, player);
		assertNotEquals(key090, Config080.makeKey(named080[0], named080[1]), "v0.8.0 named it otherwise than v0.9.0");
		assertEquals(700, by090(title090, artist090, 700).songOffset(now), now.artist() + " - " + now.title());
	}

	@Test
	void aPortugueseOfficialClipFindsItsV090Timing() {
		String title = "\u3010MV\u3011Nova Lane - Paper Moon (Clipe Oficial)";
		Track now = AsRead.linux(FIREFOX, title, "Label Channel", "", "");
		assertEquals("Paper Moon", now.title());
		findsIt(now, "firefox", title, "Label Channel", "Paper Moon (Clipe Oficial)", "Nova Lane");
	}

	@Test
	void anotherDashFindsItsV090Timing() {
		// a hyphen (U+2010): v0.9.0 split the title only at "-", "\u2013", "\u2014" and "|", so the channel was the artist
		String title = "Nova Lane \u2010 Paper Moon | Official Video";
		Track now = AsRead.linux(FIREFOX, title, "Some Uploads", "", "");
		assertEquals("Nova Lane", now.artist());
		findsIt(now, "firefox", title, "Some Uploads", "Nova Lane \u2010 Paper Moon", "Some Uploads");
	}

	@Test
	void aFullWidthBarOnWindowsFindsItsV090Timing() {
		String title = "\u3010MV\u3011Nova Lane \uFF5C Paper Moon";
		Track now = AsRead.windows("chrome.exe", title, "Label Channel", "");
		assertEquals("Paper Moon", now.title());
		findsIt(now, "chrome", title, "Label Channel", "Nova Lane \uFF5C Paper Moon", "Label Channel");
	}

	@Test
	void aChineseBracketedSongFindsItsV090Timing() {
		String title = "星河乐队【纸月亮】【官方MV】";
		Track now = AsRead.linux(FIREFOX, title, "音乐频道", "", "");
		assertEquals("纸月亮", now.title());
		findsIt(now, "firefox", title, "音乐频道", "星河乐队【纸月亮】", "音乐频道");
	}

	@Test
	void aRemixDoesntTakeTheSongsV090Timing() {
		// v0.9.0 dropped "(Official Remix)" whole and named the remix like the song, so its timing may be the song's
		Track remix = AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Official Remix)", "Some Uploads", "", "");
		assertEquals("Paper Moon (Remix)", remix.title());
		SkyLyricsConfig c = by090("Paper Moon", "Nova Lane", 700);
		assertEquals(0, c.songOffset(remix));
		assertEquals(700, c.songOffset(AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Official Video)", "Some Uploads", "", "")));
	}

	@Test
	void aV090TimingStaysWithItsOwnSong() {
		SkyLyricsConfig c = by090("Paper Moon (Clipe Oficial)", "Nova Lane", 700);
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "【MV】Nova Lane - Glass River (Clipe Oficial)", "Label Channel", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "【MV】Glass River - Paper Moon (Clipe Oficial)", "Label Channel", "", "")));
		assertEquals(700, c.songOffset(AsRead.linux(FIREFOX, "【MV】Nova Lane - Paper Moon (Clipe Oficial)", "Label Channel", "", "")));
	}

	@Test
	void aTimingSavedUnderTodaysNameWinsAndAResetClearsBoth() {
		String title = "【MV】Nova Lane - Paper Moon (Clipe Oficial)";
		Track now = AsRead.linux(FIREFOX, title, "Label Channel", "", "");
		SkyLyricsConfig c = by090("Paper Moon (Clipe Oficial)", "Nova Lane", 700);
		c.songOffsets.put(SkyLyricsConfig.songKey(now), 300); // as a build after v0.9.0 saved it
		assertEquals(300, c.songOffset(now));
		c.setSongOffset(now, 0);
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, title, "Label Channel", "", "")), c.songOffsets.toString());
		assertTrue(c.songOffsets.isEmpty(), c.songOffsets.toString());
	}

	@Test
	void aChangeAndAResetReachTheV090TimingAfterARestart() throws Exception {
		Path file = dir.resolve("skylyrics.json");
		String title = "Nova Lane ‐ Paper Moon | Official Video";
		Files.writeString(file, fileBy090("Nova Lane ‐ Paper Moon", "Some Uploads", 700));
		SkyLyricsConfig c = SkyLyricsConfig.load(file, SafeFile::readText);
		Track now = AsRead.linux(FIREFOX, title, "Some Uploads", "", "");
		assertEquals(700, c.songOffset(now));
		c.setSongOffset(now, c.songOffset(now) + 100); // the "lyrics late" key
		c.save(file);

		c = SkyLyricsConfig.load(file, SafeFile::readText); // a game restart: one timing, the changed one
		now = AsRead.linux(FIREFOX, title, "Some Uploads", "", "");
		assertEquals(800, c.songOffset(now), Files.readString(file));
		assertEquals(1, c.songOffsets.size(), Files.readString(file));

		c.setSongOffset(now, 0); // back to 0: it must not come back from either name
		c.save(file);
		c = SkyLyricsConfig.load(file, SafeFile::readText);
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, title, "Some Uploads", "", "")), Files.readString(file));
		assertTrue(c.songOffsets.isEmpty(), Files.readString(file));
	}
}
