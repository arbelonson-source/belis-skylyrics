package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.Track;

class FallbackSourceTest {
	private static final Track TRACK = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");
	private static final LrclibClient.Result MAIN = new LrclibClient.Result("[00:01.00]From the main site", null, false);
	private static final LrclibClient.Result BACKUP = new LrclibClient.Result("[00:01.00]From the backup", null, false);

	private final AtomicInteger mainAsked = new AtomicInteger();
	private final AtomicInteger backupAsked = new AtomicInteger();
	private final AtomicLong now = new AtomicLong(1_000_000);

	private LyricsSource counting(AtomicInteger counter, LyricsSource source) {
		return track -> {
			counter.incrementAndGet();
			return source.find(track);
		};
	}

	private FallbackSource fallback(LyricsSource main, LyricsSource backup) {
		return new FallbackSource(counting(mainAsked, main), counting(backupAsked, backup), now::get);
	}

	private static LyricsSource down(int status) {
		return track -> {
			throw new LrclibClient.StatusException(status);
		};
	}

	@Test
	void mainLyricsWinWithoutAskingTheBackup() throws Exception {
		assertSame(MAIN, fallback(t -> MAIN, t -> BACKUP).find(TRACK));
		assertEquals(0, backupAsked.get());
	}

	@Test
	void backupFillsInWhenMainHasNothing() throws Exception {
		LrclibClient.Result r = fallback(t -> LrclibClient.Result.NOT_FOUND, t -> BACKUP).find(TRACK);
		assertEquals(BACKUP.synced(), r.synced());
		assertTrue(r.fromBackup());
		assertFalse(r.stopgap()); // LRCLIB is up and just lacks the song, so this is kept as usual
	}

	private static final LrclibClient.Result PLAIN_MAIN = new LrclibClient.Result(null, "Only plain words", false);
	private static final LrclibClient.Result PLAIN_BACKUP = new LrclibClient.Result(null, "Other plain words", false);

	@Test
	void plainMainLyricsGiveWayToSyncedBackupLyrics() throws Exception {
		LrclibClient.Result r = fallback(t -> PLAIN_MAIN, t -> BACKUP).find(TRACK);
		assertEquals(BACKUP.synced(), r.synced());
		assertTrue(r.fromBackup());
		assertFalse(r.stopgap());
	}

	@Test
	void plainMainLyricsStayWhenTheBackupHasOnlyPlainOrNothingOrFails() throws Exception {
		assertSame(PLAIN_MAIN, fallback(t -> PLAIN_MAIN, t -> PLAIN_BACKUP).find(TRACK));
		assertSame(PLAIN_MAIN, fallback(t -> PLAIN_MAIN, t -> LrclibClient.Result.NOT_FOUND).find(TRACK));
		assertSame(PLAIN_MAIN, fallback(t -> PLAIN_MAIN, t -> {
			throw new IOException("backup down");
		}).find(TRACK));
	}

	@Test
	void instrumentalMainIsNotOverriddenAndTheBackupIsNotAsked() throws Exception {
		LrclibClient.Result instrumental = new LrclibClient.Result(null, null, true);
		assertSame(instrumental, fallback(t -> instrumental, t -> BACKUP).find(TRACK));
		assertEquals(0, backupAsked.get());
	}

	@Test
	void plainMainLyricsStayWhenTheBackupSendsGarbageOrInstrumental() throws Exception {
		assertSame(PLAIN_MAIN, fallback(t -> PLAIN_MAIN, t -> {
			throw new com.google.gson.JsonParseException("garbage");
		}).find(TRACK));
		assertSame(PLAIN_MAIN, fallback(t -> PLAIN_MAIN, t -> new LrclibClient.Result(null, null, true)).find(TRACK));
		assertSame(PLAIN_MAIN, fallback(t -> PLAIN_MAIN, t -> new LrclibClient.Result("[00:01.00]", null, false)).find(TRACK));
		assertEquals(3, backupAsked.get());
	}

