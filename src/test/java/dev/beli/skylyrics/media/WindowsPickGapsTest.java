package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/**
 * Which Windows player is followed, and how its position is counted, on a fake clock and a stand-in helper (pure: nothing
 * here needs Windows).
 */
class WindowsPickGapsTest {
	/** The helper's answer for each ask; the clock is the test's own. */
	private static final class Rig {
		final long[] now = {1_000_000L};
		final List<String> sessions = new ArrayList<>();
		final AtomicInteger asks = new AtomicInteger();
		final AtomicBoolean looking = new AtomicBoolean(true);
		volatile Exception failure;
		final WindowsMediaSource source;

		Rig() {
			source = new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"), 1000, 1000,
					looking::get, () -> now[0] * 1_000_000L, cmd -> {
						asks.incrementAndGet();
						if (failure != null) {
							throw failure;
						}
						return JsonParser.parseString("{\"seq\":1,\"ok\":true,\"sessions\":[" + String.join(",", sessions) + "]}").getAsJsonObject();
					});
			source.wallMillis = () -> now[0];
			source.monoNanos = () -> now[0] * 1_000_000L;
		}

		Rig set(String... json) {
			sessions.clear();
			sessions.addAll(List.of(json));
			return this;
		}

		/** Moves the fake clock on by {@code ms} and asks. */
		Snapshot poll(long ms) throws Exception {
			now[0] += ms;
			return source.poll();
		}

