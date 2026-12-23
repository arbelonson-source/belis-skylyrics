package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongFunction;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import dev.beli.skylyrics.SameOnEveryVersion;

/**
 * The Windows reader when things come in an awkward order: a helper started again mid-song, a control pressed while the
 * first start is slow, a new song's timeline before its title, a pause written before its Paused.
 */
@SameOnEveryVersion
class WindowsMediaEdgeCasesTest {
	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

	@TempDir
	Path dir;

	private static JsonObject reply(String title, String status, long positionMs, long endMs, long updatedMs) {
		return JsonParser.parseString("""
				{"seq":1,"ok":true,"sessions":[{"id":"Spotify.exe","title":"%s","artist":"Made Up Band","status":"%s","positionMs":%d,"startMs":0,"endMs":%d,"updatedMs":%d}]}"""
				.formatted(title, status, positionMs, endMs, updatedMs)).getAsJsonObject();
	}

	/** Runs polls through sessions() the way poll() does; returns {length, position} of each. */
	private static long[][] read(Object... pollsAndTimes) {
		Map<String, WindowsMediaSource.Seen> seen = new HashMap<>();
		long[][] out = new long[pollsAndTimes.length / 2][];
		for (int i = 0; i < out.length; i++) {
			Map<String, WindowsMediaSource.Seen> next = new HashMap<>();
			var s = WindowsMediaSource.sessions((JsonObject) pollsAndTimes[2 * i], (Long) pollsAndTimes[2 * i + 1], seen, next).getFirst();
			out[i] = new long[] {s.track().lengthMs(), s.positionMs()};
			seen = next;
		}
		return out;
	}

	/**
	 * The player writes the new song's timeline a moment BEFORE Windows passes on its title. The new title then comes on a
	 * timeline that did not move since the last poll; it is the new song's own, not the last song's.
	 */
	@Test
	void aTimelineThatCameBeforeItsTitleIsTheNewSongs() {
		long[][] r = read(
				reply("First", "Playing", 60_000, 200_000, 5_000), 10_000L,
				reply("First", "Playing", 0, 180_000, 10_400), 10_500L, // the new song's timeline, the last title
				reply("Second", "Playing", 0, 180_000, 10_400), 11_000L, // then its title
				reply("Second", "Playing", 0, 180_000, 10_400), 60_000L); // no new timeline until a pause or seek
		assertEquals(180_000, r[2][0], "the second song is given its own length");
		assertEquals(180_000, r[3][0], "and keeps it");
	}

	/** The new song's timeline two polls (about a second while the song is shown) before its title: still its own. */
	@Test
	void aTimelineTwoPollsBeforeItsTitleIsStillTheNewSongs() {
		long[][] r = read(
				reply("First", "Playing", 60_000, 200_000, 5_000), 10_000L,
				reply("First", "Playing", 0, 180_000, 10_400), 10_500L, // the new song's timeline, the last title
				reply("First", "Playing", 0, 180_000, 10_400), 11_000L, // still the last title
				reply("Second", "Playing", 0, 180_000, 10_400), 11_500L, // then its title
				reply("Second", "Playing", 0, 180_000, 10_400), 60_000L);
		assertEquals(180_000, r[3][0], "the second song is given its own length");
		assertEquals(180_000, r[4][0], "and keeps it");
	}

	/**
	 * The last song's timeline is written again (a seek, a pause/resume, or a player that writes it while playing) in the poll
	 * just before Windows passes on the next title, and the title then comes on that timeline. It is still the last song's:
	 * the new song gets no length from it, not the last song's length.
	 */
	@Test
	void theLastSongsOwnFreshTimelineIsNotTheNewSongs() {
		long[][] r = read(
				reply("First", "Playing", 60_000, 200_000, 5_000), 10_000L,
				reply("First", "Playing", 65_400, 200_000, 10_400), 10_500L, // the first song's timeline, written again
				reply("Second", "Playing", 65_400, 200_000, 10_400), 11_000L, // the new title on it
				reply("Second", "Playing", 300, 180_000, 11_200), 11_500L); // its own
		assertEquals(0, r[2][0], "the second song is given the first song's length");
		assertEquals(180_000, r[3][0]);
	}

