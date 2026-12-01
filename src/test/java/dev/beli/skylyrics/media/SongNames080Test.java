package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The name v0.8.0 gave a song, remembered for the song today's reading made of it: what {@link SongNames080} reads, one
 * decision at a time. (How a timing v0.8.0 saved is found with it is in OldSongNameTimingTest.) Songs are made up.
 */
class SongNames080Test {
	private static Track sent(String title, String artist, String player) {
		return new Track(title, artist, "Moon Album", 183_000, "https://example.test/cover.jpg", player, "https://example.test/watch");
	}

	/** A song of today's reading that no sent song names alike, so that anything v0.8.0 read differently is noted for it. */
	private static Track other(Track sent) {
		return new Track("today " + sent.title(), "Today", "", 0, "", sent.player());
	}

	/** The song v0.8.0 named what the player {@code sent}, as remembered for another reading of it; null when it is not remembered. */
	private static Track then(Track sent) {
		Track today = other(sent);
		assertSame(today, SongNames080.note(sent, today));
		return SongNames080.named080(today);
	}

	private static void assertThen(String title, String artist, Track sent) {
		Track then = then(sent);
		assertNotNull(then, "v0.8.0 read \"" + sent.title() + "\" by \"" + sent.artist() + "\" as " + title + " / " + artist);
		assertEquals(title + " / " + artist, then.title() + " / " + then.artist(), "the player " + sent.player() + " sent " + sent.title());
	}

