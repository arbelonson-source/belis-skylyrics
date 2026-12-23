package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.AsRead;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.SafeFile;

/**
 * A song's timing is saved under its artist and title, and since v0.8.0 many a browser video and web radio song is read as
 * another artist and title ("【MV】Artist - Song", "Song | Artist" on the artist's own channel, a stream's "Artist - Song", a
 * file named "Band - Song.flac"). A timing v0.8.0 saved for such a song is still found, for that song only, and v0.8.0 still
 * finds it after this version changed it.
 */
class OldSongNameTimingTest {
	private static final String FIREFOX = "org.mpris.MediaPlayer2.firefox.instance_1_42";
	private static final String MPV = "org.mpris.MediaPlayer2.mpv";

	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private SkyLyricsConfig open() {
		return SkyLyricsConfig.load(file(), SafeFile::readText);
	}

	/** A settings file as v0.8.0 wrote it, with this timing for the song v0.8.0 named {title, artist}. */
	private static String fileBy080(String[] named, int ms) {
		Config080 old = new Config080();
		old.setSongOffset(named[0], named[1], ms);
		return old.toJson();
	}

	/** How v0.8.0's Linux reader named the song a player on this bus sent. */
	private static String[] linux080(String busName, String title, String artist) {
		return TitleCleaner080.clean(title, artist, TitleCleaner080.mprisPlayer(busName));
	}

