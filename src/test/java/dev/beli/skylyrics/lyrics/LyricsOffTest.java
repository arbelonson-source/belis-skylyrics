package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * With Lyrics turned off the mod shows nothing, so no song's title, artist, album or length goes to the lyrics sites
 * (LRCLIB, and NetEase in China as the backup). Turning Lyrics back on looks up the song that is playing then.
 */
class LyricsOffTest {
	private static final String SYNCED = "[00:01.00]A made-up line\n[00:05.00]Another made-up line";
	private static final Track SONG = new Track("Paper Lanterns", "Nova Lane", "Night Roads", 180_000, "", "spotify");

	@TempDir
	Path cache;

	private final AtomicBoolean on = new AtomicBoolean(false);
	private final List<String> asked = new CopyOnWriteArrayList<>();
	/** The next this many lookups fail like a site that can't be reached. */
	private final AtomicInteger failures = new AtomicInteger();
	/** Whether the lyrics sites have nothing for the song (yet). */
	private volatile boolean none;
	private LyricsService service;

	private final LyricsSource source = track -> {
		asked.add(track.key());
		if (failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
			throw new IOException("offline");
		}
		return new LrclibClient.Result(none ? null : SYNCED, null, false);
	};

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(5, TimeUnit.SECONDS);
		}
	}

	private static void waitFor(java.util.function.BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	/**
	 * Lets everything the worker has running, queued or scheduled run out, so a check that nothing was asked needs no
	 * guess at how long a lookup takes to start. A worker that never goes idle (retries) shows in the checks that follow.
	 */
	private void settle() throws Exception {
		service.awaitIdle(10, TimeUnit.SECONDS);
	}

	@Test
	void aSongThatStartsWhileLyricsAreOffIsNotLookedUp() throws Exception {
		service = new LyricsService(source, cache, attempt -> 30, on::get);
		service.load(SONG);
		settle(); // a lookup queued on the worker has asked by the time it is idle
		assertEquals(List.of(), asked, "nothing went to the lyrics sites");
		assertEquals(SONG, service.track(), "the song is still known, for when Lyrics are turned on");
		assertEquals(LyricsService.State.IDLE, service.state());
	}

	@Test
	void turningLyricsOnLooksUpTheSongPlayingThen() throws Exception {
		service = new LyricsService(source, cache, attempt -> 30, on::get);
		service.load(SONG);
		service.wake(); // still off: nothing
		settle();
		assertEquals(List.of(), asked);
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		assertEquals(List.of(SONG.key()), asked);
		assertFalse(service.lyrics().isEmpty());
		service.wake(); // found already: not asked again
		settle();
		assertEquals(1, asked.size());
	}

	@Test
	void retriesStopWhenLyricsAreTurnedOffAndGoOnWhenTurnedOn() throws Exception {
		on.set(true);
		failures.set(1_000);
		service = new LyricsService(source, cache, attempt -> 30, on::get);
		service.load(SONG);
		waitFor(() -> asked.size() >= 2, "a retry");
		on.set(false);
		int before = asked.size();
		// The next try finds Lyrics off and waits for them (IDLE), instead of a guess at how long that takes here
		waitFor(() -> service.state() == LyricsService.State.IDLE, "the retries to stop");
		int parked = asked.size();
		assertTrue(parked <= before + 1, "at most the try already on its way, then none: " + parked + " after " + before);
		settle(); // retries every 30 ms while on, and the worker isn't idle while one waits
		assertEquals(parked, asked.size(), "no more tries while Lyrics are off");
		failures.set(0);
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void retryPressedWhileLyricsAreOffWaitsForThemAndThenAsksPastTheSavedAnswer() throws Exception {
		on.set(true);
		none = true;
		service = new LyricsService(source, cache, attempt -> 30, on::get);
		service.load(SONG);
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND, "no lyrics");
		assertEquals(1, asked.size());
		on.set(false);
		service.retry(); // the Music tab's Retry, still on offer for the song that had none
		settle();
		assertEquals(1, asked.size(), "nothing asked while Lyrics are off");
		// The Lyrics row says "Lyrics off" and the Retry button greys out, instead of a Retry that does nothing
		assertEquals(LyricsService.State.IDLE, service.state());
		none = false; // the lyrics site has them now
		on.set(true);
		service.wake();
		waitFor(() -> asked.size() == 2, "the Retry's lookup once Lyrics are on");
		waitFor(() -> service.state() != LyricsService.State.LOADING, "its answer");
		assertEquals(LyricsService.State.READY, service.state(), "asked again, not the saved 'no lyrics'");
	}

	@Test
	void aRetryWaitingOutAFailureWhenLyricsGoOffStillAsksPastTheSavedAnswer() throws InterruptedException {
		on.set(true);
		none = true;
		service = new LyricsService(source, cache, attempt -> 30, on::get);
		service.load(SONG);
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND, "no lyrics");
		failures.set(1_000);
		service.retry(); // pressed while the internet is down: it tries again every 30 ms
		waitFor(() -> asked.size() >= 3, "the Retry's tries");
		on.set(false);
		waitFor(() -> service.state() == LyricsService.State.IDLE, "the Retry to wait for Lyrics");
		failures.set(0);
		none = false;
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY || service.state() == LyricsService.State.NOT_FOUND, "an answer");
		assertEquals(LyricsService.State.READY, service.state(), "the Retry still forgets the saved 'no lyrics'");
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void aNewSongDoesNotInheritARetryThatWaitedForLyrics() throws InterruptedException {
		on.set(true);
		none = true;
		service = new LyricsService(source, cache, attempt -> 30, on::get);
		Track other = new Track("Glass Harbour", "Nova Lane", "Night Roads", 200_000, "", "spotify");
		service.load(other);
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND, "no lyrics for the other song");
		service.load(SONG);
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND, "no lyrics");
		on.set(false);
		service.retry();
		service.load(other); // another song while Lyrics are off
		none = false;
		on.set(true);
		service.wake();
		waitFor(() -> service.state() != LyricsService.State.LOADING && service.state() != LyricsService.State.IDLE, "an answer");
		assertEquals(LyricsService.State.NOT_FOUND, service.state(), "its saved answer, as for any song that starts");
		assertEquals(2, asked.size());
	}

	@Test
	void lyricsTurnedOffWhileASongIsLookedUpSendItNowhereElse() throws Exception {
		on.set(true);
		java.util.concurrent.CountDownLatch mainAsked = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.CountDownLatch answer = new java.util.concurrent.CountDownLatch(1);
		List<String> backupAsked = new CopyOnWriteArrayList<>();
		// The main site is slow to answer, and has nothing; the backup site (NetEase) would be asked next
		LyricsSource main = track -> {
			asked.add(track.key());
			mainAsked.countDown();
			if (!answer.await(20, TimeUnit.SECONDS)) {
				throw new IOException("the test never let the main site answer");
			}
			return LrclibClient.Result.NOT_FOUND;
		};
		LyricsSource backup = track -> {
			backupAsked.add(track.key());
			return new LrclibClient.Result(SYNCED, null, false);
		};
		service = new LyricsService(new FallbackSource(main, backup), cache, attempt -> 30, on::get);
		service.load(SONG);
		assertTrue(mainAsked.await(20, TimeUnit.SECONDS), "the lookup started");
		on.set(false);
		service.wake(); // the next game tick
		answer.countDown();
		settle();
		assertEquals(List.of(), backupAsked, "nothing more went out once Lyrics were off");
		assertEquals(LyricsService.State.IDLE, service.state(), "the song waits for Lyrics, as one that starts while they're off");
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics once Lyrics are on");
		assertEquals(List.of(SONG.key()), backupAsked);
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void aLateSuccessfulLookupDoesNotPublishLyricsWhileTheyAreOff() throws Exception {
		on.set(true);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		service = new LyricsService(track -> {
			asked.add(track.key());
			if (asked.size() == 1) {
				started.countDown();
				answerComesAnyway(release);
				return new LrclibClient.Result("[00:01.00]A late result", null, false);
			}
			return new LrclibClient.Result(SYNCED, null, false);
		}, cache, attempt -> 30, on::get);

		try {
			service.load(SONG);
			assertTrue(started.await(10, TimeUnit.SECONDS));
			on.set(false);
			service.wake();
		} finally {
			release.countDown();
		}
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(LyricsService.State.IDLE, service.state());
		assertTrue(service.lyrics().isEmpty());
		assertEquals(List.of(SONG.key()), asked);

		on.set(true);
		service.wake();
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(SONG, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals("A made-up line", service.lyrics().lines().get(0).text());
		assertEquals(List.of(SONG.key(), SONG.key()), asked);
	}

	/**
	 * Waits for {@code go} the way a site whose answer is already in finishes reading it: being stopped (an interrupt) can't
	 * cut it short, and the stop is still set when the answer comes back, for whatever is asked next to see.
	 */
	static void answerComesAnyway(CountDownLatch go) throws IOException {
		boolean stopped = false;
		try {
			while (true) {
				try {
					if (!go.await(20, TimeUnit.SECONDS)) {
						throw new IOException("the test never let the site answer");
					}
					return;
				} catch (InterruptedException e) {
					stopped = true;
				}
			}
		} finally {
			if (stopped) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/**
	 * Lyrics go off while the main site's answer is on its way, so the main site still answers (nothing ({@code down}
	 * false) or "can't be reached") and the backup site would be asked next.
	 *
	 * @param tick whether the next game tick ({@link LyricsService#wake}) comes before that answer: it stops the lookup
	 *             (an interrupt) then. Without it the answer comes in the tick Lyrics went off in.
	 */
	private void lyricsOffWhileTheMainSiteAnswers(boolean tick, boolean down) throws Exception {
		on.set(true);
		CountDownLatch mainAsked = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		List<String> backupAsked = new CopyOnWriteArrayList<>();
		LyricsSource main = track -> {
			asked.add(track.key());
			mainAsked.countDown();
			answerComesAnyway(answer);
			if (down) {
				throw new IOException("LRCLIB can't be reached");
			}
			return LrclibClient.Result.NOT_FOUND;
		};
		LyricsSource backup = track -> {
			backupAsked.add(track.key());
			return new LrclibClient.Result(SYNCED, null, false);
		};
		service = new LyricsService(new FallbackSource(main, backup), cache, attempt -> 30, on::get);
		service.load(SONG);
		assertTrue(mainAsked.await(20, TimeUnit.SECONDS), "the lookup started");
		on.set(false);
		if (tick) {
			service.wake();
		}
		answer.countDown();
		settle();
		assertEquals(List.of(), backupAsked, "nothing more went out once Lyrics were off");
		assertEquals(LyricsService.State.IDLE, service.state(), "the song waits for Lyrics, as one that starts while they're off");
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics once Lyrics are on");
		assertEquals(List.of(SONG.key()), backupAsked);
		assertFalse(service.lyrics().isEmpty());
	}

	/** What failed once on GitHub's Windows machine, made sure: the stop lands while the main site's answer is coming. */
	@Test
	void lyricsTurnedOffJustAsTheMainSiteAnswersSendItNowhereElse() throws Exception {
		lyricsOffWhileTheMainSiteAnswers(true, false);
	}

	@Test
	void lyricsTurnedOffJustBeforeTheMainSiteAnswersSendItNowhereElseBeforeTheNextTick() throws Exception {
		lyricsOffWhileTheMainSiteAnswers(false, false);
	}

	@Test
	void lyricsTurnedOffJustBeforeTheMainSiteTurnsOutDownSendItNowhereElse() throws Exception {
		lyricsOffWhileTheMainSiteAnswers(false, true);
	}

	@Test
	void lyricsTurnedOffWhileTheBackupStandsInForTheMainSiteSendItNowhereElse() throws Exception {
		on.set(true);
		Track other = new Track("Glass Harbour", "Nova Lane", "Night Roads", 200_000, "", "spotify");
		AtomicBoolean mainUp = new AtomicBoolean(false);
		CountDownLatch backupAsked = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		LyricsSource main = track -> {
			asked.add(track.key());
			if (!mainUp.get()) {
				throw new IOException("LRCLIB can't be reached");
			}
			return new LrclibClient.Result(SYNCED, null, false);
		};
		LyricsSource backup = track -> {
			if (track.title().equals(SONG.title())) {
				backupAsked.countDown();
				answerComesAnyway(answer);
				return LrclibClient.Result.NOT_FOUND;
			}
			return new LrclibClient.Result(SYNCED, null, false);
		};
		service = new LyricsService(new FallbackSource(main, backup), cache, attempt -> 30, on::get);
		service.load(other); // the main site is down, so it is skipped for a while; the backup has this one
		waitFor(() -> service.state() == LyricsService.State.READY, "the backup's lyrics");
		assertEquals(List.of(other.key()), asked);
		service.load(SONG); // the main site is skipped: the backup is asked first
		assertTrue(backupAsked.await(20, TimeUnit.SECONDS), "the backup was asked");
		mainUp.set(true);
		on.set(false);
		answer.countDown(); // the backup has nothing: the main site would be asked once anyway
		settle();
		assertEquals(List.of(other.key()), asked, "the main site never heard of the song while Lyrics were off");
		assertEquals(LyricsService.State.IDLE, service.state(), "the song waits for Lyrics");
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics once Lyrics are on");
		assertEquals(List.of(other.key(), SONG.key()), asked);
	}
}
