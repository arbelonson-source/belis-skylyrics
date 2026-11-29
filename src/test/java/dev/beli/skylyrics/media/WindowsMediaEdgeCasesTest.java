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
import java.util.concurrent.CopyOnWriteArrayList;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Windows reader when things come in an awkward order: a helper started again mid-song, a control pressed while the
 * first start is slow, a new song's timeline before its title, a pause written before its Paused.
 */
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

	/** The same while nobody looks (a poll every 15 s): the Paused poll comes 15 s after the pause was written. */
	@Test
	void aPauseWrittenJustBeforeItsStatusIsBelievedWhileNobodyLooks() {
		long[][] r = read(
				reply("Song", "Playing", 0, 200_000, 10_000), 10_000L,
				reply("Song", "Playing", 30_200, 200_000, 40_200), 40_300L,
				reply("Song", "Paused", 30_200, 200_000, 40_200), 55_300L);
		assertEquals(30_200, r[2][1], "paused where the player says");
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

	/** A stand-in for the helper: each poll takes the next answer, or throws the next failure. */
	private static WindowsMediaSource source(Deque<Object> answers) {
		return new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"),
				1000, 1000, () -> true, System::nanoTime, cmd -> {
					Object next = answers.size() > 1 ? answers.poll() : answers.peek();
					if (next instanceof Exception e) {
						throw e;
					}
					return (JsonObject) next;
				});
	}

	private static final JsonObject SONG = reply("Made Up Song", "Playing", 1_000, 200_000, 0);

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
			tracker.shutdown();
		}
		assertEquals(List.of("Made Up Song"), changes, "track changes while the helper started again; status lines seen: " + errors);
		assertTrue(errors.contains("Starting Windows PowerShell…"), "the Status line said the reader is starting: " + errors);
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
			tracker.shutdown();
		}
		assertEquals(List.of(), Files.exists(commands) ? Files.readAllLines(commands) : List.of(),
				"controls pressed during the start, carried out once it was over");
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