	/**
	 * The new title on the last song's timeline: the position on that timeline is the last song's too. The new song starts
	 * from the top when its title comes, and counts on from there until the player writes its own timeline. Given the last
	 * song's position, it showed one of its late lines for a moment and then jumped back to the start.
	 */
	@Test
	void aNewTitleOnTheLastSongsTimelineStartsFromTheTop() {
		long[][] r = read(
				reply("First", "Playing", 190_000, 200_000, 5_000), 10_000L,
				reply("Second", "Playing", 190_000, 200_000, 5_000), 10_500L, // the new title on the last song's timeline
				reply("Second", "Playing", 190_000, 200_000, 5_000), 11_000L, // still
				reply("Second", "Playing", 300, 180_000, 11_200), 11_500L); // its own
		assertEquals(195_000, r[0][1]);
		assertEquals(0, r[1][1], "the second song has just begun, not 195.5 s in");
		assertEquals(500, r[2][1], "and counts on from there");
		assertEquals(600, r[3][1], "then goes by its own timeline");
	}

	/** The same while paused (a song skipped to while paused): it stands at the top, not where the last song stopped. */
	@Test
	void aNewTitleOnTheLastSongsTimelineWhilePausedStandsAtTheTop() {
		long[][] r = read(
				reply("First", "Paused", 120_000, 200_000, 5_000), 10_000L,
				reply("Second", "Paused", 120_000, 200_000, 5_000), 10_500L,
				reply("Second", "Paused", 120_000, 200_000, 5_000), 11_000L);
		assertEquals(120_000, r[0][1]);
		assertEquals(0, r[1][1]);
		assertEquals(0, r[2][1]);
	}

	/**
	 * Paused a moment after its title came on the last song's timeline, written just before: it stands where its own count
	 * got to. That fresh report is where the last song was, not where this one paused.
	 */
	@Test
	void aNewTitleOnTheLastSongsFreshTimelinePausesWhereItsCountGotTo() {
		long[][] r = read(
				reply("First", "Playing", 65_400, 200_000, 10_400), 10_500L, // the first song's timeline, written just now
				reply("Second", "Playing", 65_400, 200_000, 10_400), 11_000L, // the new title on it
				reply("Second", "Paused", 65_400, 200_000, 10_400), 11_500L); // paused, nothing written
		assertEquals(0, r[1][1]);
		assertEquals(500, r[2][1]);
	}

	/**
	 * The next song's timeline comes before its title, but the two songs are just as long: nothing tells that timeline from
	 * the last song's own, so the new song goes without a length until the player writes its timeline again (a wrong length
	 * would look the lyrics up wrong for good; a missing one is filled in later).
	 */
	@Test
	void aTimelineBeforeItsTitleAsLongAsTheLastSongGivesNoLength() {
		long[][] r = read(
				reply("First", "Playing", 60_000, 200_000, 5_000), 10_000L,
				reply("First", "Playing", 0, 200_000, 10_400), 10_500L, // the new song's timeline, or the first song's sought back
				reply("Second", "Playing", 0, 200_000, 10_400), 11_000L,
				reply("Second", "Playing", 5_000, 200_000, 16_000), 16_500L); // written again (a seek)
		assertEquals(0, r[2][0]);
		assertEquals(600, r[2][1], "a count only a moment along may be this song's own: it is kept");
		assertEquals(200_000, r[3][0], "its own, once the player writes it again");
	}

	/**
	 * A song that first came with no length, which the player then gives (as browsers do): that is its own, so a next title
	 * on that timeline gets no length from it.
	 */
	@Test
	void aLengthGivenLateIsTheSongsOwn() {
		long[][] r = read(
				reply("First", "Playing", 0, 0, 5_000), 10_000L,
				reply("First", "Playing", 5_000, 200_000, 10_000), 10_500L, // its length comes
				reply("Second", "Playing", 5_000, 200_000, 10_000), 11_000L);
		assertEquals(200_000, r[1][0]);
		assertEquals(0, r[2][0], "the next song is not given the first one's late length");
	}

