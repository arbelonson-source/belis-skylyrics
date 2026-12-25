package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/** Tap to sync needs a player that says how far into the song it is; the tracker knows which ones never do. */
class KnowsPositionTest {
	private static final class Player implements MediaSource {
		volatile Snapshot says;
		volatile CountDownLatch barrier;

		@Override
		public Snapshot poll() {
			return says;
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
			return "Player";
		}
	}

	private final Player player = new Player();

	private void read(MediaTracker tracker, String title, long positionMs, int times) throws InterruptedException {
		for (int i = 0; i < times; i++) {
			player.says = new Snapshot(new Track(title, "Made Up Band", "", 200_000, "", "firefox"), positionMs, true, System.nanoTime());
			player.barrier = new CountDownLatch(1);
			tracker.refresh();
			tracker.playPause(); // runs after the read
			assertTrue(player.barrier.await(30, TimeUnit.SECONDS), "timed out");
		}
	}

	@Test
	void aPlayerThatAlwaysSaysZeroDoesNotSayWhereItIs() throws InterruptedException {
		MediaTracker tracker = new MediaTracker(player, () -> false);
		try {
			read(tracker, "One", 12_000, 2);
			assertEquals(true, tracker.knowsPosition());
			read(tracker, "Two", 0, 8);
			assertEquals(false, tracker.knowsPosition(), "0 for eight reads of a playing song");
			read(tracker, "Two", 3_000, 1);
			assertEquals(true, tracker.knowsPosition(), "it says something after all");
			read(tracker, "Three", 0, 8);
			read(tracker, "Four", 9_000, 1);
			assertEquals(true, tracker.knowsPosition(), "the next song starts afresh");
		} finally {
			tracker.shutdown();
		}
	}
}