	@TestFactory
	List<DynamicTest> everySongOfTheTitleCorpusFindsTheTimingV080SavedForIt() throws IOException {
		String text;
		try (InputStream in = OldSongNameTimingTest.class.getResourceAsStream("/title-corpus.tsv")) {
			assertNotNull(in, "title-corpus.tsv");
			text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		List<DynamicTest> tests = new ArrayList<>();
		// How many songs reached a timing check: a reader that named no song at all would otherwise pass every case
		java.util.concurrent.atomic.AtomicInteger checked = new java.util.concurrent.atomic.AtomicInteger();
		int number = 0;
		for (String line : text.split("\r?\n")) {
			number++;
			String[] f = line.split("\t", -1);
			if (!f[0].equals("clean")) {
				continue;
			}
			String name = number + ": " + String.join(" | ", f);
			tests.add(DynamicTest.dynamicTest(name, () -> {
				String bus = "org.mpris.MediaPlayer2." + f[1];
				String[] named = linux080(bus, f[2], f[3]);
				Track now = AsRead.linux(bus, f[2], f[3], f[5], f[4]);
				if (named[0].isEmpty() || now.isNone()) {
					return; // no song then or now (an ad): no timing to keep
				}
				SkyLyricsConfig c = SkyLyricsConfig.parse(fileBy080(named, 700)).config();
				if (aVersionOf(now, named)) {
					// v0.8.0 named this version ("Song (Sped Up)", "Song (Instrumental)") like the song itself, so the timing it
					// saved may be the song's: today they are two recordings, and the version doesn't take it
					assertEquals(0, c.songOffset(now), "a version doesn't take the timing v0.8.0 saved under the song's name");
					checked.incrementAndGet();
					return;
				}
				checked.incrementAndGet();
				assertEquals(700, c.songOffset(now), "v0.8.0 saved it as \"" + Config080.makeKey(named[0], named[1])
						+ "\", today it is \"" + SkyLyricsConfig.songKey(now) + "\"");
			}));
		}
		assertTrue(tests.size() > 150, "corpus songs: " + tests.size());
		int songs = tests.size();
		// Dynamic tests run in this order, so this one comes after every song's
		tests.add(DynamicTest.dynamicTest("most songs are named then and now", () ->
				assertTrue(checked.get() >= songs * 3 / 4, checked.get() + " of " + songs + " songs had a timing to check")));
		return tests;
	}

	/** A bracket today's title keeps after the song's name: "(Sped Up)", "(Instrumental)", "（加速版）". */
	private static final java.util.regex.Pattern KEPT_BRACKET = java.util.regex.Pattern.compile(
			"\\s*[(\\[\uFF08\uFF3B\u3010\u3014][^)\\]\uFF09\uFF3D\u3011\u3015]*[)\\]\uFF09\uFF3D\u3011\u3015]");

	/** Whether today's song is v0.8.0's {title, artist} with one kept bracket more, by the same artist: a version of it. */
	private static boolean aVersionOf(Track now, String[] named) {
		if (!now.artist().equalsIgnoreCase(named[1])) {
			return false;
		}
		java.util.regex.Matcher bracket = KEPT_BRACKET.matcher(now.title());
		while (bracket.find()) {
			String without = (now.title().substring(0, bracket.start()) + " " + now.title().substring(bracket.end())).replaceAll("\\s+", " ").strip();
			if (without.equalsIgnoreCase(named[0])) {
				return true;
			}
		}
		return false;
	}

	@Test
	void aVideoOnWindowsFindsItsV080Timing() {
		// A Japanese label's upload and a video titled with the song first, on the artist's own channel
		String[][] videos = {{"chrome.exe", "【MV】Nova Lane - Paper Moon", "Label Channel"}, {"msedge.exe", "Paper Moon | Nova Lane", "Nova Lane"}};
		for (String[] v : videos) {
			String player = v[0].startsWith("chrome") ? "chrome" : "edge";
			String[] named = TitleCleaner080.clean(v[1], v[2], player);
			Track now = AsRead.windows(v[0], v[1], v[2], "");
			assertNotEquals(Config080.makeKey(named[0], named[1]), SkyLyricsConfig.songKey(now), "the name changed since v0.8.0");
			assertEquals(-600, SkyLyricsConfig.parse(fileBy080(named, -600)).config().songOffset(now), v[1]);
		}
	}

	@Test
	void aSongNamedAfterItsFileFindsItsV080Timing() {
		// No tags: the player sends the file's name as the title, which v0.8.0 kept whole
		String title = "Nova Lane - Paper Moon.flac";
		Track linux = AsRead.linux(MPV, title, "", "", "file:///music/Nova%20Lane%20-%20Paper%20Moon.flac");
		assertEquals("Paper Moon", linux.title());
		assertEquals(400, SkyLyricsConfig.parse(fileBy080(linux080(MPV, title, ""), 400)).config().songOffset(linux));
		Track windows = AsRead.windows("vlc.exe", title, "", "");
		assertEquals("Paper Moon", windows.title());
		assertEquals(400, SkyLyricsConfig.parse(fileBy080(TitleCleaner080.clean(title, "", "vlc"), 400)).config().songOffset(windows));
	}

	@Test
	void aV080TimingStaysWithItsOwnSongOnly() {
		// v0.8.0 named the sung video and its instrumental the same, so a timing it saved may be either's: today they are two
		// recordings, and the instrumental (or another artist's song of that name) doesn't take the sung one's timing
		String[] named = linux080(FIREFOX, "Nova Lane - Paper Moon (Official Video)", "NovaLaneVEVO");
		String[] instrumental = linux080(FIREFOX, "Nova Lane - Paper Moon (Official Instrumental)", "NovaLaneVEVO");
		assertEquals(Config080.makeKey(named[0], named[1]), Config080.makeKey(instrumental[0], instrumental[1]));
		SkyLyricsConfig c = SkyLyricsConfig.parse(fileBy080(named, 700)).config();
		assertEquals(700, c.songOffset(AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Official Video)", "NovaLaneVEVO", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Official Instrumental)", "NovaLaneVEVO", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Official Karaoke Video)", "NovaLaneVEVO", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Sped Up)", "NovaLaneVEVO", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "Glass River - Paper Moon (Official Video)", "GlassRiverVEVO", "", "")));

		// and one saved for a video today's reading names otherwise stays that video's
		String[] mv = linux080(FIREFOX, "【MV】Nova Lane - Paper Moon", "Label Channel");
		c = SkyLyricsConfig.parse(fileBy080(mv, 300)).config();
		assertEquals(300, c.songOffset(AsRead.linux(FIREFOX, "【MV】Nova Lane - Paper Moon", "Label Channel", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "【MV】Nova Lane - Glass River", "Label Channel", "", "")));
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, "【MV】Glass River - Paper Moon", "Label Channel", "", "")));
	}

	@Test
	void aChangeAndAResetReachBothVersionsAfterARestart() throws Exception {
		String title = "【MV】Nova Lane - Paper Moon";
		String[] named = linux080(FIREFOX, title, "Label Channel");
		Files.writeString(file(), fileBy080(named, 700));
		SkyLyricsConfig c = open();
		Track now = AsRead.linux(FIREFOX, title, "Label Channel", "", "");
		assertEquals(700, c.songOffset(now));
		c.setSongOffset(now, c.songOffset(now) + 100); // the "lyrics late" key
		c.keysMigrated = true;
		c.save(file());

		c = open(); // a game restart: the timing shown is the one used, and there is one, not two
		now = AsRead.linux(FIREFOX, title, "Label Channel", "", "");
		assertEquals(800, c.songOffset(now), Files.readString(file()));
		assertEquals(c.syncOffsetMs + 800, c.offsetFor(now));
		assertEquals(1, c.songOffsets.size(), Files.readString(file()));
		assertEquals(800, Config080.parse(Files.readString(file())).config().songOffset(named[0], named[1]), "v0.8.0 started again");

		c.setSongOffset(now, 0); // back to 0: it must not come back from either name
		c.save(file());
		assertEquals(0, open().songOffset(AsRead.linux(FIREFOX, title, "Label Channel", "", "")), Files.readString(file()));
		assertTrue(open().songOffsets.isEmpty(), Files.readString(file()));
		assertEquals(0, Config080.parse(Files.readString(file())).config().songOffset(named[0], named[1]));
	}

	@Test
	void aTimingSavedUnderTodaysNameWinsAndAResetClearsBoth() {
		String title = "【MV】Nova Lane - Paper Moon";
		Track now = AsRead.linux(FIREFOX, title, "Label Channel", "", "");
		Config080 old = new Config080();
		String[] named = linux080(FIREFOX, title, "Label Channel");
		old.setSongOffset(named[0], named[1], 700);
		old.setSongOffset(now.title(), now.artist(), 300); // as a build between v0.8.0 and this one saved it
		SkyLyricsConfig c = SkyLyricsConfig.parse(old.toJson()).config();
		assertEquals(300, c.songOffset(now));
		c.setSongOffset(now, 0);
		assertEquals(0, c.songOffset(AsRead.linux(FIREFOX, title, "Label Channel", "", "")), c.songOffsets.toString());
	}
}