	/**
	 * A song whose length changes a while into it (an ad before a video in a browser, or a player that makes its estimate
	 * better), after which the player writes nothing until the next title comes on that timeline. The changed length is the
	 * last song's own, not the next one's: a timeline comes a moment before its title, not minutes.
	 */
	@Test
	void aLengthThatChangedLongBeforeTheNextTitleIsNotTheNextSongs() {
		long[][] r = read(
				reply("First", "Playing", 0, 15_000, 5_000), 5_000L, // an ad's length under the video's title
				reply("First", "Playing", 0, 200_000, 20_000), 20_000L, // the video's own
				reply("First", "Playing", 0, 200_000, 20_000), 200_000L, // nothing written since
				reply("Second", "Playing", 0, 200_000, 20_000), 220_500L); // the next title on that timeline
		assertEquals(200_000, r[2][0]);
		assertEquals(0, r[3][0], "the next song is given the last one's length");
	}

	/** While nobody looks the title can come at the next ask, 15 s after the timeline it was written for: still its own. */
	@Test
	void aTimelineBeforeItsTitleIsTheNewSongsAlsoWhileNobodyLooks() {
		long[][] r = read(
				reply("First", "Playing", 60_000, 200_000, 5_000), 10_000L,
				reply("First", "Playing", 0, 180_000, 10_400), 10_500L, // the new song's timeline, the last title
				reply("Second", "Playing", 0, 180_000, 10_400), 25_500L); // its title, at the next ask
		assertEquals(180_000, r[2][0]);
	}

	/**
	 * A player that writes where it paused a moment BEFORE Windows passes on its Paused: the Paused poll then carries the
	 * same report as the poll before, and is believed rather than counted on from.
	 */
	@Test
	void aPauseWrittenJustBeforeItsStatusIsBelieved() {
		long[][] r = read(
				reply("Song", "Playing", 0, 200_000, 10_000), 10_000L,
				reply("Song", "Playing", 0, 200_000, 10_000), 40_000L,
				reply("Song", "Playing", 30_200, 200_000, 40_200), 40_500L, // where it paused, still "Playing"
				reply("Song", "Paused", 30_200, 200_000, 40_200), 41_000L, // then Paused
				reply("Song", "Paused", 30_200, 200_000, 40_200), 45_000L,
				reply("Song", "Playing", 30_200, 200_000, 40_200), 50_000L, // played again, nothing new written
				reply("Song", "Playing", 30_200, 200_000, 40_200), 51_000L);
		assertEquals(30_200, r[3][1], "paused where the player says");
		assertEquals(30_200, r[4][1]);
		assertEquals(30_200, r[5][1], "played again from there");
		assertEquals(31_200, r[6][1]);
	}

