package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The demo song through everything the game puts between it and the Windows reader (MediaTracker, ChosenSource,
 * WindowsMediaSource): turning it on ends the hidden helper, nothing asks Windows while the demo plays, and turning it off
 * starts a fresh helper. A shell stands in for PowerShell.
 */
class WindowsDemoStandByTest {
	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

	@TempDir
	Path dir;

	@Test
	@Timeout(60)
	void theDemoSongEndsTheHelperAndNothingAsksWindowsUntilItIsOff() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		Path pidFile = dir.resolve("helper.pid");
		Path asked = dir.resolve("asked");
		// Writes down every question it is asked, and answers each with one playing song
		String body = "echo $$ > '" + pidFile + "'; printf '{\"ready\":true}\\n'; while read n cmd rest; do echo \"$cmd\" >> '" + asked
				+ "'; printf '{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\","
				+ "\"positionMs\":1000,\"startMs\":0,\"endMs\":200000,\"updatedMs\":0},"
				+ "{\"index\":1,\"id\":\"MSEdge\",\"title\":\"Other song\",\"status\":\"Playing\"}]}\\n' \"$n\"; done";
		AtomicInteger starts = new AtomicInteger();
		WindowsMediaSource windows = new WindowsMediaSource(() -> "spotify", dir.resolve("windows"), (script, covers) -> {
			starts.incrementAndGet();
			return List.of("/bin/sh", "-c", body);
		}, 20_000, 5_000);
		ChosenSource chosen = new ChosenSource(windows, new SpotifyWebSource(() -> "", dir.resolve("login.json")), () -> "");
		AtomicBoolean demo = new AtomicBoolean();
		AtomicInteger polls = new AtomicInteger();
		BooleanSupplier demoMode = () -> {
			boolean on = demo.get(); // read before the count, so a poll counted has made its choice
			polls.incrementAndGet();
			return on;
		};
		MediaTracker tracker = new MediaTracker(chosen, demoMode);
		try {
			runPolls(tracker, polls, 2);
			awaitTitle(tracker, "Song");
			assertEquals("Song", tracker.track().title(), "the player is read");
			long pid = Long.parseLong(Files.readString(pidFile).strip());
			assertTrue(alive(pid), "the helper runs");

			demo.set(true);
			runPolls(tracker, polls, 2);
			assertEquals(DemoSource.PLAYER, tracker.track().player(), "the demo song plays");
			assertFalse(alive(pid), "no helper left running while the demo plays");
			long askedBefore = Files.readAllLines(asked).size();
			runPolls(tracker, polls, 5);
			int before = polls.get();
			tracker.playPause(); // the demo's own: no helper needed for it (it picks its source the way a poll does)
			tracker.refresh();
			tracker.refresh();
			awaitChoices(polls, before + 3); // the play/pause and the poll after it are over
			assertEquals(askedBefore, Files.readAllLines(asked).size(), "nothing asks Windows while the demo plays");
			assertEquals(1, starts.get(), "no helper started while the demo plays");

			demo.set(false);
			runPolls(tracker, polls, 2);
			awaitTitle(tracker, "Song");
			assertEquals("Song", tracker.track().title(), "the player is read again once the demo is off");
			assertEquals("Spotify", tracker.sourceName(), "Music Status follows the selected player again");
			assertEquals(2, starts.get(), "by a fresh helper");
		} finally {
			tracker.shutdown();
		}
	}

	/** Runs {@code count} tracker polls one after another; once the last has made its choice, all before it are over. */
	private static void runPolls(MediaTracker tracker, AtomicInteger polls, int count) throws InterruptedException {
		int target = polls.get() + count;
		for (int i = 0; i < count; i++) {
			tracker.refresh();
		}
		awaitChoices(polls, target);
	}

	/**
	 * Waits (a while at most) for the tracker to show {@code title}. The stand-in's song has no artist, and the tracker
	 * waits a read for one before it shows a new song: the second of {@link #runPolls}' two polls is the one that shows
	 * it, and that one may still be reading when its choice is counted. No poll is asked for here, so this only lets that
	 * last one finish.
	 */
	private static void awaitTitle(MediaTracker tracker, String title) throws InterruptedException {
		long until = System.nanoTime() + 30_000_000_000L;
		while (!title.equals(tracker.track().title()) && System.nanoTime() < until) {
			Thread.sleep(5);
		}
	}

	/** Waits until {@code target} polls (or controls) have picked their source. */
	private static void awaitChoices(AtomicInteger polls, int target) throws InterruptedException {
		long until = System.nanoTime() + 30_000_000_000L;
		while (polls.get() < target) {
			assertTrue(System.nanoTime() < until, "timed out");
			Thread.sleep(5);
		}
	}

	private static boolean alive(long pid) {
		return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
	}
}
