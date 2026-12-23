package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.SameOnEveryVersion;

/**
 * A new song waits a short while before the lyrics site is asked, so skipping quickly through songs doesn't ask about every
 * song passed. The wait is a service setting, so these tests use their own (a long one where it must never end).
 */
@SameOnEveryVersion
class LookupWaitTest {
	private static final String SYNCED = "[00:01.00]A made-up line\n[00:05.00]Another made-up line";
	private static final long WAIT_MS = 1_500;

	@TempDir
	Path cache;

	private final List<String> asked = new CopyOnWriteArrayList<>();
	private final AtomicLong firstAskedAt = new AtomicLong();
	private final AtomicBoolean on = new AtomicBoolean(true);
	private LyricsService service;

	/** Answers every song with lyrics and notes which song was asked about (and when the first ask came). */
	private final LyricsSource source = t -> {
		firstAskedAt.compareAndSet(0, System.nanoTime());
		asked.add(t.key());
		return new LrclibClient.Result(SYNCED, null, false);
	};

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	private LyricsService service(LyricsSource s, long waitMs) {
		service = new LyricsService(s, cache, attempt -> 30, on::get, waitMs);
		return service;
	}

	private static Track song(String title) {
		return new Track(title, "Made Up Band", "Made Up Album", 180_000, "", "spotify");
	}

	private void waitFor(BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	@Test
	void tenSongsSkippedThroughAskOnlyAboutTheLastOne() throws Exception {
		service(source, WAIT_MS);
		Track last = null;
		for (int i = 0; i < 10; i++) {
			last = song("Skipped " + i);
			service.load(last);
			Thread.sleep(100);
		}
		waitFor(() -> service.state() == LyricsService.State.READY, "the last song's lyrics");
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(List.of(last.key()), asked, "only the song that stayed went to the lyrics site");
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void aSongWithSavedLyricsShowsThemAtOnceWithoutTheWait() throws Exception {
		service(source, 0).load(song("Saved"));
		waitFor(() -> service.state() == LyricsService.State.READY, "the first play to save");
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		service.shutdownAndWait(10, TimeUnit.SECONDS);
		asked.clear();

		LyricsSource never = t -> {
			asked.add(t.key());
			throw new AssertionError("a saved song asked the network");
		};
		long start = System.nanoTime();
		service(never, 30_000).load(song("Saved"));
		waitFor(() -> service.state() == LyricsService.State.READY, "the saved lyrics");
		assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 10_000, "shown long before the 30 s wait");
		assertFalse(service.lyrics().isEmpty());
		assertEquals(List.of(), asked);
	}

	@Test
	void aSongAloneIsAskedOnceAfterTheWaitAndItsLyricsShow() throws Exception {
		service(source, WAIT_MS);
		long start = System.nanoTime();
		service.load(song("Alone"));
		Thread.sleep(300);
		assertEquals(List.of(), asked, "nothing asked while it waits");
		assertEquals(LyricsService.State.LOADING, service.state());
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		long askedMs = TimeUnit.NANOSECONDS.toMillis(firstAskedAt.get() - start);
		assertTrue(askedMs >= WAIT_MS - 100, "asked after the wait, not at once: " + askedMs + " ms");
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(List.of(song("Alone").key()), asked);
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void lyricsTurnedOffDuringTheWaitAskNothing() throws Exception {
		service(source, WAIT_MS).load(song("Off"));
		Thread.sleep(200);
		on.set(false);
		Thread.sleep(WAIT_MS + 500); // the wait ends with Lyrics still off (no tick's wake() in between)
		assertEquals(List.of(), asked);
		assertEquals(LyricsService.State.IDLE, service.state());
		on.set(true);
		service.wake(); // back on: asked at once, the wait is over
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		assertEquals(List.of(song("Off").key()), asked);
	}

	@Test
	void lyricsTurnedOffAndNoticedByTheTickDuringTheWaitAskNothing() throws Exception {
		service(source, WAIT_MS).load(song("Off tick"));
		Thread.sleep(200);
		on.set(false);
		service.wake(); // the next tick sees them off
		Thread.sleep(WAIT_MS + 500);
		assertEquals(List.of(), asked);
		assertEquals(LyricsService.State.IDLE, service.state());
	}

	@Test
	void aRetryPressedDuringTheWaitAsksAtOnce() throws Exception {
		service(source, 30_000).load(song("Retried"));
		Thread.sleep(100);
		service.retry();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics from the Retry");
		assertEquals(List.of(song("Retried").key()), asked);
	}

	@Test
	void lyricsBackOnAskAtOnceWithoutAnotherWait() throws Exception {
		on.set(false);
		service(source, 30_000).load(song("Was off"));
		service.wake(); // still off
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		assertEquals(List.of(song("Was off").key()), asked);
	}

	@Test
	void theLengthComingInLateDoesNotStartAnotherWait() throws Exception {
		long waitMs = 2_000;
		service(source, waitMs);
		Track noLength = new Track("Late", "Made Up Band", "Made Up Album", 0, "", "spotify");
		Track withLength = new Track("Late", "Made Up Band", "Made Up Album", 180_000, "", "spotify");
		long start = System.nanoTime();
		service.load(noLength);
		Thread.sleep(1_500);
		service.load(withLength); // same song, its length arrives late
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		long askedMs = TimeUnit.NANOSECONDS.toMillis(firstAskedAt.get() - start);
		assertTrue(askedMs >= waitMs - 100, "still the first wait: " + askedMs + " ms");
		// A second wait from the late length would ask at about 1.5 s + 2 s: anything before 3.2 s is still the first one, with
		// room for a busy machine
		assertTrue(askedMs < 1_500 + waitMs - 300, "no second wait started when the length came: " + askedMs + " ms");
		assertEquals(List.of(withLength.key()), asked);
	}

	@Test
	void aSavedSongsRecheckKeepsItsOwnTiming() throws Exception {
		// A saved plain-only answer old enough to be asked about again: the recheck isn't a new song's first ask
		Track t = song("Weak");
		service(source, 30_000);
		LyricsService.writeCache(cacheFileFor(t), new LyricsService.CacheEntry(null, "A made-up line", false,
				System.currentTimeMillis() - LyricsService.WEAK_TTL_MS - 1_000, 3));
		service.load(t);
		waitFor(() -> service.state() == LyricsService.State.READY, "the saved lyrics");
		waitFor(() -> !asked.isEmpty(), "the recheck");
		assertEquals(List.of(t.key()), asked);
	}

	private Path cacheFileFor(Track t) throws Exception {
		var m = LyricsService.class.getDeclaredMethod("cacheFile", Track.class);
		m.setAccessible(true);
		return (Path) m.invoke(service, t);
	}
}
