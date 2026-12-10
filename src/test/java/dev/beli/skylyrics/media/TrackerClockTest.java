package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/** The song clock the lyrics follow: pause, seek, jitter and the song's end, with no waiting on real time. */
class TrackerClockTest {
	private static final class Scripted implements MediaSource {
		private final Deque<Snapshot> queue = new ArrayDeque<>();
		private Snapshot last = Snapshot.NOTHING;
		final CountDownLatch barrier = new CountDownLatch(1);

		@Override
		public synchronized Snapshot poll() {
			if (!queue.isEmpty()) {
				last = queue.poll();
			}
			return last;
		}

		@Override
		public void playPause() {
			barrier.countDown();
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public String displayName() {
			return "Scripted";
		}
	}

	private static Track song(long lengthMs) {
		return new Track("Made Up Song", "Made Up Band", "", lengthMs, "", "firefox");
	}

	/** Gives the tracker one reading per poll and waits until every one has been taken in (the control runs after them). */
	private static MediaTracker feed(Snapshot... readings) throws InterruptedException {
		Scripted source = new Scripted();
		MediaTracker tracker = new MediaTracker(source, () -> false);
		for (Snapshot r : readings) {
			synchronized (source) {
				source.queue.add(r);
			}
			tracker.refresh();
		}
		tracker.playPause();
		assertTrue(source.barrier.await(30, TimeUnit.SECONDS), "timed out");
		return tracker;
	}

	private static Snapshot paused(long positionMs) {
		return new Snapshot(song(215_000), positionMs, false, System.nanoTime() - 60_000_000_000L);
	}