	@Test
	void plainBackupShowsWhenMainHasNothingAndTimedBackupBeatsPlainMain() throws Exception {
		LrclibClient.Result r = fallback(t -> LrclibClient.Result.NOT_FOUND, t -> PLAIN_BACKUP).find(TRACK);
		assertEquals(PLAIN_BACKUP.plain(), r.plain());
		assertTrue(r.fromBackup());
	}

	@Test
	void mainErrorsAskTheBackupAndShowItsLyricsAsStopgap() throws Exception {
		for (int status : new int[] {429, 500, 503}) {
			LrclibClient.Result r = fallback(down(status), t -> BACKUP).find(TRACK);
			assertEquals(BACKUP.synced(), r.synced());
			assertTrue(r.stopgap());
		}
		assertEquals(3, backupAsked.get());
		assertThrows(java.net.http.HttpTimeoutException.class, () -> new FallbackSource(t -> {
			throw new java.net.http.HttpTimeoutException("slow");
		}, t -> LrclibClient.Result.NOT_FOUND, now::get).find(TRACK));
	}

	@Test
	void syncedMainLyricsStillSkipTheBackup() throws Exception {
		fallback(t -> MAIN, t -> BACKUP).find(TRACK);
		assertEquals(0, backupAsked.get());
	}

	@Test
	void backupFillsInWhenMainIsDown() throws Exception {
		LrclibClient.Result r = fallback(down(502), t -> BACKUP).find(TRACK);
		assertEquals(BACKUP.synced(), r.synced());
		assertTrue(r.stopgap());
	}

	@Test
	void mainErrorIsKeptWhenBackupHasNothingSoTheSongIsRetried() {
		LrclibClient.StatusException e = assertThrows(LrclibClient.StatusException.class,
				() -> fallback(down(502), t -> LrclibClient.Result.NOT_FOUND).find(TRACK));
		assertEquals(502, e.status());
		assertEquals(0, e.getSuppressed().length);
	}

	@Test
	void bothDownThrowsTheMainError() {
		IOException e = assertThrows(IOException.class, () -> fallback(down(503), track -> {
			throw new IOException("backup down too");
		}).find(TRACK));
		assertEquals("backup down too", e.getSuppressed()[0].getMessage());
	}

	@Test
	void backupDownWhileMainHasNothingIsStillNotFound() throws Exception {
		LrclibClient.Result result = fallback(t -> LrclibClient.Result.NOT_FOUND, track -> {
			throw new IOException("backup down");
		}).find(TRACK);
		assertFalse(result.found());
		assertTrue(result.stopgap()); // a backup that timed out says nothing about the song, so it isn't kept
	}

	@Test
	void backupTimeoutIsNotAKeptNotFound() throws Exception {
		LrclibClient.Result result = fallback(t -> LrclibClient.Result.NOT_FOUND, track -> {
			throw new java.net.http.HttpTimeoutException("timed out");
		}).find(TRACK);
		assertTrue(result.stopgap());
	}

	@Test
	void realNotFoundFromBothIsStillKept() throws Exception {
		assertFalse(fallback(t -> LrclibClient.Result.NOT_FOUND, t -> LrclibClient.Result.NOT_FOUND).find(TRACK).stopgap());
	}

	@Test
	void brokenMainAnswerCountsAsDown() throws Exception {
		assertEquals(BACKUP.synced(), fallback(track -> {
			throw new com.google.gson.JsonParseException("not JSON");
		}, t -> BACKUP).find(TRACK).synced());
	}

