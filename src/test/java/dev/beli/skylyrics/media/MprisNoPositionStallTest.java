package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import dev.beli.skylyrics.SameOnEveryVersion;

/**
 * A Linux player that never says where its song is (a browser tab: it reads 0 every time) is followed on the song clock
 * from when the song appeared. While it is slow to answer (or a read fails) the reader goes on with what it said last:
 * moved on by hand from that 0, it looked like a position a moment into the song, so the lyrics jumped back to the top
 * and started the song over from there. The same count from 0 stopped the lyrics at the top when the player said Stopped.
 * <p>
 * The test waits for the answers it means, not for a number of polls: on a loaded machine (GitHub's Windows one) an
 * answer can miss a poll's wait, and that poll goes on with what the player said before, or with nothing yet.
 */
@SameOnEveryVersion
class MprisNoPositionStallTest {
	private static final String BUS = "org.mpris.MediaPlayer2.firefox";
	private static final String TITLE = "Made Up Song";

	/** The reader as the tracker uses it; the play key only tells the test that every poll asked for before it has run. */
	private static final class Wrapped implements MediaSource {
		final MprisSource inner;
		volatile CountDownLatch done = new CountDownLatch(1);
		/** What the last poll handed the tracker. */
		volatile Snapshot last = Snapshot.NOTHING;

		Wrapped(MprisSource inner) {
			this.inner = inner;
		}

		@Override
		public Snapshot poll() throws Exception {
			Snapshot s = inner.poll();
			last = s;
			return s;
		}

		@Override
		public void playPause() {
			done.countDown();
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public String displayName() {
			return inner.displayName();
		}

		@Override
		public void close() {
			inner.close();
		}
	}

	private static void polls(MediaTracker tracker, Wrapped source, int count) throws InterruptedException {
		CountDownLatch done = new CountDownLatch(1);
		source.done = done;
		for (int i = 0; i < count; i++) {
			tracker.refresh();
		}
		tracker.playPause();
		assertTrue(done.await(30, TimeUnit.SECONDS), "timed out");
	}

	/** One poll; what it handed the tracker. */
	private Snapshot pollOnce() throws InterruptedException {
		polls(tracker, source, 1);
		return source.last;
	}

	/** Polls until one hands the tracker what {@code seen} looks for (at most 30 s). */
	private void pollUntil(Predicate<Snapshot> seen, String what) throws InterruptedException {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!seen.test(pollOnce())) {
			if (System.nanoTime() - end > 0) {
				fail("no poll handed the tracker " + what + "; the last one: " + source.last);
			}
			Thread.sleep(10); // a read still on its way: give it a moment instead of asking again and again
		}
	}

	/** What the player does: plays (saying 0), is busy (answers only once let go) or has stopped. */
	private enum State { PLAYING, BUSY, STOPPED }

	private final AtomicReference<State> state = new AtomicReference<>(State.PLAYING);
	private final CountDownLatch unstick = new CountDownLatch(1);
	/** How long the player takes over each answer: 0, or longer than the reader's wait (a loaded machine). */
	private volatile long answerMs;
	private final Wrapped source;
	private final MediaTracker tracker;

	MprisNoPositionStallTest() {
		MprisSource mpris = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of(BUS);
			}

			@Override
			public MprisSource.Reading read(String busName) throws Exception {
				if (answerMs > 0) {
					Thread.sleep(answerMs);
				}
				State now = state.get();
				if (now == State.BUSY) {
					unstick.await(60, TimeUnit.SECONDS);
				}
				if (now == State.STOPPED) {
					return new MprisSource.Reading(BUS, Track.NONE, 0, false, ""); // what a Stopped player reads as
				}
				return new MprisSource.Reading(BUS, new Track(TITLE, "Made Up Band", "", 200_000, "", "firefox"), 0, true, "");
			}
		});
		mpris.answerWaitMs = 100;
		source = new Wrapped(mpris);
		tracker = new MediaTracker(source, () -> false);
	}

	/**
	 * The song appears and keeps reading 0, so it is followed on the clock from there; a second later, one more answer.
	 * Where the clock is then. Six polls that hand the tracker the song at 0, not six polls asked for: with three or fewer
	 * the tracker still takes a 0 as where the song is (it may really be at its start).
	 */
	private long playingASecond() throws InterruptedException {
		int[] zeros = {0};
		pollUntil(s -> TITLE.equals(s.track().title()) && s.playing() && s.positionMs() == 0 && ++zeros[0] >= 6,
				"the song at 0 six times");
		Thread.sleep(1000);
		long later = System.nanoTime();
		pollUntil(s -> s.readAtNanos() - later >= 0, "an answer given a second later");
		long at = tracker.positionMs();
		assertTrue(at >= 950, "the clock runs from when the song appeared: " + at);
		return at;
	}

	@Test
	void aSlowAnswerDoesNotSendTheLyricsBackToTheTop() throws Exception {
		slowAnswer();
	}

	@Test
	void aSlowAnswerDoesNotSendTheLyricsBackToTheTopWhenEveryAnswerMissesTheWait() throws Exception {
		answerMs = 150;
		slowAnswer();
	}

	private void slowAnswer() throws Exception {
		try {
			long before = playingASecond();
			state.set(State.BUSY);
			polls(tracker, source, 1); // no answer this time
			long during = tracker.positionMs();
			assertTrue(during >= before, "went back from " + before + " to " + during + " ms while the player was busy");

			state.set(State.PLAYING);
			long unstuck = System.nanoTime();
			unstick.countDown();
			pollUntil(s -> s.readAtNanos() - unstuck >= 0, "its answer once it is let go"); // it answers again, still 0
			polls(tracker, source, 4);
			long after = tracker.positionMs();
			assertTrue(after >= before, "started the song over: " + after + " ms, was at " + before + " ms");
		} finally {
			unstick.countDown();
			tracker.shutdown();
		}
	}

	@Test
	void aStopLeavesTheLyricsWhereTheSongGotTo() throws Exception {
		stop();
	}

	@Test
	void aStopLeavesTheLyricsWhereTheSongGotToWhenEveryAnswerMissesTheWait() throws Exception {
		answerMs = 150;
		stop();
	}

	private void stop() throws Exception {
		try {
			long before = playingASecond();
			Thread.sleep(300); // it played on a moment after its last answer
			state.set(State.STOPPED);
			// the song is kept a moment (a blink between songs looks the same), standing still
			pollUntil(s -> TITLE.equals(s.track().title()) && !s.playing(), "the Stop");
			assertEquals(TITLE, tracker.track().title());
			assertFalse(tracker.playing());
			long stopped = tracker.positionMs();
			assertTrue(stopped >= before + 250, "stopped at " + stopped + " ms, the song had got to " + (before + 300) + " ms");
		} finally {
			tracker.shutdown();
		}
	}
}