	@Test
	void aPausedSongStaysWhereItWasHoweverLongAgoItWasRead() throws InterruptedException {
		MediaTracker tracker = feed(paused(42_000));
		try {
			assertEquals(42_000, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void theClockNeverRunsPastTheEndOfTheSong() throws InterruptedException {
		long readLongAgo = System.nanoTime() - 100_000_000_000L;
		MediaTracker tracker = feed(new Snapshot(song(215_000), 214_000, true, readLongAgo));
		try {
			assertEquals(215_000, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aSongWithNoLengthKeepsRunning() throws InterruptedException {
		long readLongAgo = System.nanoTime() - 100_000_000_000L;
		MediaTracker tracker = feed(new Snapshot(song(0), 1_000, true, readLongAgo));
		try {
			assertTrue(tracker.positionMs() >= 100_000, "position " + tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aSmallWobbleInThePlayersPositionIsNotASeek() throws InterruptedException {
		MediaTracker tracker = feed(paused(10_000), paused(10_350));
		try {
			assertEquals(10_000, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aJumpOfMoreThanTheWobbleLimitIsASeek() throws InterruptedException {
		MediaTracker tracker = feed(paused(10_000), paused(10_351));
		try {
			assertEquals(10_351, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void seekingBackAlsoMovesTheClock() throws InterruptedException {
		MediaTracker tracker = feed(paused(120_000), paused(3_000));
		try {
			assertEquals(3_000, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void pausingFreezesTheClockAtThePlayersPosition() throws InterruptedException {
		long now = System.nanoTime();
		MediaTracker tracker = feed(new Snapshot(song(215_000), 10_000, true, now),
				new Snapshot(song(215_000), 10_100, false, now));
		try {
			assertEquals(10_100, tracker.positionMs());
			assertFalse(tracker.playing());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void playingAgainRunsTheClockFromWhereItWasPaused() throws InterruptedException {
		long before = System.nanoTime();
		MediaTracker tracker = feed(paused(12_000), new Snapshot(song(215_000), 12_000, true, before));
		try {
			long pos = tracker.positionMs();
			long after = System.nanoTime();
			assertTrue(tracker.playing());
			assertTrue(pos >= 12_000 && pos <= 12_000 + (after - before) / 1_000_000 + 50, "position " + pos);
		} finally {
			tracker.shutdown();
		}
	}

	private static final long SEC = 1_000_000_000L;

	/**
	 * A player that never says where the song is (it reads 0 every time) is followed on the clock from when the song
	 * appeared. Such a player reads 0 when paused too: that is not where the song stopped.
	 */
	@Test
	void aPlayerThatNeverSaysWhereItIsPausesWhereTheClockGotTo() throws InterruptedException {
		long now = System.nanoTime();
		Snapshot zero = new Snapshot(song(0), 0, true, now - 12 * SEC);
		MediaTracker tracker = feed(new Snapshot(song(0), 0, true, now - 20 * SEC), zero, zero, zero, zero,
				new Snapshot(song(0), 0, false, now - 10 * SEC));
		try {
			assertFalse(tracker.playing());
			assertEquals(10_000, tracker.positionMs(), "paused 10 s after the song appeared, not back at the top");
		} finally {
			tracker.shutdown();
		}
	}

	/** Browsers often send the cover (or the length) a moment after the title: still the same song, so its count goes on. */
	@Test
	void aLateCoverDoesNotRestartTheCountOfAPlayerThatNeverSaysWhereItIs() throws InterruptedException {
		long now = System.nanoTime();
		Track bare = song(0);
		Track withCover = new Track(bare.title(), bare.artist(), bare.album(), 0, "file:///tmp/cover.png", bare.player());
		Snapshot zero = new Snapshot(bare, 0, true, now - 12 * SEC);
		Snapshot covered = new Snapshot(withCover, 0, true, now - 10 * SEC);
		MediaTracker tracker = feed(new Snapshot(bare, 0, true, now - 20 * SEC), zero, zero, zero, zero,
				covered, covered, covered, covered, covered);
		try {
			long pos = tracker.positionMs();
			long hi = 20_000 + (System.nanoTime() - now) / 1_000_000 + 50;
			assertEquals("file:///tmp/cover.png", tracker.track().artUrl());
			assertTrue(pos >= 19_950 && pos <= hi, "position " + pos + " not in 19950.." + hi + " (from when the song appeared)");
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aCoverThatArrivesOnTheSecondReadIsNotWhereTheCountStarts() throws InterruptedException {
		long now = System.nanoTime();
		Track bare = song(0);
		Track withCover = new Track(bare.title(), bare.artist(), bare.album(), 0, "file:///tmp/cover.png", bare.player());
		Snapshot covered = new Snapshot(withCover, 0, true, now - 18 * SEC);
		MediaTracker tracker = feed(new Snapshot(bare, 0, true, now - 20 * SEC), covered, covered, covered, covered, covered);
		try {
			long pos = tracker.positionMs();
			long hi = 20_000 + (System.nanoTime() - now) / 1_000_000 + 50;
			assertTrue(pos >= 19_950 && pos <= hi, "position " + pos + " not in 19950.." + hi + " (from when the song appeared)");
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aPlayerThatNeverSaysWhereItIsGoesOnFromThePauseWhenPlayedAgain() throws InterruptedException {
		long now = System.nanoTime();
		Snapshot zero = new Snapshot(song(0), 0, true, now - 25 * SEC);
		Snapshot paused = new Snapshot(song(0), 0, false, now - 20 * SEC); // 10 s into the song
		Snapshot again = new Snapshot(song(0), 0, true, now - 5 * SEC); // played again 15 s later
		MediaTracker tracker = feed(new Snapshot(song(0), 0, true, now - 30 * SEC), zero, zero, zero, zero,
				paused, paused, again, again, again, again, again);
		try {
			long pos = tracker.positionMs();
			// 10 s before the pause and 5 s since, plus however long this machine took since now
			long hi = 15_000 + (System.nanoTime() - now) / 1_000_000 + 50;
			assertTrue(tracker.playing());
			assertTrue(pos >= 14_950 && pos <= hi, "position " + pos + " not in 14950.." + hi);
		} finally {
			tracker.shutdown();
		}
	}

	/** The position of {@code tracker} now should be {@code expectedMs}, give or take how long this machine took since {@code now}. */
	private static void assertAbout(long expectedMs, MediaTracker tracker, long now) {
		long pos = tracker.positionMs();
		long hi = expectedMs + (System.nanoTime() - now) / 1_000_000 + 50;
		assertTrue(pos >= expectedMs - 50 && pos <= hi, "position " + pos + " not in " + (expectedMs - 50) + ".." + hi);
	}

	/**
	 * Repeat-one in a player that never says where it is: it still says the same song plays, at 0, when the song starts
	 * over. The clock went on to the song's end and the lyrics sat on the last line for the rest of the game.
	 */
	@Test
	void aPlayerThatNeverSaysWhereItIsShowsTheSongStartingOver() throws InterruptedException {
		long now = System.nanoTime();
		// A 30 s song that appeared 40 s ago and still plays: it started over 10 s ago
		Snapshot zero = new Snapshot(song(30_000), 0, true, now - 5 * SEC);
		MediaTracker tracker = feed(new Snapshot(song(30_000), 0, true, now - 40 * SEC), zero, zero, zero, zero,
				new Snapshot(song(30_000), 0, true, now - SEC));
		try {
			assertTrue(tracker.playing());
			assertAbout(10_000, tracker, now);
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aPlayerThatNeverSaysWhereItIsCountsEveryTimeTheSongStartsOver() throws InterruptedException {
		long now = System.nanoTime();
		Snapshot zero = new Snapshot(song(30_000), 0, true, now - SEC);
		// Appeared 75 s ago: played through twice, 15 s into the third time
		MediaTracker tracker = feed(new Snapshot(song(30_000), 0, true, now - 75 * SEC), zero, zero, zero, zero);
		try {
			assertAbout(15_000, tracker, now);
		} finally {
			tracker.shutdown();
		}
	}

	/** Just past the end, the next song may still be on its way (it shows a poll or two later): the last line stays till then. */
	@Test
	void aPlayerThatNeverSaysWhereItIsWaitsAMomentPastTheEndBeforeStartingOver() throws InterruptedException {
		long now = System.nanoTime();
		Snapshot zero = new Snapshot(song(30_000), 0, true, now);
		MediaTracker tracker = feed(new Snapshot(song(30_000), 0, true, now - 31 * SEC), zero, zero, zero, zero);
		try {
			assertEquals(30_000, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	/** A player that does say where it is shows repeat-one itself (its position goes back to 0): its end is not guessed at. */
	@Test
	void aPlayerThatSaysItIsAtTheEndStaysThere() throws InterruptedException {
		long now = System.nanoTime();
		Snapshot end = new Snapshot(song(30_000), 30_000, true, now - 5 * SEC);
		MediaTracker tracker = feed(new Snapshot(song(30_000), 29_000, true, now - 40 * SEC), end, end, end, end);
		try {
			assertEquals(30_000, tracker.positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	private static Snapshot playingAt(long positionMs, long readAtNanos) {
		return new Snapshot(song(215_000), positionMs, true, readAtNanos);
	}

	/** A short step back that the player says again is real; said once, it was only an old position. */
	@Test
	void aShortStepBackIsBelievedOnTheSecondReading() throws InterruptedException {
		long now = System.nanoTime();
		Snapshot first = playingAt(60_000, now - 2 * SEC);
		Snapshot back = playingAt(60_000, now - SEC);
		MediaTracker once = feed(first, back);
		MediaTracker twice = feed(first, back, playingAt(60_500, now - SEC / 2));
		try {
			assertAbout(62_000, once, now);
			assertAbout(61_000, twice, now);
		} finally {
			once.shutdown();
			twice.shutdown();
		}
	}

	@Test
	void aShortStepBackThatWeAskedForIsBelievedAtOnce() throws InterruptedException {
		Scripted source = new Scripted();
		MediaTracker tracker = new MediaTracker(source, () -> false);
		try {
			tracker.seek(60_000);
			long now = System.nanoTime();
			source.queue.add(playingAt(60_000, now - 3 * SEC / 2));
			tracker.refresh();
			source.queue.add(playingAt(60_000, now));
			tracker.refresh();
			tracker.playPause();
			assertTrue(source.barrier.await(30, TimeUnit.SECONDS), "timed out");
			assertAbout(60_000, tracker, now);
		} finally {
			tracker.shutdown();
		}
	}
}