	@Test
	void mainIsSkippedForAWhileAfterItFails() throws Exception {
		FallbackSource source = fallback(down(502), t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
		assertEquals(3, backupAsked.get());

		now.addAndGet(FallbackSource.SKIP_MAIN_MS + 1);
		source.find(TRACK);
		assertEquals(2, mainAsked.get());
	}

	@Test
	void songStaysRetryableWhileMainIsSkipped() throws Exception {
		FallbackSource source = fallback(down(502), t -> LrclibClient.Result.NOT_FOUND);
		assertThrows(IOException.class, () -> source.find(TRACK));
		assertThrows(IOException.class, () -> source.find(TRACK));
		assertEquals(2, mainAsked.get()); // while skipping, main is asked once more for a song the backup lacks
	}

	@Test
	void oddRefusalDoesNotSkipMain() throws Exception {
		FallbackSource source = fallback(down(400), t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(2, mainAsked.get());
	}

	@Test
	void serviceUnavailableStillSkips() throws Exception {
		FallbackSource source = fallback(down(503), t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
	}

	@Test
	void tooManyRequestsStillSkips() throws Exception {
		FallbackSource source = fallback(down(429), t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
	}

	@Test
	void duringSkipASongOnlyMainHasIsAskedFromMain() throws Exception {
		AtomicInteger calls = new AtomicInteger();
		FallbackSource source = fallback(track -> {
			if (calls.incrementAndGet() == 1) {
				throw new LrclibClient.StatusException(503);
			}
			return MAIN;
		}, t -> LrclibClient.Result.NOT_FOUND);
		assertThrows(IOException.class, () -> source.find(TRACK)); // starts the skip
		assertSame(MAIN, source.find(TRACK)); // skipping, backup has nothing: main answers
		assertSame(MAIN, source.find(TRACK)); // main is up again
		assertEquals(3, mainAsked.get());
	}

	@Test
	void duringSkipMainStillDownKeepsSkipping() throws Exception {
		FallbackSource source = fallback(down(503), t -> BACKUP);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
		source.find(TRACK); // backup has it: main not asked
		assertEquals(1, mainAsked.get());
	}

	@Test
	void mainIsAskedWhenTheClockReadsNegative() throws Exception {
		// System.nanoTime() may be negative, and a main source that never failed must not look skipped
		now.set(-5_000_000);
		fallback(t -> MAIN, t -> BACKUP).find(TRACK);
		assertEquals(1, mainAsked.get());
	}

	@Test
	void skipEndsOnANegativeClockToo() throws Exception {
		now.set(-5_000_000);
		FallbackSource source = fallback(down(502), t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
		now.addAndGet(FallbackSource.SKIP_MAIN_MS + 1);
		source.find(TRACK);
		assertEquals(2, mainAsked.get());
	}

	@Test
	void interruptedFailureDoesNotSkipMain() throws Exception {
		AtomicInteger calls = new AtomicInteger();
		FallbackSource source = fallback(track -> {
			if (calls.incrementAndGet() == 1) {
				Thread.currentThread().interrupt();
				throw new IOException("closed while reading");
			}
			return MAIN;
		}, t -> BACKUP);
		try {
			assertThrows(InterruptedException.class, () -> source.find(TRACK));
			assertTrue(Thread.currentThread().isInterrupted());
		} finally {
			Thread.interrupted();
		}
		assertSame(MAIN, source.find(TRACK));
		assertEquals(0, backupAsked.get());
	}

	@Test
	void interruptCauseDoesNotSkipMain() throws Exception {
		AtomicInteger calls = new AtomicInteger();
		FallbackSource source = fallback(track -> {
			if (calls.incrementAndGet() == 1) {
				throw new IOException("wrapped", new java.nio.channels.ClosedByInterruptException());
			}
			return MAIN;
		}, t -> BACKUP);
		try {
			assertThrows(InterruptedException.class, () -> source.find(TRACK));
		} finally {
			Thread.interrupted();
		}
		assertEquals(0, backupAsked.get());
		assertSame(MAIN, source.find(TRACK)); // not skipped: main is asked again
		assertEquals(2, mainAsked.get());
	}

	@Test
	void failureWithoutInterruptStillSkips() throws Exception {
		FallbackSource source = fallback(track -> {
			throw new IOException("down");
		}, t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
	}

	@Test
	void socketTimeoutStillSkips() throws Exception {
		FallbackSource source = fallback(track -> {
			throw new java.net.SocketTimeoutException("read timed out");
		}, t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
	}

	@Test
	void httpTimeoutStillSkips() throws Exception {
		FallbackSource source = fallback(track -> {
			throw new java.net.http.HttpTimeoutException("timed out");
		}, t -> BACKUP);
		source.find(TRACK);
		source.find(TRACK);
		assertEquals(1, mainAsked.get());
	}

	@Test
	void mainLyricsOfOnlyTimeStampsGiveWayToTimedBackupLyrics() throws Exception {
		// The main site's copy has time stamps with no words and the words as plain text: shown as plain lines, so the backup's
		// timed words are better, as for any plain-only answer. It counted as synced, and the backup was never asked.
		LrclibClient.Result stamps = new LrclibClient.Result("[00:01.00]\n[00:30.00]", "Plain made-up words", false);
		LrclibClient.Result r = fallback(t -> stamps, t -> BACKUP).find(TRACK);
		assertEquals(BACKUP.synced(), r.synced());
		assertTrue(r.fromBackup());
		// A backup with only plain words, or only stamps itself, doesn't replace it
		assertSame(stamps, fallback(t -> stamps, t -> PLAIN_BACKUP).find(TRACK));
		assertSame(stamps, fallback(t -> stamps, t -> new LrclibClient.Result("[00:02.00]\n[00:40.00]", null, false)).find(TRACK));
	}

	@Test
	void aSlowDownAnswerStillSaysSoWhileMainIsSkipped() {
		// LRCLIB says "too many requests, come back in 25 s" and the backup has nothing. The next try, made while LRCLIB is
		// skipped, threw a plain "main is down" instead: the lyrics service then tried again at its usual quick pace, past
		// the site's Retry-After, every few seconds while the song played
		FallbackSource source = fallback(t -> {
			throw new LrclibClient.StatusException(429, 25_000);
		}, t -> LrclibClient.Result.NOT_FOUND);
		for (int i = 1; i <= 3; i++) {
			IOException e = assertThrows(IOException.class, () -> source.find(TRACK));
			assertEquals(25_000, LyricsService.delayFor(e, 2_000), "try " + i);
		}
		// and a backup that failed too is still in the report
		FallbackSource bothDown = fallback(down(503), t -> {
			throw new IOException("backup down");
		});
		assertThrows(IOException.class, () -> bothDown.find(TRACK));
		IOException e = assertThrows(IOException.class, () -> bothDown.find(TRACK));
		assertEquals(1, e.getSuppressed().length);
	}


	@Test
	void theMainSiteIsAskedAgainExactlyWhenTwoMinutesAreUp() throws Exception {
		FallbackSource f = fallback(down(503), t -> BACKUP);
		f.find(TRACK);
		assertEquals(1, mainAsked.get());
		now.addAndGet(119_999);
		assertTrue(f.find(TRACK).stopgap());
		assertEquals(1, mainAsked.get(), "still skipped one millisecond before the two minutes are up");
		now.addAndGet(1);
		f.find(TRACK);
		assertEquals(2, mainAsked.get(), "asked again as the two minutes are up");
	}

	@Test
	void aMainSiteThatIsStillDownIsSkippedForAnotherTwoMinutes() throws Exception {
		java.util.concurrent.atomic.AtomicReference<LrclibClient.Result> backup = new java.util.concurrent.atomic.AtomicReference<>(LrclibClient.Result.NOT_FOUND);
		FallbackSource f = fallback(down(503), t -> backup.get());
		assertThrows(LrclibClient.StatusException.class, () -> f.find(TRACK));
		now.addAndGet(100_000);
		assertThrows(LrclibClient.StatusException.class, () -> f.find(TRACK)); // the backup lacks it: main is tried once more, still down
		assertEquals(2, mainAsked.get());
		backup.set(BACKUP);
		now.addAndGet(50_000); // past the first two minutes, inside the new ones
		assertTrue(f.find(TRACK).stopgap());
		assertEquals(2, mainAsked.get());
	}

	@Test
	void whileTheMainSiteIsSkippedABackupAnswerIsOnlyAStopgap() throws Exception {
		FallbackSource f = fallback(down(503), t -> BACKUP);
		f.find(TRACK);
		LrclibClient.Result r = f.find(TRACK);
		assertEquals(BACKUP.synced(), r.synced());
		assertTrue(r.stopgap(), "not saved: the main site is asked again next play");
	}

	@Test
	void aMainSiteThatAnswersEndsTheSkip() throws Exception {
		java.util.concurrent.atomic.AtomicBoolean up = new java.util.concurrent.atomic.AtomicBoolean();
		java.util.concurrent.atomic.AtomicReference<LrclibClient.Result> backup = new java.util.concurrent.atomic.AtomicReference<>(LrclibClient.Result.NOT_FOUND);
		FallbackSource f = fallback(t -> {
			if (!up.get()) {
				throw new LrclibClient.StatusException(503);
			}
			return MAIN;
		}, t -> backup.get());
		assertThrows(LrclibClient.StatusException.class, () -> f.find(TRACK));
		up.set(true);
		assertSame(MAIN, f.find(TRACK)); // skipping: the backup lacks it, main is tried and answers
		backup.set(BACKUP);
		assertSame(MAIN, f.find(TRACK), "main is asked first again, not skipped for the rest of the two minutes");
	}

	@Test
	void aBackupThatFailedAndAMainSiteWithNothingIsNotKeptAsNoLyrics() throws Exception {
		java.util.concurrent.atomic.AtomicBoolean up = new java.util.concurrent.atomic.AtomicBoolean();
		FallbackSource f = fallback(t -> {
			if (!up.get()) {
				throw new LrclibClient.StatusException(503);
			}
			return LrclibClient.Result.NOT_FOUND;
		}, t -> {
			if (up.get()) {
				throw new IOException("backup down");
			}
			return LrclibClient.Result.NOT_FOUND;
		});
		assertThrows(LrclibClient.StatusException.class, () -> f.find(TRACK));
		up.set(true);
		assertTrue(f.find(TRACK).stopgap(), "neither site really answered about the song");
	}

	@Test
	void nothingOnEitherSiteIsNotMarkedAsTheBackupsAnswer() throws Exception {
		LrclibClient.Result r = fallback(t -> LrclibClient.Result.NOT_FOUND, t -> LrclibClient.Result.NOT_FOUND).find(TRACK);
		assertFalse(r.found());
		assertFalse(r.fromBackup());
	}

	@Test
	void whichFailuresSayASiteIsDown() {
		assertTrue(FallbackSource.saysSiteIsDown(new LrclibClient.StatusException(500)));
		assertTrue(FallbackSource.saysSiteIsDown(new LrclibClient.StatusException(408)));
		assertTrue(FallbackSource.saysSiteIsDown(new LrclibClient.StatusException(429)));
		assertFalse(FallbackSource.saysSiteIsDown(new LrclibClient.StatusException(400)));
	}

	/** A backup that has the song only under another singer's name. */
	private static LyricsSource anotherSingersCopy() {
		return new LyricsSource() {
			@Override
			public LrclibClient.Result find(Track track) {
				return BACKUP;
			}

			@Override
			public LrclibClient.Result findByTheArtist(Track track, java.util.function.BooleanSupplier wanted) {
				return LrclibClient.Result.NOT_FOUND;
			}
		};
	}

	@Test
	void anotherSingersCopyFillsInWhenMainHasNothingButNeverReplacesItsWords() throws Exception {
		assertEquals(BACKUP.synced(), new FallbackSource(t -> LrclibClient.Result.NOT_FOUND, anotherSingersCopy()).find(TRACK).synced());
		assertSame(PLAIN_MAIN, new FallbackSource(t -> PLAIN_MAIN, anotherSingersCopy()).find(TRACK));
	}

	@Test
	void aLookupStoppedAfterThePlainMainAnswerDoesNotAskTheBackup() {
		java.util.concurrent.atomic.AtomicBoolean wanted = new java.util.concurrent.atomic.AtomicBoolean(true);
		FallbackSource source = fallback(t -> {
			wanted.set(false);
			return PLAIN_MAIN;
		}, t -> BACKUP);
		assertThrows(InterruptedException.class, () -> source.find(TRACK, wanted::get));
		assertEquals(0, backupAsked.get());
	}
}
