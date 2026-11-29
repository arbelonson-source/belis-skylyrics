package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/**
 * A Linux player that never says where its song is (a browser tab: it reads 0 every time) is followed on the song clock
 * from when the song appeared. While it is slow to answer (or a read fails) the reader goes on with what it said last:
 * moved on by hand from that 0, it looked like a position a moment into the song, so the lyrics jumped back to the top
 * and started the song over from there. The same count from 0 stopped the lyrics at the top when the player said Stopped.
 */
class MprisNoPositionStallTest {
	private static final String BUS = "org.mpris.MediaPlayer2.firefox";

	/** The reader as the tracker uses it; the play key only tells the test that every poll asked for before it has run. */
	private static final class Wrapped implements MediaSource {
		final MprisSource inner;
		volatile CountDownLatch done = new CountDownLatch(1);

		Wrapped(MprisSource inner) {
			this.inner = inner;
		}

		@Override
		public Snapshot poll() throws Exception {
			return inner.poll();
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

	/** What the player does: plays (saying 0), is busy (answers only once let go) or has stopped. */
	private enum State { PLAYING, BUSY, STOPPED }

	private final AtomicReference<State> state = new AtomicReference<>(State.PLAYING);
	private final CountDownLatch unstick = new CountDownLatch(1);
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
				State now = state.get();
				if (now == State.BUSY) {
					unstick.await(60, TimeUnit.SECONDS);
				}
				if (now == State.STOPPED) {
					return new MprisSource.Reading(BUS, Track.NONE, 0, false, ""); // what a Stopped player reads as
				}
				return new MprisSource.Reading(BUS, new Track("Made Up Song", "Made Up Band", "", 200_000, "", "firefox"), 0, true, "");
			}
		});
		mpris.answerWaitMs = 100;
		source = new Wrapped(mpris);
		tracker = new MediaTracker(source, () -> false);
	}

	/** The song appears and keeps reading 0, so it is followed on the clock from there; a second later, one more answer. Where the clock is then. */
	private long playingASecond() throws InterruptedException {
		polls(tracker, source, 6);
		Thread.sleep(1000);
		polls(tracker, source, 1);
		long at = tracker.positionMs();
		assertTrue(at >= 950, "the clock runs from when the song appeared: " + at);
		return at;
	}

	@Test
	void aSlowAnswerDoesNotSendTheLyricsBackToTheTop() throws Exception {
		try {
			long before = playingASecond();
			state.set(State.BUSY);
			polls(tracker, source, 1); // no answer this time
			long during = tracker.positionMs();
			assertTrue(during >= before, "went back from " + before + " to " + during + " ms while the player was busy");

			state.set(State.PLAYING);
			unstick.countDown();
			polls(tracker, source, 5); // it answers again, still 0
			long after = tracker.positionMs();
			assertTrue(after >= before, "started the song over: " + after + " ms, was at " + before + " ms");
		} finally {
			unstick.countDown();
			tracker.shutdown();
		}
	}

	@Test
	void aStopLeavesTheLyricsWhereTheSongGotTo() throws Exception {
		try {
			long before = playingASecond();
			Thread.sleep(300); // it played on a moment after its last answer
			state.set(State.STOPPED);
			polls(tracker, source, 1); // the song is kept a moment (a blink between songs looks the same), standing still
			assertEquals("Made Up Song", tracker.track().title());
			assertFalse(tracker.playing());
			long stopped = tracker.positionMs();
			assertTrue(stopped >= before + 250, "stopped at " + stopped + " ms, the song had got to " + (before + 300) + " ms");
		} finally {
			tracker.shutdown();
		}
	}
}
