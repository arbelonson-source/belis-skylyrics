package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * 1,000 song changes in random order and timing against a fake lyrics source whose answers come after random delays (some
 * slower than the next change, some from a source that ignores the stop): late albums and lengths, Lyrics off and on,
 * Retry, then the game closing. Whatever the service would show for the song playing must be that song's own lyrics at
 * every step; with Lyrics off nothing is asked; after the shutdown the worker is gone.
 *
 * Catches: removing the {@code generation.get() != gen} check in {@code LyricsService.apply} (a late answer for an older
 * song then replaces the current song's lyrics).
 */
class LookupStressTest {
	private static final long SEED = 20261203L;
	private static final int CHANGES = 1000;
	private static final int SONGS = 60;

	@TempDir
	Path cache;

	private static String why(String what) {
		return what + " (seed " + SEED + ")";
	}

	/** The words every lyrics line of a song carries, so a line says which song it was fetched for. */
	private static String words(String title) {
		return "Words of " + title + " end";
	}

	private static boolean belongsTo(Lyrics l, String title) {
		for (LyricLine line : l.lines()) {
			if (!line.text().contains(words(title))) {
				return false;
			}
		}
		return true;
	}

	private static Track song(int n, String album, long lengthMs) {
		return new Track("Song " + n, "Made Up Band", album, lengthMs, "", "firefox");
	}

	@Test
	void aThousandSongChangesNeverShowAnOlderSongsLyrics() throws Exception {
		Random rnd = new Random(SEED);
		AtomicBoolean on = new AtomicBoolean(true);
		/** Set while Lyrics are off and the worker has gone quiet: any ask now is an ask while off. */
		AtomicBoolean quiet = new AtomicBoolean();
		List<String> problems = new CopyOnWriteArrayList<>();
		ConcurrentHashMap<Thread, Boolean> threads = new ConcurrentHashMap<>();
		AtomicInteger asks = new AtomicInteger();
		AtomicLong calls = new AtomicLong();

		LyricsSource source = t -> {
			threads.put(Thread.currentThread(), true);
			long call = calls.incrementAndGet();
			asks.incrementAndGet();
			if (quiet.get()) {
				problems.add("asked about " + t.title() + " while Lyrics were off");
			}
			// Delays from the call number, so the timing doesn't depend on which thread asks
			Random d = new Random(SEED * 31 + call);
			int roll = d.nextInt(100);
			long ms = roll < 70 ? d.nextInt(4) : roll < 90 ? 4 + d.nextInt(8) : 20 + d.nextInt(30);
			boolean deaf = d.nextInt(100) < 40; // ignores the stop, like a read that doesn't notice the interrupt
			long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
			boolean interrupted = false;
			while (true) {
				long left = until - System.nanoTime();
				if (left <= 0) {
					break;
				}
				try {
					Thread.sleep(left / 1_000_000, (int) (left % 1_000_000));
				} catch (InterruptedException e) {
					if (!deaf) {
						throw e;
					}
					interrupted = true;
				}
			}
			if (interrupted) {
				Thread.currentThread().interrupt();
			}
			if (d.nextInt(100) < 8) {
				throw new IOException("made-up network trouble");
			}
			return new LrclibClient.Result("[00:01.00]" + words(t.title()) + "\n[00:05.00]" + words(t.title()), null, false);
		};

		LyricsService service = new LyricsService(source, cache, attempt -> 2, on::get, 0);
		AtomicLong publishes = new AtomicLong();
		// Some answers wait right before they are published, which is when a song change most often lands in between
		service.beforePublish = () -> {
			long n = publishes.incrementAndGet();
			if (n % 3 == 0) {
				try {
					Thread.sleep(n % 7 == 0 ? 3 : 1);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
		};

		// What the screen would draw for the song the player hears now: checked after every step and by a watcher
		Track[] playing = {Track.NONE};
		Runnable check = () -> {
			LyricsService.Snapshot s = service.snapshot();
			if (!belongsTo(s.lyrics(), s.track().title())) {
				problems.add("snapshot of " + s.track().title() + " holds lyrics of another song");
			}
			Track now = playing[0];
			LyricsService.Snapshot shown = s.forSong(now);
			if (!belongsTo(shown.lyrics(), now.title())) {
				problems.add("shown for " + now.title() + " are lyrics of another song");
			}
		};
		AtomicBoolean watching = new AtomicBoolean(true);
		Thread watcher = new Thread(() -> {
			while (watching.get()) {
				LyricsService.Snapshot s = service.snapshot();
				if (!belongsTo(s.lyrics(), s.track().title())) {
					if (problems.size() < 50) {
						problems.add("watcher: snapshot of " + s.track().title() + " holds lyrics of another song");
					}
				}
				Thread.yield();
			}
		}, "stress watcher");
		watcher.setDaemon(true);
		watcher.start();

		List<String> loadedWhileOff = new ArrayList<>();
		Track current = Track.NONE;
		try {
			for (int step = 0; step < CHANGES; step++) {
				int action = rnd.nextInt(100);
				if (action < 40 || current.isNone()) {
					// Another song
					Track before = current;
					current = song(rnd.nextInt(SONGS), rnd.nextBoolean() ? "Made Up Album" : "", rnd.nextBoolean() ? 0 : 150_000 + rnd.nextInt(3) * 1000L);
					playing[0] = current;
					service.load(current);
					if (!on.get() && !(current.sameSong(before) && current.lengthMs() == before.lengthMs())) {
						loadedWhileOff.add(current.title());
						assertTrue(service.lyrics().isEmpty(), why("a song loaded with Lyrics off shows no lyrics, step " + step));
						assertEquals(LyricsService.State.IDLE, service.state(), why("and waits, step " + step));
					}
				} else if (action < 60) {
					// The same song again, with its album or length come in late
					Track late = new Track(current.title(), current.artist(), current.album().isEmpty() ? "Made Up Album" : current.album(),
							current.lengthMs() == 0 ? 151_000 : current.lengthMs(), "", "firefox");
					current = late;
					playing[0] = current;
					service.load(current);
				} else if (action < 72) {
					if (on.get()) {
						on.set(false);
						service.wake(); // what the game's tick does: stops the lookup under way
						assertTrue(service.awaitIdle(20, TimeUnit.SECONDS), why("the worker went quiet after Lyrics went off, step " + step));
						quiet.set(true);
					}
				} else if (action < 84) {
					if (!on.get()) {
						quiet.set(false);
						on.set(true);
					}
					service.wake();
				} else {
					service.retry();
					if (!on.get()) {
						assertEquals(LyricsService.State.IDLE, service.state(), why("a Retry with Lyrics off asks nothing, step " + step));
					}
				}
				check.run();
				if (rnd.nextInt(100) < 70) {
					Thread.sleep(java.time.Duration.ofNanos(200_000 + rnd.nextInt(2_000_000))); // up to ~2 ms, so most answers land after the next change
				} else if (rnd.nextInt(100) < 5) {
					Thread.sleep(5 + rnd.nextInt(20));
				}
				check.run();
				if (!on.get()) {
					assertFalse(service.state() == LyricsService.State.LOADING, why("with Lyrics off nothing is loading, step " + step));
				}
			}
			assertTrue(problems.isEmpty(), why(problems.size() + " problems, first: " + (problems.isEmpty() ? "" : problems.getFirst())));

			// Lyrics back on: the song playing gets its own lyrics, and no task was lost on the way
			quiet.set(false);
			on.set(true);
			service.wake();
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (service.state() != LyricsService.State.READY && System.nanoTime() < until) {
				service.wake();
				Thread.sleep(2);
			}
			assertEquals(LyricsService.State.READY, service.state(), why("the last song ended up with its lyrics, not stuck"));
			assertTrue(belongsTo(service.lyrics(), current.title()) && !service.lyrics().isEmpty(), why("and they are its own"));
			assertTrue(service.awaitIdle(20, TimeUnit.SECONDS), why("nothing is left queued"));
			assertTrue(problems.isEmpty(), why(problems.size() + " problems, first: " + (problems.isEmpty() ? "" : problems.getFirst())));

			// The game closes with lookups still under way: a burst of changes, then the shutdown
			for (int i = 0; i < 20; i++) {
				service.load(song(100 + i, "", 0));
			}
		} finally {
			watching.set(false);
			watcher.join(10_000);
		}
		boolean ended = service.shutdownAndWait(20, TimeUnit.SECONDS);
		assertTrue(ended, why("the executor ended after the shutdown"));
		for (Thread t : threads.keySet()) {
			t.join(20_000);
			assertFalse(t.isAlive(), why("lookup thread " + t.getName() + " is still running after the shutdown"));
		}
		assertFalse(watcher.isAlive());
		assertTrue(problems.isEmpty(), why(problems.size() + " problems, first: " + (problems.isEmpty() ? "" : problems.getFirst())));
		assertTrue(asks.get() > 100, why("the fake source was really used: " + asks.get()));
		assertFalse(loadedWhileOff.isEmpty(), why("songs did change while Lyrics were off"));
	}
}
