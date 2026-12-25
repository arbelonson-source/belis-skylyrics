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

	/**
	 * Today's song is named otherwise than v0.9.0's reader named it ({@code title090} by {@code artist090}), and still finds the
	 * timing v0.9.0 saved. For songs the readers themselves read otherwise since v0.9.0: an untagged file's name split at
	 * another dash, a Mac radio line split by today's rules. The v0.9.0 names come from v0.9.0's readers ({@code git show
	 * v0.9.0:src/client/java/dev/beli/skylyrics/media/MprisSource.java}, WindowsMediaSource.java, MacMediaSource.java).
	 */
	private static void readerFindsIt(Track now, String title090, String artist090) {
		String key090 = SkyLyricsConfig.makeKey(new Track(title090, artist090, "", 0, "", ""));
		assertNotEquals(key090, SkyLyricsConfig.songKey(now), "the name changed since v0.9.0");
		assertEquals(700, by090(title090, artist090, 700).songOffset(now), now.artist() + " - " + now.title());
	}

	@Test
	void anUntaggedFileWithAHyphenOnLinuxFindsItsV090Timing() {
		// v0.9.0 split a file name only at a spaced "-", "\u2013" or "\u2014": the whole name was the song, with no artist
		Track now = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///music/Nova%20Lane%20%E2%80%90%20Paper%20Moon.flac");
		assertEquals("Nova Lane", now.artist());
		readerFindsIt(now, "Nova Lane \u2010 Paper Moon", "");
	}

	@Test
	void anUntaggedFileWithAMinusSignOnLinuxFindsItsV090Timing() {
		Track now = AsRead.linux("org.mpris.MediaPlayer2.mpv", "", "", "", "file:///music/Nova%20Lane%20%E2%88%92%20Paper%20Moon.mp3");
		assertEquals("Paper Moon", now.title());
		readerFindsIt(now, "Nova Lane \u2212 Paper Moon", "");
	}

	@Test
	void anUntaggedTrackNumberFileOnLinuxFindsItsV090Timing() {
		Track now = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///music/01%20%E2%80%90%20Intro.flac");
		assertEquals("Intro", now.title());
		readerFindsIt(now, "01 \u2010 Intro", "");
	}

	@Test
	void anUntaggedFileWithAHyphenOnWindowsFindsItsV090Timing() {
		Track now = AsRead.windows("vlc.exe", "Nova Lane \u2010 Paper Moon.flac", "", "");
		assertEquals("Nova Lane", now.artist());
		readerFindsIt(now, "Nova Lane \u2010 Paper Moon", "");
	}

	@Test
	void aMacRadioTrackNumberFindsItsV090Timing() {
		// v0.9.0's Mac reader split a radio line at the first " - ", with no other rules: band "01", song "Intro"
		readerFindsIt(AsRead.mac("North Wave FM", "01 - Intro"), "Intro", "01");
	}

	@Test
	void aMacRadioEnDashFindsItsV090Timing() {
		// v0.9.0's Mac reader split only at " - ": the whole line was the song, with no band
		readerFindsIt(AsRead.mac("North Wave FM", "The Paper Gulls \u2013 Lantern Weather"), "The Paper Gulls \u2013 Lantern Weather", "");
	}

	@Test
	void aMacRadioLiveVersionFindsItsV090Timing() {
		readerFindsIt(AsRead.mac("North Wave FM", "Lantern Weather - Live"), "Live", "Lantern Weather");
	}

	@Test
	void aFileOrRadioLineNamedTheSameAsInV090KeepsItsTiming() {
		SkyLyricsConfig c = by090("Paper Moon", "Nova Lane", 700);
		assertEquals(700, c.songOffset(AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///music/Nova%20Lane%20-%20Paper%20Moon.flac")));
		assertEquals(700, c.songOffset(AsRead.linux("org.mpris.MediaPlayer2.vlc", "Paper Moon", "Nova Lane", "", "file:///music/track.flac")));
		assertEquals(700, c.songOffset(AsRead.windows("vlc.exe", "Nova Lane - Paper Moon.flac", "", "")));
		assertEquals(700, c.songOffset(AsRead.mac("North Wave FM", "Nova Lane - Paper Moon")));
	}

	@Test
	void anUntaggedFileWithATrackNumberAndABandFindsItsV090Timing() {
		// v0.9.0 dropped the track number and took the rest as the song, with no band
		Track linux = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///music/01%20-%20Nova%20Lane%20-%20Paper%20Moon.mp3");
		assertEquals("Nova Lane", linux.artist());
		readerFindsIt(linux, "Nova Lane - Paper Moon", "");
		Track windows = AsRead.windows("vlc.exe", "01 - Nova Lane - Paper Moon.mp3", "", "");
		assertEquals("Paper Moon", windows.title());
		readerFindsIt(windows, "Nova Lane - Paper Moon", "");
	}

	@Test
	void anUntaggedFileWithADottedTrackNumberFindsItsV090Timing() {
		// v0.9.0 split only at a dash, so "03. " stayed in the song's name
		Track linux = AsRead.linux("org.mpris.MediaPlayer2.mpv", "", "", "", "file:///music/03.%20Paper%20Moon.mp3");
		assertEquals("Paper Moon", linux.title());
		readerFindsIt(linux, "03. Paper Moon", "");
		Track windows = AsRead.windows("vlc.exe", "03 Paper Moon.mp3", "", "");
		assertEquals("Paper Moon", windows.title());
		readerFindsIt(windows, "03 Paper Moon", "");
	}

	@Test
	void anUntaggedFileByAThreeDigitBandFindsItsV090Timing() {
		// v0.9.0 took any one to three digits for a track number: the band was lost
		Track linux = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///music/412%20-%20Paper%20Moon.mp3");
		assertEquals("412", linux.artist());
		readerFindsIt(linux, "Paper Moon", "");
		// Windows sees only the file's name, and three digits there are a multi-disc album's disc and track, as in v0.9.0
		Track windows = AsRead.windows("vlc.exe", "412 - Paper Moon.mp3", "", "");
		assertEquals("", windows.artist());
		assertEquals(SkyLyricsConfig.makeKey(new Track("Paper Moon", "", "", 0, "", "")), SkyLyricsConfig.songKey(windows)); // v0.9.0's own name
		assertEquals(700, by090("Paper Moon", "", 700).songOffset(windows));
	}

	@Test
	void aVideoInABrowserNotListedThenFindsItsV090Timing() {
		// v0.9.0 (and v0.8.0) knew no Arc or Zen from Flathub as a browser: the channel was the artist and the title stayed whole
		String title = "Nova Lane - Paper Moon (Official Video)";
		Track arc = AsRead.windows("TheBrowserCompany.Arc_ttt1ap7aakyb4!Arc", title, "Some Uploads", "");
		Track zen = AsRead.linux("org.mpris.MediaPlayer2.app.zen_browser.zen", title, "Some Uploads", "", "");
		for (Track now : new Track[] {arc, zen}) {
			assertEquals("Paper Moon", now.title(), now.player());
			assertEquals("Nova Lane", now.artist(), now.player());
			assertEquals(700, by090(title, "Some Uploads", 700).songOffset(now), now.player());
		}
	}

	/** A video whose Hebrew, Arabic or Russian "official clip" is now left out of its name: the timing saved with it on is still the song's. */
	@Test
	void aVideoWithItsClipWordsInTheNameKeepsItsTiming() {
		String firefox = "org.mpris.MediaPlayer2.firefox.instance_1_10";
		readerFindsIt(AsRead.linux(firefox, "עומר אדם - תל אביב (קליפ רשמי)", "Some Uploads", "", ""), "תל אביב (קליפ רשמי)", "עומר אדם");
		readerFindsIt(AsRead.linux(firefox, "عمرو دياب - تملي معاك (فيديو كليب)", "Some Uploads", "", ""), "تملي معاك (فيديو كليب)", "عمرو دياب");
		readerFindsIt(AsRead.linux(firefox, "Zivert - Эгоистка | Премьера клипа", "Some Uploads", "", ""), "Эгоистка | Премьера клипа", "Zivert");
		// the singer's Latin name after the tag is now behind a "|"
		readerFindsIt(AsRead.linux(firefox, "חנן בן ארי - אם תרצי (קליפ רשמי) Hanan Ben Ari", "Some Uploads", "", ""), "אם תרצי (קליפ רשמי) Hanan Ben Ari", "חנן בן ארי");
	}

	/** Names today's version gives otherwise than v0.9.0 and v0.8.0, which both named them alike: either one's timing is found. */
	private static void findsBoth(Track now, String title090, String artist090) {
		assertNotEquals(SkyLyricsConfig.makeKey(new Track(title090, artist090, "", 0, "", "")), SkyLyricsConfig.songKey(now), "the name changed");
		assertEquals(700, by090(title090, artist090, 700).songOffset(now), now.artist() + " - " + now.title());
	}

	@Test
	void anOfficialChannelInHebrewFindsItsOldTiming() {
		String channel = "זמר בדוי - הערוץ הרשמי"; // "Made Up Singer - the official channel"
		Track now = AsRead.linux(FIREFOX, "שיר בדוי", channel, "", "");
		assertEquals("זמר בדוי", now.artist());
		findsBoth(now, "שיר בדוי", channel);
		// the song in front of the singer, now read the right way round
		String title = "שיר בדוי - זמר בדוי";
		now = AsRead.windows("chrome.exe", title, channel, "");
		assertEquals("זמר בדוי", now.artist());
		findsBoth(now, "זמר בדוי", "שיר בדוי");
	}

	@Test
	void aSecondNameRightAfterTheTagFindsItsOldTiming() {
		// "Nova Lane - Paper Moon (Official Music Video) <band> - <song>" in Russian letters: today with a "|" where the tag was
		String russian = "Группа - Луна";
		Track now = AsRead.linux(FIREFOX, "Nova Lane - Paper Moon (Official Music Video) " + russian, "Some Uploads", "", "");
		assertEquals("Paper Moon | " + russian, now.title());
		findsBoth(now, "Paper Moon " + russian, "Nova Lane");
	}

	@Test
	void aTrackNumberTouchingTheNameFindsItsOldTiming() {
		Track now = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///m/001-First%20Song.mp3");
		assertEquals("First Song", now.title());
		findsBoth(now, "001-First Song", "");
		now = AsRead.windows("vlc.exe", "001-First Song.mp3", "", "");
		assertEquals("First Song", now.title());
		findsBoth(now, "001-First Song", "");
	}
}