	/**
	 * Polls a stand-in player through poll() while nobody looks, every 500 ms on a fake clock as the tracker does, from
	 * {@code fromMs} to {@code toMs}; each ask gets what the player says at that moment. Returns the position at each poll.
	 */
	private static Map<Long, Long> whileNobodyLooks(LongFunction<JsonObject> player, long fromMs, long toMs, AtomicInteger asks)
			throws Exception {
		long[] now = {fromMs};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"),
				1000, 1000, () -> false, () -> now[0] * 1_000_000L, cmd -> {
					asks.incrementAndGet();
					return player.apply(now[0]);
				});
		source.wallMillis = () -> now[0];
		source.monoNanos = () -> now[0] * 1_000_000L;
		Map<Long, Long> positions = new HashMap<>();
		for (; now[0] <= toMs; now[0] += 500) {
			positions.put(now[0], source.poll().positionMs());
		}
		return positions;
	}

	/**
	 * The same while nobody looks (the helper asked every 15 s): the player writes where it paused while it still says
	 * Playing, an ask sees that just after, and the player says Paused a moment later. That is where it paused.
	 */
	@Test
	void aPauseWrittenJustBeforeItsStatusIsBelievedWhileNobodyLooks() throws Exception {
		// The song began at 10 s; at 40.7 s the player writes 30.7 s, where it pauses, and says Paused at 41.3 s
		Map<Long, Long> at = whileNobodyLooks(t -> t < 40_700 ? reply("Song", "Playing", 0, 200_000, 10_000)
				: reply("Song", t < 41_300 ? "Playing" : "Paused", 30_700, 200_000, 40_700), 10_000, 60_000, new AtomicInteger());
		assertEquals(30_700L, (long) at.get(45_000L), "paused where the player says");
		assertEquals(30_700L, (long) at.get(60_000L), "and stays there");
	}

	/**
	 * A player that keeps the timeline it wrote when the song began (the kind the pause fix is for), first seen just after
	 * the song began while nobody looks, and paused 10 s in without writing anything. The song start is no pause spot: the
	 * lyrics must not go back to the start of the song.
	 */
	@Test
	void aSongStartSeenJustAfterItWasWrittenIsNoPauseSpotWhileNobodyLooks() throws Exception {
		// The song began at 10 s and is paused at 20 s; the player wrote its timeline at 10 s and nothing since
		Map<Long, Long> at = whileNobodyLooks(t -> reply("Song", t < 20_000 ? "Playing" : "Paused", 0, 200_000, 10_000),
				10_300, 40_300, new AtomicInteger());
		assertTrue(at.get(30_300L) > 0, "paused back at the start of the song: " + at.get(30_300L));
		// Where the count got to by the first ask that saw the pause: nobody looked, so the reader could not know sooner
		assertEquals(16_300L, (long) at.get(30_300L));
		assertEquals(16_300L, (long) at.get(40_300L));
	}

	/**
	 * A player that writes its timeline every second while it plays: every ask sees a report just written. While nobody looks
	 * the helper is still asked about every 15 s (at most twice), not every second.
	 */
	@Test
	void aPlayerThatWritesAllTheTimeIsNotAskedEverySecondWhileNobodyLooks() throws Exception {
		AtomicInteger asks = new AtomicInteger();
		whileNobodyLooks(t -> reply("Song", "Playing", t / 1000 * 1000 - 10_000, 200_000, t / 1000 * 1000), 10_000, 69_500, asks);
		assertTrue(asks.get() <= 8, "asked " + asks.get() + " times in a minute");
	}

	/**
	 * A player that keeps the timeline it wrote when the song began, first seen long after that (the game started mid-song),
	 * and paused right away: that report is not where it paused, so the pause is where the count got to.
	 */
	@Test
	void anOldReportSeenForTheFirstTimeIsNoPauseSpot() {
		long[][] r = read(
				reply("Song", "Playing", 0, 200_000, 10_000), 70_000L, // the song began at 10 s
				reply("Song", "Paused", 0, 200_000, 10_000), 70_500L);
		assertEquals(60_000, r[0][1]);
		assertEquals(60_500, r[1][1], "paused where the count got to, not back at the start");
	}

	/** A stand-in for the helper: each poll takes the next answer (the last one repeats), or throws the next failure. */
	private static WindowsMediaSource source(Deque<Object> answers) {
		return source(answers, new AtomicInteger());
	}

	/** As above, counting the asks. */
	private static WindowsMediaSource source(Deque<Object> answers, AtomicInteger asks) {
		return new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"),
				1000, 1000, () -> true, System::nanoTime, cmd -> {
					asks.incrementAndGet();
					Object next = answers.size() > 1 ? answers.poll() : answers.peek();
					if (next instanceof Error e) {
						throw e;
					}
					if (next instanceof Exception e) {
						throw e;
					}
					return (JsonObject) next;
				});
	}

	/** Runs {@code polls} tracker polls one after another; once the last has asked, all before it are over. */
	private static void runPolls(MediaTracker tracker, AtomicInteger asks, int polls) throws Exception {
		try {
			for (int i = 0; i < polls; i++) {
				tracker.refresh();
			}
			long until = System.nanoTime() + 30_000_000_000L;
			while (asks.get() < polls) {
				assertTrue(System.nanoTime() < until, "timed out");
				Thread.sleep(5);
			}
		} finally {
			tracker.shutdown();
		}
	}

	private static final JsonObject SONG = reply("Made Up Song", "Playing", 1_000, 200_000, 0);
	private static final JsonObject NOTHING = JsonParser.parseString("{\"seq\":1,\"ok\":true,\"sessions\":[]}").getAsJsonObject();

	private static IOException late() {
		return new IOException("Windows didn't say what's playing in time");
	}

	private static SpotifyWebSource.NotSetUp starting() {
		return new SpotifyWebSource.NotSetUp("Starting Windows PowerShell…");
	}

	/**
	 * While a helper that got stuck mid-song starts again, polls answer with the song it read last (the tracker has kept it
	 * through the polls that failed until then), and say the reader is starting. Once the new one answers, that is all.
	 */
	@Test
	void aRestartAfterTheSongWasKeptAnswersWithTheSong() throws Exception {
		WindowsMediaSource windows = source(new ArrayDeque<>(List.of(SONG, late(), late(), late(), starting(), starting(), SONG)));
		assertEquals("Made Up Song", windows.poll().track().title());
		assertNull(windows.failing());
		for (int i = 0; i < 3; i++) {
			assertThrows(IOException.class, windows::poll);
		}
		for (int i = 0; i < 2; i++) {
			assertEquals("Made Up Song", windows.poll().track().title(), "the song read last, while the helper starts again");
			assertTrue(MediaTracker.setupPending(windows.failing()), "the reader is starting: no error toast for it");
			assertEquals("Starting Windows PowerShell…", windows.failing().getMessage());
		}
		assertEquals("Made Up Song", windows.poll().track().title());
		assertNull(windows.failing(), "the new helper answered");
	}

	/**
	 * After more failed polls than the tracker keeps a song through, it has let the song go: a start after that (once the
	 * reader's wait after a failed start is over, say) does not bring the song back meanwhile.
	 */
	@Test
	void aRestartAfterTheTrackerLetTheSongGoDoesNotBringItBack() throws Exception {
		WindowsMediaSource windows = source(new ArrayDeque<>(List.of(SONG, late(), late(), late(), late(), starting())));
		windows.poll();
		for (int i = 0; i < WindowsMediaSource.SONG_HELD_POLLS + 1; i++) {
			assertThrows(IOException.class, windows::poll);
		}
		assertInstanceOf(SpotifyWebSource.NotSetUp.class, assertThrows(IOException.class, windows::poll));
		assertInstanceOf(SpotifyWebSource.NotSetUp.class, assertThrows(IOException.class, windows::poll));
	}

	/**
	 * A helper stuck mid-song (3 polls unanswered), then the restart can't get a thread ("unable to create native thread").
	 * The tracker counts that poll as failed too and lets the song go; so must the reader, or the next poll, still only
	 * starting, brings the song back from the last reading: dropped and announced again (title flash, lyrics loaded again)
	 * before the new helper has answered at all.
	 */
	@Test
	void aSongTheTrackerLetGoIsNotBroughtBackAfterAPollThatFailedWithAnError() throws Exception {
		Deque<Object> answers = new ConcurrentLinkedDeque<>(List.of(SONG, late(), late(), late(),
				new OutOfMemoryError("unable to create native thread"), starting(), starting()));
		AtomicInteger asks = new AtomicInteger();
		MediaTracker tracker = new MediaTracker(source(answers, asks), () -> false);
		List<String> changes = new CopyOnWriteArrayList<>();
		tracker.onTrackChange(t -> changes.add(t.isNone() ? "(nothing)" : t.title()));
		runPolls(tracker, asks, 8);
		assertEquals(List.of("Made Up Song", "(nothing)"), changes, "the song let go came back while the reader was only starting");
	}

	/** A last reading of nothing (the player gone between songs) is what a restart answers with, never the song before it. */
	@Test
	void aRestartAfterNothingWasReadAnswersWithNothing() throws Exception {
		WindowsMediaSource windows = source(new ArrayDeque<>(List.of(SONG, NOTHING, late(), late(), starting())));
		assertEquals("Made Up Song", windows.poll().track().title());
		assertTrue(windows.poll().track().isNone());
		for (int i = 0; i < 2; i++) {
			assertThrows(IOException.class, windows::poll);
		}
		assertTrue(windows.poll().track().isNone(), "the restart does not bring back the song before the nothing");
	}

	/**
	 * Through the tracker: a restart held mid-song whose start then fails at its time limit. The song is kept through the
	 * start, let go after the failed polls that follow, and a later start does not bring it back.
	 */
	@Test
	void aRestartThatFailsAtItsLimitLetsTheSongGoForGood() throws Exception {
		IOException tooLong = new IOException("The Windows music reader took too long to start. Reopen the game and give it a moment.");
		Deque<Object> answers = new ConcurrentLinkedDeque<>(List.of(SONG, late(), late(), late(), starting(), starting(), tooLong,
				tooLong, tooLong, tooLong, starting(), starting()));
		AtomicInteger asks = new AtomicInteger();
		MediaTracker tracker = new MediaTracker(source(answers, asks), () -> false);
		List<String> changes = new CopyOnWriteArrayList<>();
		tracker.onTrackChange(t -> changes.add(t.isNone() ? "(nothing)" : t.title()));
		runPolls(tracker, asks, 13);
		assertEquals(List.of("Made Up Song", "(nothing)"), changes);
	}

	/** After the demo song or Spotify Web (which stop the reader), a start brings back no song from before. */
	@Test
	void aStartAfterTheReaderWasStoppedBringsBackNoSong() throws Exception {
		WindowsMediaSource windows = source(new ArrayDeque<>(List.of(SONG, starting())));
		windows.poll();
		windows.standBy();
		assertInstanceOf(SpotifyWebSource.NotSetUp.class, assertThrows(IOException.class, windows::poll));
		assertNull(windows.failing());
	}

	/** The reader keeps the song through a restart only as long as the tracker would keep it through failed polls. */
	@Test
	void aSongIsKeptThroughARestartAsLongAsTheTrackerKeepsIt() throws Exception {
		var held = MediaTracker.class.getDeclaredField("EMPTY_POLLS_HELD");
		held.setAccessible(true);
		assertEquals(held.getInt(null), WindowsMediaSource.SONG_HELD_POLLS);
	}

	/**
	 * A helper that got stuck mid-song (3 questions unanswered) is started again, and that start is slow. The song must not
	 * be dropped meanwhile, and then announced again (title flash, lyrics loaded again) once the new helper answers.
	 */
	@Test
	@Timeout(90)
	void aSlowRestartMidSongKeepsTheSong() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		Path hang = dir.resolve("hang"), go = dir.resolve("go"), starts = dir.resolve("starts");
		String song = "{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Made Up Song\",\"artist\":\"Made Up Band\","
				+ "\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":200000,\"updatedMs\":0}]}\\n";
		String script = "echo x >> '" + starts + "'; c=$(wc -l < '" + starts + "' | tr -d ' '); "
				+ "if [ \"$c\" -gt 1 ]; then while [ ! -e '" + go + "' ]; do sleep 0.05; done; fi; "
				+ "printf '{\"ready\":true}\\n'; "
				+ "while read n cmd rest; do "
				+ "if [ -e '" + hang + "' ] && [ ! -e '" + go + "' ]; then continue; fi; "
				+ "case \"$cmd\" in poll) printf '" + song + "' \"$n\";; *) printf '{\"seq\":%s,\"ok\":true}\\n' \"$n\";; esac; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (s, c) -> List.of("/bin/sh", "-c", script), 20_000, 300);
		source.startWaitMs = 200; // the game's 2 s, against a start that takes longer
		MediaTracker tracker = new MediaTracker(source, () -> false);
		List<String> changes = new CopyOnWriteArrayList<>();
		tracker.onTrackChange(t -> changes.add(t.isNone() ? "(nothing)" : t.title()));
		List<String> errors = new CopyOnWriteArrayList<>();
		try {
			tracker.start(50);
			waitUntil(() -> "Made Up Song".equals(tracker.track().title()), "the song never showed");
			Files.createFile(hang);
			waitUntil(() -> Files.exists(starts) && Files.readAllLines(starts).size() >= 2, "the helper was never started again");
			long until = System.nanoTime() + 1_500_000_000L;
			while (System.nanoTime() < until) {
				String e = tracker.error();
				if (!e.isEmpty() && !errors.contains(e)) {
					errors.add(e);
				}
				Thread.sleep(20);
			}
			Files.createFile(go);
			waitUntil(() -> tracker.connected() && "Made Up Song".equals(tracker.track().title()), "the song never came back");
			Thread.sleep(300);
		} finally {
			stopAndWait(tracker, source);
		}
		assertEquals(List.of("Made Up Song"), changes, "track changes while the helper started again; status lines seen: " + errors);
		assertTrue(errors.contains("Starting Windows PowerShell…"), "the Status line said the reader is starting: " + errors);
	}

	/**
	 * Stops the tracker and waits until nothing it started can write into the test's folder any more: its poll thread (a poll
	 * cut short by the shutdown can still start a helper, which writes the script, the covers and the log), the helper
	 * itself and the threads that start and read it. Without this JUnit can find a file appearing while it deletes the folder.
	 */
	private static void stopAndWait(MediaTracker tracker, WindowsMediaSource source) throws Exception {
		tracker.shutdown();
		var executor = MediaTracker.class.getDeclaredField("executor");
		executor.setAccessible(true);
		var pool = (java.util.concurrent.ExecutorService) executor.get(tracker);
		assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS), "the tracker's poll thread did not end");
		source.close(); // a poll that was already running when the tracker stopped may have started a helper after the first close
		long until = System.nanoTime() + 10_000_000_000L;
		while (System.nanoTime() < until && helperThreads() > 0) {
			Thread.sleep(10);
		}
		assertEquals(0, helperThreads(), "the helper's start or reader threads did not end");
	}

	private static long helperThreads() {
		return Thread.getAllStackTraces().keySet().stream()
				.filter(t -> t.isAlive() && t.getName().startsWith("SkyLyrics Windows media")).count();
	}

	/**
	 * Through the tracker: play/pause and next pressed while the first start is slow wait behind the poll. That poll gives up
	 * waiting for the start after a moment, so they are not carried out once the start is over, long after they were pressed.
	 */
	@Test
	@Timeout(90)
	void aControlPressedDuringTheFirstStartIsNotSentLate() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		Path go = dir.resolve("go"), commands = dir.resolve("commands");
		String song = "{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Made Up Song\",\"artist\":\"Made Up Band\","
				+ "\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":200000,\"updatedMs\":0}]}\\n";
		String script = "while [ ! -e '" + go + "' ]; do sleep 0.05; done; printf '{\"ready\":true}\\n'; "
				+ "while read n cmd rest; do case \"$cmd\" in poll) printf '" + song + "' \"$n\";; "
				+ "*) echo \"$cmd $rest\" >> '" + commands + "'; printf '{\"seq\":%s,\"ok\":true}\\n' \"$n\";; esac; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (s, c) -> List.of("/bin/sh", "-c", script), 20_000, 2_000);
		source.startWaitMs = 200;
		MediaTracker tracker = new MediaTracker(source, () -> false);
		try {
			tracker.start(50);
			Thread.sleep(300); // the first poll is waiting for the start
			tracker.playPause();
			tracker.next();
			Thread.sleep(1_200);
			Files.createFile(go);
			waitUntil(() -> "Made Up Song".equals(tracker.track().title()), "the song never showed");
			Thread.sleep(500);
		} finally {
			stopAndWait(tracker, source);
		}
		assertEquals(List.of(), Files.exists(commands) ? Files.readAllLines(commands) : List.of(),
				"controls pressed during the start, carried out once it was over");
	}

	/** One poll answer with a player that has a title and a state but no timeline at all (what Windows gives before the player's first write). */
	private static JsonObject noTimeline(String status) {
		return JsonParser.parseString("""
				{"seq":1,"ok":true,"sessions":[{"index":0,"id":"Spotify.exe","title":"Made Up Song","artist":"Made Up Band","status":"%s","positionMs":0,"startMs":0,"endMs":0,"updatedMs":0}]}"""
				.formatted(status)).getAsJsonObject();
	}

	/**
	 * Just after the PC boots (or Windows' media service restarts) a player can play for a while before Windows has a timeline
	 * for it: the title and Playing, and a timeline of all zeros. The position counts on from when the song was first seen, as
	 * for a player that never says where it is, instead of standing at 0:00 until the first timeline arrives.
	 */
	@Test
	void aSongPlayingBeforeAnyTimelineWasWrittenCountsOnFromWhenItWasSeen() {
		long[][] r = read(
				noTimeline("Playing"), 10_000L,
				noTimeline("Playing"), 12_000L,
				noTimeline("Playing"), 20_000L,
				noTimeline("Playing"), 40_000L);
		assertEquals(0, r[0][1], "first seen at the start of the count");
		assertEquals(2_000, r[1][1], "the lyrics move although no timeline exists");
		assertEquals(10_000, r[2][1]);
		assertEquals(30_000, r[3][1]);
		assertEquals(0, r[3][0], "no length is made up for the song");
	}

	/** A pause with no timeline stops the count where it got to, and playing again goes on from there. */
	@Test
	void aPausedSongWithNoTimelineDoesNotCountUp() {
		long[][] r = read(
				noTimeline("Playing"), 10_000L,
				noTimeline("Playing"), 20_000L,
				noTimeline("Paused"), 21_000L,
				noTimeline("Paused"), 50_000L,
				noTimeline("Playing"), 60_000L,
				noTimeline("Playing"), 62_000L);
		assertEquals(11_000, r[2][1], "paused where the count got to");
		assertEquals(11_000, r[3][1], "and stays there");
		assertEquals(11_000, r[4][1], "played again from the pause");
		assertEquals(13_000, r[5][1]);
	}

	/** A paused song seen before any timeline stays at 0 and does not start counting by itself. */
	@Test
	void aSongSeenPausedWithNoTimelineStaysAtTheStart() {
		long[][] r = read(noTimeline("Paused"), 10_000L, noTimeline("Paused"), 40_000L);
		assertEquals(0, r[1][1]);
	}

	/**
	 * The first real timeline takes over the moment it arrives: the position is the player's own (no jump backwards: the count
	 * only ran from when the song was first seen, never ahead of the song), the length comes with it, and from then on it counts
	 * from the player's write.
	 */
	@Test
	void theFirstTimelineTakesOverFromTheCountWithoutGoingBack() {
		long[][] r = read(
				noTimeline("Playing"), 10_000L,
				noTimeline("Playing"), 30_000L, // 20 s counted
				reply("Made Up Song", "Playing", 45_000, 200_000, 31_000), 31_500L, // the first timeline: 45 s at 31 s
				reply("Made Up Song", "Playing", 45_000, 200_000, 31_000), 33_500L);
		assertEquals(20_000, r[1][1]);
		assertEquals(200_000, r[2][0], "its length arrives");
		assertEquals(45_500, r[2][1], "the player's own position, not the count");
		assertEquals(47_500, r[3][1]);
	}

	private interface Check {
		boolean ok() throws Exception;
	}

	private static void waitUntil(Check check, String failure) throws Exception {
		long until = System.nanoTime() + 20_000_000_000L;
		while (!check.ok()) {
			assertTrue(System.nanoTime() < until, failure);
			Thread.sleep(20);
		}
	}
}