	// ---- A browser, or not ---------------------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {"firefox", "chromium", "chrome", "google-chrome", "brave", "vivaldi", "opera", "edge", "msedge", "zen",
			"librewolf", "plasma-browser-integration", "Firefox", "CHROME", "MsEdge"})
	void aBrowserVideoIsSplitAtItsDash(String player) {
		assertThen("Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon", "Label Channel", player));
	}

	@ParameterizedTest
	@ValueSource(strings = {"spotify", "mpv", "vlc", "rhythmbox", "firefox-esr", "chrome.exe", "mozilla-firefox", "", "browser"})
	void anotherPlayersTitleStaysWholeAndItsArtistStays(String player) {
		// A file named "Band - Song.flac" or a web radio's "Artist - Song": 0.8.0 kept it as it came
		assertThen("Nova Lane - Paper Moon", "Label Channel", sent("Nova Lane - Paper Moon", "Label Channel", player));
	}

	@Test
	void theBrowserNameIsReadInEnglishWhateverTheComputersLanguage() {
		Locale before = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("tr-TR")); // where "VIVALDI" and "OPERA" lower-case to a dotless i
			assertThen("Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon", "Label Channel", "VIVALDI"));
			assertThen("Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon", "Label Channel", "OPERA"));
		} finally {
			Locale.setDefault(before);
		}
	}

	@Test
	void whatTheNoteKeepsOfTheSongIsWhatThePlayerSent() {
		Track sent = sent("Nova Lane - Paper Moon", "Label Channel", "firefox");
		Track then = then(sent);
		assertNotNull(then);
		assertEquals(sent.album(), then.album());
		assertEquals(sent.lengthMs(), then.lengthMs());
		assertEquals(sent.artUrl(), then.artUrl());
		assertEquals(sent.player(), then.player());
		assertEquals(sent.uri(), then.uri());
	}

	// ---- The dash ------------------------------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {" - ", " – ", " — ", " | ", "  -  "})
	void anyOfTheSeparatorsSplitsTheTitle(String dash) {
		assertThen("Paper Moon", "Nova Lane", sent("Nova Lane" + dash + "Paper Moon", "Label Channel", "chrome"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"-", "–", "|", " -", "- ", " |", "/", " / ", " : ", " ~ ", "‐"})
	void aDashWithoutSpaceOnBothSidesOrAnotherMarkDoesNotSplit(String dash) {
		String title = "Nova Lane" + dash + "Paper Moon";
		assertThen(title.strip(), "Label Channel", sent(title, "Label Channel", "chrome"));
	}

	@Test
	void onlyTheFirstDashSplits() {
		assertThen("Paper Moon - Glass River | Live", "Nova Lane", sent("Nova Lane - Paper Moon - Glass River | Live", "Label Channel", "chrome"));
	}

	@Test
	void aTitleWithoutADashKeepsTheChannelAsItsArtist() {
		assertThen("Paper Moon", "Label Channel", sent("Paper Moon", "Label Channel", "chrome"));
	}

	// ---- The noise -----------------------------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {"official", "video", "lyric", "lyrics", "audio", "visualiser", "visualizer", "hd", "hq", "4k", "mv", "m/v",
			"clip", "explicit", "Official Video", "OFFICIAL", "Lyrics Video", "Glass River Remix Official", "Official 4K Remaster"})
	void aBracketWithOneOfTheNoiseWordsIsDropped(String word) {
		for (String[] brackets : new String[][] {{"(", ")"}, {"[", "]"}}) {
			String title = "Nova Lane - Paper Moon " + brackets[0] + word + brackets[1];
			assertThen("Paper Moon", "Nova Lane", sent(title, "Label Channel", "firefox"));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"Sped Up", "Live", "Remix", "feat. Glass River", "Videos", "Hdr", "Clipped", "Mvp", "Audiobook", "Lyrical",
			"Officially", "Explicitly", "4Kids", "Karaoke"})
	void aBracketWithoutANoiseWordStays(String text) {
		assertThen("Paper Moon (" + text + ")", "Nova Lane", sent("Nova Lane - Paper Moon (" + text + ")", "Label Channel", "firefox"));
	}

	@Test
	void everyNoiseBracketIsDroppedAndAllTheTitleIsLeftWhenThatIsAll() {
		assertThen("Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon (Official Video) [HD]", "Label Channel", "firefox"));
		assertThen("Paper Moon (Sped Up)", "Nova Lane", sent("Nova Lane (Official) - Paper Moon (Sped Up) [4K]", "Label Channel", "firefox"));
		// nothing is left of the title, so 0.8.0 had no song to name: nothing is noted
		assertNull(then(sent("(Official Video)", "Label Channel", "firefox")));
	}

	@Test
	void aNonBrowserKeepsItsNoise() {
		assertThen("Nova Lane - Paper Moon (Official Video)", "Label Channel", sent("Nova Lane - Paper Moon (Official Video)", "Label Channel", "mpv"));
	}

	// ---- The artist ----------------------------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {"mpv", "firefox"})
	void aChannelsTopicVevoAndOfficialAreDroppedFromTheArtist(String player) {
		assertThen("Paper Moon", "Nova Lane", sent("Paper Moon", "Nova Lane - Topic", player));
		assertThen("Paper Moon", "Nova Lane", sent("Paper Moon", "Nova Lane -Topic", player));
		assertThen("Paper Moon", "Nova Lane", sent("Paper Moon", "Nova Lane-topic", player));
		assertThen("Paper Moon", "NovaLane", sent("Paper Moon", "NovaLaneVEVO", player));
		assertThen("Paper Moon", "Nova Lane", sent("Paper Moon", "Nova Lane Vevo", player));
		assertThen("Paper Moon", "Nova Lane", sent("Paper Moon", "Nova Lane Official", player));
		assertThen("Paper Moon", "Nova Lane", sent("Paper Moon", "Nova Lane OFFICIAL", player));
	}

	@Test
	void theseStayInAnArtistsName() {
		assertThen("Paper Moon", "Nova Lane Officially", sent("Paper Moon", "Nova Lane Officially", "mpv"));
		assertThen("Paper Moon", "Official Nova Lane", sent("Paper Moon", "Official Nova Lane", "mpv"));
		assertThen("Paper Moon", "Vevo Nova", sent("Paper Moon", "Vevo Nova", "mpv"));
		assertThen("Paper Moon", "Topic Lane", sent("Paper Moon", "Topic Lane", "mpv"));
		assertThen("Paper Moon", "NovaOfficial", sent("Paper Moon", "NovaOfficial", "mpv")); // no space: not " Official"
		assertThen("Paper Moon", "Nova Topic Lane", sent("Paper Moon", "Nova Topic Lane", "mpv"));
	}

	// ---- A Topic channel -----------------------------------------------------------------------------------------

	@Test
	void aTopicChannelAlreadyGivesTheRealArtistAndSongSoTheTitleIsNotSplit() {
		assertThen("Nova Lane - Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon", "Nova Lane - Topic", "firefox"));
		assertThen("Nova Lane - Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon", "Nova Lane -Topic", "firefox"));
		assertThen("Nova Lane - Paper Moon", "Nova Lane", sent("Nova Lane - Paper Moon", "Nova Lane  -  topic", "firefox"));
		assertThen("Nova Lane - Paper Moon", "NOVA LANE", sent("Nova Lane - Paper Moon", "NOVA LANE - TOPIC", "firefox"));
	}

	@Test
	void theTopicTestNeedsASpaceBeforeTheDashAndTheWordAtTheEnd() {
		// "Nova Lane-Topic" loses its "-Topic" as an artist, but is no "- Topic" channel (no space before the dash): the title splits
		assertThen("Paper Moon", "Glass River", sent("Glass River - Paper Moon", "Nova Lane-Topic", "firefox"));
		// "Topic" elsewhere in the name is no Topic channel either
		assertThen("Paper Moon", "Glass River", sent("Glass River - Paper Moon", "Topic Nova Lane", "firefox"));
		assertThen("Paper Moon", "Glass River", sent("Glass River - Paper Moon", "Nova - Topic Lane", "firefox"));
	}

	// ---- A version tag after the dash ----------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {"Remastered", "Remaster", "2011 Remaster", "2011 Remastered", "Digital Remaster", "Digital Remastered 2011",
			"2011 Digital Remaster 2012", "Remastered Version", "Remaster 2011", "Mono", "Stereo", "1969 Mono", "Mono Version", "Mono Mix",
			"Stereo Mix", "1969 Stereo Version", "Live", "Live at Wembley", "Live from Moon Hall", "Live in Paris", "Radio Edit",
			"Single Version", "Album Version", "Live Version", "Acoustic Version", "Demo Version", "Demo", "Acoustic", "Instrumental",
			"LIVE", "radio edit", "REMASTERED 2011", "Live at 1969 Moon Hall - Part 2"})
	void aVersionTagAfterTheDashIsNoSongSoTheTitleIsNotSplit(String tag) {
		String title = "Paper Moon - " + tag;
		assertThen(title, "Label Channel", sent(title, "Label Channel", "firefox"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"Remastered Edition", "Live Session", "Live at", "Live on Moon Hall", "Mono Edit", "Stereo Remix", "Radio Edits",
			"Acoustic Guitar", "Demos", "Instrumentals", "Remasters", "Radio", "Single", "Edit", "Version", "Studio Version", "Extended Version",
			"2011", "Remastered 20", "Digital", "Digital Version", "Live Version 2"})
	void aTagLikeEndThatIsNotWhollyOneIsASong(String text) {
		assertThen(text, "Paper Moon", sent("Paper Moon - " + text, "Label Channel", "firefox"));
	}

	@Test
	void theTagIsOnlyLookedForAfterTheDashNotBefore() {
		assertThen("Paper Moon", "Live", sent("Live - Paper Moon", "Label Channel", "firefox"));
		assertThen("Paper Moon", "Nova Lane Remastered", sent("Nova Lane Remastered - Paper Moon", "Label Channel", "firefox"));
	}

	@Test
	void aVersionTagOnANonBrowserIsNeverLookedAt() {
		assertThen("Paper Moon - Live", "Label Channel", sent("Paper Moon - Live", "Label Channel", "mpv"));
	}

	// ---- What is remembered --------------------------------------------------------------------------------------

	@Test
	void aSongOfTheSameNameSinceV080StoresNothing() {
		Track sent = sent("Nova Lane - Paper Moon (Official Video)", "Nova Lane Official", "firefox");
		Track today = new Track("Paper Moon", "Nova Lane", "", 0, "", "firefox");
		assertSame(today, SongNames080.note(sent, today));
		assertNull(SongNames080.named080(today));
		// the same title and another artist, or the same artist and another title, is another name
		Track otherArtist = new Track("Paper Moon", "Nova Lane Band", "", 0, "", "firefox");
		SongNames080.note(sent, otherArtist);
		assertEquals("Paper Moon / Nova Lane", SongNames080.named080(otherArtist).title() + " / " + SongNames080.named080(otherArtist).artist());
		Track otherTitle = new Track("Paper Moon 2", "Nova Lane", "", 0, "", "firefox");
		SongNames080.note(sent, otherTitle);
		assertEquals("Paper Moon", SongNames080.named080(otherTitle).title());
	}

	@Test
	void noSongNowMeansNothingIsNoted() {
		Track sent = sent("Nova Lane - Paper Moon", "Label Channel", "firefox");
		assertSame(Track.NONE, SongNames080.note(sent, Track.NONE));
		assertNull(SongNames080.named080(Track.NONE));
	}

	@Test
	void aSongNamedAlikeButForAKeptBracketStoresNothing() {
		// 0.8.0 dropped "(Instrumental)" whole and named the video as the sung song; today keeps it: its timing may be the sung song's
		for (String kept : new String[] {"Paper Moon (Instrumental)", "Paper Moon [Karaoke Video]", "Paper Moon （Instrumental）",
				"Paper Moon 【Off Vocal】", "Paper Moon 〔Piano〕", "Paper Moon ［Karaoke］",
				"Paper (Instrumental) Moon", "(Instrumental) Paper Moon", "Paper Moon (Sped Up) (Instrumental)", "paper moon (Karaoke)"}) {
			Track today = new Track(kept, "Nova Lane", "", 0, "", "spotify");
			String then = kept.equals("Paper Moon (Sped Up) (Instrumental)") ? "Paper Moon (Sped Up)" : "Paper Moon";
			SongNames080.note(sent(then, "Nova Lane", "spotify"), today);
			assertNull(SongNames080.named080(today), kept + " keeps a bracket 0.8.0 dropped");
		}
	}

	@Test
	void theKeptBracketOfAnotherArtistsSongStoresTheName() {
		// Same title once the bracket is gone, but not the same artist: no recording of this song is in doubt
		Track today = new Track("Paper Moon (Instrumental)", "Glass River", "", 0, "", "spotify");
		SongNames080.note(sent("Paper Moon", "Nova Lane", "spotify"), today);
		Track then = SongNames080.named080(today);
		assertNotNull(then);
		assertEquals("Paper Moon / Nova Lane", then.title() + " / " + then.artist());
		// and the artist is compared in any case
		Track sameArtist = new Track("Paper Moon (Instrumental)", "NOVA LANE", "", 0, "", "spotify");
		SongNames080.note(sent("Paper Moon", "nova lane", "spotify"), sameArtist);
		assertNull(SongNames080.named080(sameArtist));
	}

	@Test
	void aTitleThatOnlyLooksLikeTheKeptBracketCaseStoresTheName() {
		// Taking out one bracket must give 0.8.0's whole title: "(Sped Up)" is not what 0.8.0 dropped here
		Track today = new Track("Paper Moon (Sped Up) (Instrumental)", "Nova Lane", "", 0, "", "spotify");
		SongNames080.note(sent("Paper Moon", "Nova Lane", "spotify"), today);
		assertNotNull(SongNames080.named080(today), "two brackets are two more than 0.8.0 dropped");
		// a bracket of today's that 0.8.0 had too, and nothing else different
		Track bracketTooThen = new Track("Paper Moon (Live)", "Nova Lane", "", 0, "", "spotify");
		SongNames080.note(sent("Paper Moon (Live)", "Nova Lane Official", "spotify"), bracketTooThen);
		assertNull(SongNames080.named080(bracketTooThen), "read the same since 0.8.0");
		// a title that is the bracketed part's neighbour only
		Track unclosed = new Track("Paper Moon (Instrumental", "Nova Lane", "", 0, "", "spotify");
		SongNames080.note(sent("Paper Moon", "Nova Lane", "spotify"), unclosed);
		assertNotNull(SongNames080.named080(unclosed), "no closed bracket is no bracket kept");
	}

	// ---- The title limit -----------------------------------------------------------------------------------------

	@Test
	void aTitleOverTheLimitIsNotRead() {
		String atLimit = "a".repeat(TitleCleaner.MAX_TEXT), over = "a".repeat(TitleCleaner.MAX_TEXT + 1);
		assertThen(atLimit, "Nova Lane", sent(atLimit, "Nova Lane Official", "mpv"));
		Track sent = sent(over, "Nova Lane Official", "mpv");
		Track today = other(sent);
		assertSame(today, SongNames080.note(sent, today));
		assertNull(SongNames080.named080(today));
	}

	@Test
	void theLimitIsOnTheTitleThePlayerSentNotOnTodays() {
		String longToday = "b".repeat(TitleCleaner.MAX_TEXT + 50);
		Track today = new Track(longToday, "Nova Lane", "", 0, "", "mpv");
		SongNames080.note(sent("Paper Moon", "Nova Lane", "mpv"), today);
		assertNotNull(SongNames080.named080(today));
		// an artist over the limit is no reason either
		String longArtist = "c".repeat(TitleCleaner.MAX_TEXT + 50);
		Track todayLong = new Track("Paper Moon", "Nova Lane", "", 0, "", "mpv");
		SongNames080.note(sent("Paper Moon", longArtist, "mpv"), todayLong);
		assertEquals(longArtist, SongNames080.named080(todayLong).artist());
	}

	// ---- The memory ----------------------------------------------------------------------------------------------

	/** The i-th song of a run, today's reading and what 0.8.0 read the song as. */
	private static Track today(String run, int i) {
		return new Track("Song " + run + " " + i, "Today", "", 0, "", "mpv");
	}

	private static void note(String run, int i) {
		SongNames080.note(sent("Song " + run + " " + i + " old", "Old", "mpv"), today(run, i));
	}

	@Test
	void theSixteenSongsReadLastAreKeptAndTheOldestIsDropped() {
		for (int i = 1; i <= 16; i++) {
			note("sixteen", i);
		}
		for (int i = 1; i <= 16; i++) {
			assertNotNull(SongNames080.named080(today("sixteen", i)), "song " + i + " of 16");
		}
		// reading them refreshed them all, in this order: song 1 is now the oldest
		note("sixteen", 17);
		assertNull(SongNames080.named080(today("sixteen", 1)), "the oldest of 17");
		for (int i = 2; i <= 17; i++) {
			assertNotNull(SongNames080.named080(today("sixteen", i)), "song " + i + " of 17");
		}
	}

	@Test
	void aSongReadLatelyIsNotTheOldestAnymore() {
		for (int i = 1; i <= 16; i++) {
			note("lately", i);
		}
		assertNotNull(SongNames080.named080(today("lately", 1))); // played again: no longer the oldest
		note("lately", 17);
		assertNotNull(SongNames080.named080(today("lately", 1)), "song 1 was read again");
		assertNull(SongNames080.named080(today("lately", 2)), "song 2 is the oldest now");
		note("lately", 18);
		assertNull(SongNames080.named080(today("lately", 3)));
		assertNotNull(SongNames080.named080(today("lately", 4)));
	}

	@Test
	void theSameSongNotedAgainIsOneEntryNotTwo() {
		for (int i = 1; i <= 15; i++) {
			note("again", i);
		}
		for (int round = 0; round < 40; round++) {
			note("again", 16);
		}
		for (int i = 1; i <= 16; i++) {
			assertNotNull(SongNames080.named080(today("again", i)), "song " + i);
		}
	}

	@Test
	void songsThatNeedNoNoteNeverPushAnotherOut() {
		for (int i = 1; i <= 16; i++) {
			note("full", i);
		}
		for (int i = 0; i < 30; i++) {
			// the same since 0.8.0
			SongNames080.note(sent("Quiet " + i, "Nova Lane", "mpv"), new Track("Quiet " + i, "Nova Lane", "", 0, "", "mpv"));
			// no song, an over-long title, and a kept bracket
			SongNames080.note(sent("Quiet " + i, "Nova Lane", "mpv"), Track.NONE);
			SongNames080.note(sent("q".repeat(TitleCleaner.MAX_TEXT + 1 + i), "Nova Lane", "mpv"), new Track("Q " + i, "Nova Lane", "", 0, "", "mpv"));
			SongNames080.note(sent("Quiet " + i, "Nova Lane", "mpv"), new Track("Quiet " + i + " (Karaoke)", "Nova Lane", "", 0, "", "mpv"));
		}
		for (int i = 1; i <= 16; i++) {
			assertNotNull(SongNames080.named080(today("full", i)), "song " + i);
		}
	}

	@Test
	void aSongNeverNotedIsNull() {
		assertNull(SongNames080.named080(new Track("Never Noted Song", "Nobody", "", 0, "", "mpv")));
	}
}