		String title(long ms) throws Exception {
			return poll(ms).track().title();
		}
	}

	private static String session(String id, int index, String title, String status) {
		return session(id, index, title, status, "Made Up Album");
	}

	private static String session(String id, int index, String title, String status, String album) {
		return """
				{"id":"%s","index":%d,"title":"%s","artist":"Made Up Band","album":"%s","status":"%s","positionMs":10000,"startMs":0,"endMs":200000,"updatedMs":0}"""
				.formatted(id, index, title, album, status);
	}

	// ---- who is followed

	@Test
	void aFollowedPlayerThatPausesGivesWayToAnotherThatPlays() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Song A", "Playing"), session("Chrome", 0, "Song B", "Paused"));
		assertEquals("Song A", rig.title(0));
		rig.set(session("Spotify.exe", 0, "Song A", "Paused"), session("Chrome", 0, "Song B", "Playing"));
		assertEquals("Song B", rig.title(500));
	}

	@Test
	void aFollowedPlayerBetweenTwoSongsKeepsItsPlaceForFiveSecondsNotLonger() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Old Song", "Playing"), session("Chrome", 0, "Other Song", "Playing"));
		assertEquals("Old Song", rig.title(0));
		rig.set(session("Spotify.exe", 0, "Old Song", "Changing"), session("Chrome", 0, "Other Song", "Playing"));
		assertEquals("Old Song", rig.title(500), "between songs: still the one followed");
		assertEquals("Old Song", rig.title(4_999), "4.999 s after it began");
		assertEquals("Other Song", rig.title(1), "5 s after it began it is idle, not between two songs");
	}

	@Test
	void eachTimeBetweenSongsStartsItsOwnFiveSeconds() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Old Song", "Playing"), session("Chrome", 0, "Other Song", "Playing"));
		assertEquals("Old Song", rig.title(0));
		rig.set(session("Spotify.exe", 0, "Old Song", "Opened"), session("Chrome", 0, "Other Song", "Playing"));
		assertEquals("Old Song", rig.title(1_000));
		rig.set(session("Spotify.exe", 0, "New Song", "Playing"), session("Chrome", 0, "Other Song", "Playing"));
		assertEquals("New Song", rig.title(2_000));
		// ten seconds on it changes songs again: that is a new wait, not the end of the first one
		rig.set(session("Spotify.exe", 0, "New Song", "Changing"), session("Chrome", 0, "Other Song", "Playing"));
		assertEquals("New Song", rig.title(10_000));
	}

	@Test
	void anAdOfSpotifyNeverBeatsASongThatPlaysElsewhere() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Advertisement", "Playing", ""), session("Chrome", 0, "Real Song", "Playing"));
		assertEquals("Real Song", rig.title(0));
	}

	@Test
	void anAdShowsAsNothingPlayingNotAsAPlayingSongWithNoTitle() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Advertisement", "Playing", ""));
		assertSame(Snapshot.NOTHING, rig.poll(0));
	}

	@Test
	void aClosedTabOfTheFollowedBrowserDoesNotSendTheLyricsToAnotherApp() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Spotify Song", "Paused"), session("Chrome", 0, "Tab Zero", "Paused"),
				session("Chrome", 1, "Tab One", "Playing"));
		assertEquals("Tab One", rig.title(0));
		// tab 0 closes: the playing tab is now number 0 of the browser, and Spotify starts playing too (listed first)
		rig.set(session("Spotify.exe", 0, "Spotify Song", "Playing"), session("Chrome", 0, "Tab One", "Playing"));
		assertEquals("Tab One", rig.title(500));
	}

	@Test
	void twoPlayingTabsOfOneBrowserDoNotTakeTheLyricsFromEachOther() throws Exception {
		Rig rig = new Rig().set(session("Chrome", 0, "Tab Zero", "Paused"), session("Chrome", 1, "Tab One", "Playing"));
		assertEquals("Tab One", rig.title(0));
		rig.set(session("Chrome", 0, "Tab Zero", "Playing"), session("Chrome", 1, "Tab One", "Playing"));
		assertEquals("Tab One", rig.title(500));
	}

	@Test
	void aPlayerThatLeftIsNotRememberedWhenEveryPlayerComesBack() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Spotify Song", "Paused"));
		assertEquals("Spotify Song", rig.title(0));
		rig.set();
		assertTrue(rig.poll(500).track().isNone());
		rig.set(session("Chrome", 0, "Chrome Song", "Paused"), session("Spotify.exe", 0, "Spotify Song", "Paused"));
		assertEquals("Chrome Song", rig.title(500), "nothing was followed any more: the first listed");
	}

	@Test
	void theSpeedOfThePlayerReachesTheSongClock() throws Exception {
		Rig rig = new Rig().set("""
				{"id":"Spotify.exe","index":0,"title":"Podcast","artist":"Made Up Band","album":"Made Up Show","status":"Playing","rate":1.5,"positionMs":10000,"startMs":0,"endMs":200000,"updatedMs":0}""");
		assertEquals(1.5, rig.poll(0).rate());
	}

	@Test
	void twoTabsOfOneBrowserKeepTheirOwnClocks() throws Exception {
		// the tab that plays says where it is but never when it said so; the other tab, listed after it, is a different song
		Rig rig = new Rig().set(session("Chrome", 0, "Tab One", "Playing"), session("Chrome", 1, "Tab Zero", "Paused"));
		assertEquals(10_000, rig.poll(0).positionMs());
		assertEquals(12_000, rig.poll(2_000).positionMs(), "counted on from when it was first seen, not stuck where it said it was");
	}

	// ---- how often the helper is asked while nobody looks, and what a failed ask leaves behind

	@Test
	void aPauseThatWasJustWrittenIsNotCheckedAgainSoSoonWhileNobodyLooks() throws Exception {
		Rig rig = new Rig();
		rig.looking.set(false);
		// a paused report written a moment before it is first seen: nothing plays, so there is nothing to check again soon
		rig.set("""
				{"id":"Spotify.exe","index":0,"title":"Song","artist":"Made Up Band","album":"A","status":"Paused","positionMs":10000,"startMs":0,"endMs":200000,"updatedMs":%d}"""
				.formatted(rig.now[0] - 200));
		rig.poll(0);
		assertEquals(1, rig.asks.get());
		rig.poll(2_000);
		assertEquals(1, rig.asks.get(), "the answer is still reused");
	}

	@Test
	void aFailedAskLeavesNoOldAnswerToBeReusedWhileNobodyLooks() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "First Song", "Playing"));
		assertEquals("First Song", rig.title(0));
		rig.failure = new IOException("helper stopped");
		assertThrows(IOException.class, () -> rig.poll(1_000));
		rig.failure = null;
		rig.looking.set(false);
		rig.set(session("Spotify.exe", 0, "Second Song", "Playing"));
		assertEquals("Second Song", rig.title(1_000), "asked again, not answered from before the failure");
	}

	@Test
	void aHelperStartedAgainHoldsTheSongAfterEveryEarlierRunOfFailuresEnded() throws Exception {
		Rig rig = new Rig().set(session("Spotify.exe", 0, "Held Song", "Playing"));
		assertEquals("Held Song", rig.title(0));
		for (int run = 0; run < 2; run++) {
			rig.failure = new IOException("helper stopped");
			for (int i = 0; i < 2; i++) {
				assertThrows(IOException.class, () -> rig.poll(500));
			}
			rig.failure = null;
			assertEquals("Held Song", rig.title(500));
		}
		// four failed asks in all, never more than two in a row: the helper starting again still keeps the song
		rig.failure = SpotifyWebSource.notSetUp("");
		assertEquals("Held Song", rig.title(500));
		assertNotNull(rig.source.failing());
	}

	// ---- counting the position of a player that writes it now and then

	private static WindowsMediaSource.Seen seen(boolean playing, long reportedMs, long polledMs, long countFromMs) {
		return new WindowsMediaSource.Seen("Song", 200_000, playing, reportedMs, polledMs, countFromMs, 0, reportedMs, false, false, 200_000,
				WindowsMediaSource.NO_TIME);
	}

	@Test
	void aResumeWrittenBeforeThePauseWasSeenCountsFromNowNotFromThePause() {
		// a report no newer than the poll that saw it paused counts from now (12 s), however old (5 s) or just as old (10 s) it is
		assertEquals(12_000, WindowsMediaSource.countFrom(true, 30_000, 5_000, 12_000, seen(false, 30_000, 10_000, 5_000)));
		assertEquals(12_000, WindowsMediaSource.countFrom(true, 30_000, 10_000, 12_000, seen(false, 30_000, 10_000, 5_000)));
		assertEquals(11_000, WindowsMediaSource.countFrom(true, 30_000, 11_000, 12_000, seen(false, 30_000, 10_000, 5_000)));
	}

	@Test
	void aNewerUpdateOfTheSamePositionStartsTheCountOver() {
		WindowsMediaSource.Seen before = seen(true, 30_000, 10_000, 9_000);
		assertEquals(11_000, WindowsMediaSource.countFrom(true, 30_000, 11_000, 12_000, before));
		assertEquals(9_000, WindowsMediaSource.countFrom(true, 30_000, 9_000, 12_000, before), "the very same report goes on counting");
		assertEquals(9_000, WindowsMediaSource.countFrom(true, 30_000, 8_000, 12_000, before));
	}

	@Test
	void anUpdateTimeInTheFutureNeverMovesThePositionBack() {
		assertEquals(5_000, WindowsMediaSource.position(5_000, 12_000, true, 0, 10_000));
	}

	// ---- timelines and names, as the helper reports them

	private static JsonObject reply(String title, String status, long positionMs, long endMs, long updatedMs) {
		return JsonParser.parseString("""
				{"seq":1,"ok":true,"sessions":[{"id":"Spotify.exe","title":"%s","artist":"Made Up Band","album":"Made Up Album","status":"%s","positionMs":%d,"startMs":0,"endMs":%d,"updatedMs":%d}]}"""
				.formatted(title, status, positionMs, endMs, updatedMs)).getAsJsonObject();
	}

	/** Polls through sessions() the way poll() does (wall and steady clock the same); returns {length, position} of each. */
	private static long[][] read(Object... pollsAndTimes) {
		java.util.Map<String, WindowsMediaSource.Seen> seen = new java.util.HashMap<>();
		long[][] out = new long[pollsAndTimes.length / 2][];
		for (int i = 0; i < out.length; i++) {
			java.util.Map<String, WindowsMediaSource.Seen> next = new java.util.HashMap<>();
			var s = WindowsMediaSource.sessions((JsonObject) pollsAndTimes[2 * i], (Long) pollsAndTimes[2 * i + 1], seen, next).getFirst();
			out[i] = new long[] {s.track().lengthMs(), s.positionMs()};
			seen = next;
		}
		return out;
	}

	@Test
	void aLengthSeenLongBeforeTheNewTitleIsTheLastSongsOwn() {
		long[][] r = read(
				reply("First", "Playing", 60_000, 200_000, 5_000), 10_000L,
				reply("First", "Playing", 0, 180_000, 10_400), 10_500L, // another length: the title may follow in a moment
				reply("First", "Playing", 0, 180_000, 10_400), 20_000L,
				reply("First", "Playing", 0, 180_000, 10_400), 30_000L,
				reply("Second", "Playing", 0, 180_000, 10_400), 40_000L); // 30 s on: not written for this title
		assertEquals(0, r[4][0], "the new song is given no length from it");
	}

	@Test
	void aNewSongOnThePlayerThatWasPausedCountsFromItsOwnReport() {
		long[][] r = read(
				reply("First", "Paused", 30_000, 200_000, 5_000), 10_000L,
				reply("Second", "Playing", 0, 180_000, 9_000), 12_000L); // written before the last poll, 3 s ago
		assertEquals(3_000, r[1][1]);
	}

	@Test
	void aNewTitleOnTheLastSongsTimelineCountsOnFromTheTopForTheWholeSong() {
		long[][] r = read(
				reply("First", "Playing", 190_000, 200_000, 5_000), 10_000L,
				reply("Second", "Playing", 190_000, 200_000, 5_000), 10_500L,
				reply("Second", "Playing", 190_000, 200_000, 5_000), 11_000L,
				reply("Second", "Playing", 190_000, 200_000, 5_000), 20_000L);
		assertEquals(9_500, r[3][1], "counted on from the top, not sent back to it every few seconds");
	}

	@Test
	void aReportExactlyOneSecondOldIsNoLongerJustWritten() {
		long wall = 100_000;
		for (long age : new long[] {999, 1000}) {
			java.util.Map<String, WindowsMediaSource.Seen> after = new java.util.HashMap<>();
			WindowsMediaSource.sessions(reply("Song", "Playing", 5_000, 200_000, wall - age), wall, java.util.Map.of(), after);
			assertEquals(age < 1000, after.get("Spotify.exe#0").justWritten(), "age " + age);
		}
	}

	@Test
	void aSongNamedAfterItsFileKeepsTheArtistTheTagsGave() {
		Track named = new Track("Some Band - Some Song.mp3", "Tagged Artist", "", 0, "", "vlc");
		Track shown = WindowsMediaSource.fromFileName(named);
		assertEquals("Tagged Artist", shown.artist());
		assertEquals("Some Band - Some Song", shown.title());
	}

	/** The other dashes the title cleaner splits at (hyphen U+2010, minus sign, full-width hyphen…) split a file name too. */
	@Test
	void aSongNamedAfterItsFileSplitsAtEveryDashTheTitleCleanerKnows() {
		for (String dash : new String[] {"\u2010", "\u2012", "\u2015", "\u2212", "\uFF0D"}) {
			Track shown = WindowsMediaSource.fromFileName(new Track("Some Band " + dash + " Some Song.mp3", "", "", 0, "", "vlc"));
			assertEquals("Some Song", shown.title(), "dash U+" + Integer.toHexString(dash.charAt(0)));
			assertEquals("Some Band", shown.artist(), "dash U+" + Integer.toHexString(dash.charAt(0)));
		}
	}

	@Test
	void packagedAppIdsNameTheirPlayers() {
		assertEquals("spotify", WindowsMediaSource.playerKey("SpotifyAB.SpotifyMusic_zpdnekdrzrea0"));
		assertEquals("edge", WindowsMediaSource.playerKey("Microsoft.MicrosoftEdge_8wekyb3d8bbwe!MicrosoftEdge"));
		assertEquals("edge", WindowsMediaSource.playerKey("MSEdge"));
	}
}
