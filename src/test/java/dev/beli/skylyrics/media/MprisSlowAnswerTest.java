package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import org.junit.jupiter.api.Test;

/**
 * A Linux player that is slow to answer (busy: a browser with a heavy page, a player loading) says where its song is when
 * it gets to the question, so its answer is true when it came in, not when it was asked. Timed from the ask, the lyrics
 * ran ahead by however long the player took, and jumped back at its next quick answer. On a fake clock: a stall here
 * takes no real time.
 */
class MprisSlowAnswerTest {
	private static final String BUS = "org.mpris.MediaPlayer2.firefox";
	private static final long MS = 1_000_000L;

	private final AtomicLong clock = new AtomicLong(1_000_000 * MS);
	/** When the song began, on the fake clock: it has played for a minute when the test starts. */
	private final long songStart = clock.get() - 60_000 * MS;

	private interface Answer {
		MprisSource.Reading read() throws Exception;
	}

	private static MprisSource source(Answer answer, LongSupplier nanos) {
		return new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of(BUS);
			}

			@Override
			public MprisSource.Reading read(String busName) throws Exception {
				return answer.read();
			}
		}, nanos);
	}

	/** What the player says when the fake clock reads {@code nanos}: its song, playing, where it is then. */
	private MprisSource.Reading playingNow() {
		long at = (clock.get() - songStart) / MS;
		return new MprisSource.Reading(BUS, new Track("Made Up Song", "Made Up Band", "", 200_000, "", "firefox"), at, true,
				"/song/1");
	}

	/** Where the lyrics are when the fake clock reads now, by the reading's own time. */
	private long shownNow(Snapshot s) {
		return s.positionMs() + (clock.get() - s.readAtNanos()) / MS;
	}

	private long playingAtNow() {
		return (clock.get() - songStart) / MS;
	}

	@Test
	void aSlowAnswerIsTimedFromWhenItCameIn() throws Exception {
		MprisSource source = source(() -> {
			clock.addAndGet(3000 * MS); // the player was busy for 3 s before it got to the question
			return playingNow();
		}, clock::get);
		source.answerWaitMs = 30_000; // the stall takes no real time, so this poll can wait for the answer
		try {
			Snapshot s = source.poll();
			assertEquals("Made Up Song", s.track().title());
			assertEquals(playingAtNow(), shownNow(s), "the lyrics ran ahead of the song by " + (shownNow(s) - playingAtNow()) + " ms");
		} finally {
			source.close();
		}
	}

	/**
	 * An answer slower than a poll waits is picked up by a later poll: it is still timed when it came in, neither when it
	 * was asked (the lyrics ran ahead) nor when the later poll picked it up (they would lag).
	 */
	@Test
	void aLateAnswerIsTimedWhenItCameInNotWhenAPollPickedItUp() throws Exception {
		CountDownLatch release = new CountDownLatch(1);
		AtomicBoolean answered = new AtomicBoolean();
		CountDownLatch timed = new CountDownLatch(1);
		Thread test = Thread.currentThread();
		LongSupplier nanos = () -> {
			long t = clock.get();
			if (answered.get() && Thread.currentThread() != test) {
				timed.countDown(); // the reader timing the answer it just got
			}
			return t;
		};
		MprisSource source = source(() -> {
			release.await(60, TimeUnit.SECONDS);
			clock.addAndGet(2000 * MS); // the player was busy for 2 s
			MprisSource.Reading r = playingNow();
			answered.set(true);
			return r;
		}, nanos);
		source.answerWaitMs = 50; // the first poll gives up waiting
		try {
			assertTrue(source.poll().track().isNone(), "no answer yet");
			release.countDown();
			boolean wasTimed = timed.await(20, TimeUnit.SECONDS);
			clock.addAndGet(1500 * MS); // the next poll comes a while after the answer
			Snapshot s = Snapshot.NOTHING;
			long giveUp = System.nanoTime() + 20_000 * MS;
			while (s.track().isNone() && System.nanoTime() < giveUp) {
				Thread.sleep(20); // real time only: the fake clock stands still until the answer is picked up
				s = source.poll();
			}
			assertEquals("Made Up Song", s.track().title());
			assertEquals(playingAtNow(), shownNow(s), "off by " + (shownNow(s) - playingAtNow()) + " ms (answer timed: " + wasTimed + ")");
		} finally {
			release.countDown();
			source.close();
		}
	}
}
