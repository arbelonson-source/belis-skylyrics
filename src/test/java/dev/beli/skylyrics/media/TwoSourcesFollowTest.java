package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Two players report a song at once (a browser and a desktop player). The lyrics follow the one the picker shows, never
 * hop to the other, and keep its clock through pauses, a seek and an hour of reports. The clock is simulated: every
 * reading is stamped with a made-up time, and the hour ends at the real "now" so the tracker's own reading lines up.
 */
class TwoSourcesFollowTest {
	private static final long SEC = 1_000_000_000L;

	/** One player: where its song is at the simulated time, and whether it plays. */
	private static final class Player {
		final Track track;
		long posMs;
		boolean playing = true;

		Player(String title, String id) {
			track = new Track(title, "Made Up Band", "", 3_000_000, "", id);
		}
	}

	/** Reads both players through the real picker, like the Linux, Windows and Mac sources do. */
	private static final class Both implements MediaSource {
		final Player a = new Player("Song A", "firefox");
		final Player b = new Player("Song B", "mpv");
		long now;
		String current;
		String preferred = "";
		volatile CountDownLatch barrier = new CountDownLatch(1);

		void advance(long ms) {
			for (Player p : List.of(a, b)) {
				if (p.playing) {
					p.posMs += ms;
				}
			}
			now += ms * 1_000_000L;
		}

		@Override
		public synchronized Snapshot poll() {
			Player p = PlayerPicker.choose(List.of(a, b), t -> t.track.player(), t -> t.track.player(), t -> t.playing, preferred,
					current);
			current = p.track.player();
			return new Snapshot(p.track, p.posMs, p.playing, now);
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
			return "Both";
		}
	}

	private Both source;
	private MediaTracker tracker;

	@BeforeEach
	void start() {
		source = new Both();
		source.now = System.nanoTime() - 3600 * SEC; // the hour ends at the real now
		tracker = new MediaTracker(source, () -> false);
	}

	@AfterEach
	void stop() {
		tracker.shutdown();
	}

	/** One poll, waited for. */
	private void poll() throws InterruptedException {
		source.barrier = new CountDownLatch(1);
		tracker.refresh();
		tracker.playPause();
		assertTrue(source.barrier.await(30, TimeUnit.SECONDS), "timed out");
	}

	private void tick(int seconds) throws InterruptedException {
		for (int i = 0; i < seconds; i++) {
			source.advance(1000);
			poll();
		}
	}

	/** Where the tracker's clock says the song is at the simulated time. */
	private long clockNow() {
		Snapshot s = tracker.snapshot();
		if (!s.playing()) {
			return s.positionMs();
		}
		return s.positionMs() + (source.now - s.readAtNanos()) / 1_000_000;
	}

	@Test
	void theShownPlayerStaysChosenWhileBothPlayDifferentSongs() throws InterruptedException {
		poll();
		String shown = tracker.track().title();
		for (int i = 0; i < 300; i++) {
			source.advance(1000);
			poll();
			assertEquals(shown, tracker.track().title(), "poll " + i);
		}
	}

	@Test
	void aSeekOnTheShownPlayerIsFollowedWithinOnePoll() throws InterruptedException {
		poll();
		tick(20);
		long target = 1_500_000;
		(source.current.equals("firefox") ? source.a : source.b).posMs = target;
		source.advance(1000);
		poll();
		assertEquals(source.current.equals("firefox") ? source.a.posMs : source.b.posMs, clockNow(), 300);
	}

	@Test
	void pausingTheShownPlayerHoldsTheLyricsAndDoesNotJumpToTheOther() throws InterruptedException {
		source.preferred = "firefox"; // the player's own choice, so the pause can't make the picker look elsewhere
		poll();
		tick(10);
		source.a.playing = false;
		tick(30);
		assertEquals("Song A", tracker.track().title());
		assertEquals(false, tracker.snapshot().playing());
		assertEquals(source.a.posMs, clockNow(), 300);
		source.a.playing = true;
		tick(10);
		assertEquals("Song A", tracker.track().title());
		assertEquals(source.a.posMs, clockNow(), 300);
	}

	@Test
	void anHourOfPlayingPausingAndOneSeekDoesNotDrift() throws InterruptedException {
		source.preferred = "firefox";
		java.util.Random jitter = new java.util.Random(7);
		poll();
		for (int sec = 1; sec <= 3600; sec++) {
			if (sec == 900) {
				source.a.playing = false;
			}
			if (sec == 960) {
				source.a.playing = true;
			}
			if (sec == 1800) {
				source.a.posMs = 600_000;
			}
			if (sec == 2400) {
				source.a.playing = false;
			}
			if (sec == 2460) {
				source.a.playing = true;
			}
			source.advance(1000);
			// the report is a little off each time (up to 100 ms either way), the player's real position is exact
			long truth = source.a.posMs;
			source.a.posMs = truth + jitter.nextInt(201) - 100;
			poll();
			source.a.posMs = truth;
			assertEquals("Song A", tracker.track().title(), "second " + sec);
		}
		assertEquals(source.a.posMs, clockNow(), 300);
		// positionMs() reads the real clock, the readings carry the simulated one: the song's true position on that same
		// real clock is its position at the last report plus the real time since, so how long the loop took doesn't count
		long realNow = System.nanoTime();
		long expected = source.a.posMs + (realNow - source.now) / 1_000_000;
		assertEquals(expected, tracker.positionMs(), 300);
	}
}
