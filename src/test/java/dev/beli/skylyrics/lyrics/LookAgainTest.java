package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * "Look again" over lyrics that were found: the saved copy is skipped for this song, the sites are asked once more, and the
 * saved copy and the shown lyrics change only when the new search finds something.
 */
class LookAgainTest {
	private static final LrclibClient.Result OLD = new LrclibClient.Result("[00:01.00]made-up old line\n[00:05.00]second old line", null, false);
	private static final LrclibClient.Result NEWER = new LrclibClient.Result("[00:01.00]made-up newer line\n[00:05.00]second newer line", null, false);
	private static final Track A = new Track("Song A", "Made Up Band", "", 180_000, "", "spotify");
	private static final Track B = new Track("Song B", "Made Up Band", "", 180_000, "", "spotify");

	@TempDir
	Path dir;

	private static String firstLine(LyricsService s) {
		return s.lyrics().lines().get(0).text();
	}

	/** What a fresh service reads from the saved copy alone (the sites throw if asked). */
	private String saved(Track t) throws Exception {
		LyricsService fresh = new LyricsService(x -> {
			throw new AssertionError("the saved copy should answer");
		}, dir, n -> 60_000);
		try {
			fresh.load(t);
			assertTrue(fresh.awaitIdle(10, TimeUnit.SECONDS));
			return fresh.state() == LyricsService.State.READY ? firstLine(fresh) : "none";
		} finally {
			fresh.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	private static LyricsService serviceAnswering(Path dir, AtomicReference<LyricsSource> answer) {
		return new LyricsService(t -> answer.get().find(t), dir, n -> 60_000);
	}

	@Test
	void aFindReplacesTheSavedCopyAndTheShownLyrics() throws Exception {
		AtomicReference<LyricsSource> answer = new AtomicReference<>(t -> OLD);
		LyricsService s = serviceAnswering(dir, answer);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals("made-up old line", firstLine(s));
			answer.set(t -> NEWER);
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.READY, s.state());
			assertEquals("made-up newer line", firstLine(s));
			assertEquals(LyricsService.Note.NONE, s.snapshot().note());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertEquals("made-up newer line", saved(A));
	}

	@Test
	void repeatedRefreshesKeepOnlyTheNewestUsableAnswer() throws Exception {
		AtomicInteger requests = new AtomicInteger();
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		LyricsService s = new LyricsService(track -> switch (requests.incrementAndGet()) {
			case 1 -> OLD;
			case 2 -> {
				started.countDown();
				LyricsOffTest.answerComesAnyway(release);
				yield new LrclibClient.Result("[00:01.00]A canceled answer", null, false);
			}
			case 3 -> NEWER;
			default -> throw new AssertionError("an extra refresh reached the site");
		}, dir, n -> 60_000);

		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			s.retry();
			assertTrue(started.await(10, TimeUnit.SECONDS));
			s.retry();
			s.retry();
			assertEquals("made-up old line", firstLine(s));
			release.countDown();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(A, s.track());
			assertEquals(LyricsService.State.READY, s.state());
			assertEquals(LyricsService.Note.NONE, s.snapshot().note());
			assertEquals("made-up newer line", firstLine(s));
			assertEquals(3, requests.get(), "the intermediate queued refresh was superseded");
		} finally {
			release.countDown();
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertEquals("made-up newer line", saved(A));
	}

	@Test
	void aSearchThatFindsNothingKeepsTheOldCopyAndTheOldLyrics() throws Exception {
		AtomicReference<LyricsSource> answer = new AtomicReference<>(t -> OLD);
		LyricsService s = serviceAnswering(dir, answer);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			answer.set(t -> LrclibClient.Result.NOT_FOUND);
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.READY, s.state(), "the old lyrics are still the song's lyrics");
			assertEquals("made-up old line", firstLine(s));
			assertEquals(LyricsService.Note.NOTHING_NEWER, s.snapshot().note());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertEquals("made-up old line", saved(A), "a miss must not overwrite the saved lyrics with nothing");
	}

	@Test
	void sitesThatCantBeReachedKeepTheOldCopyAndTheOldLyricsAndDontKeepTrying() throws Exception {
		AtomicReference<LyricsSource> answer = new AtomicReference<>(t -> OLD);
		LyricsService s = serviceAnswering(dir, answer);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			answer.set(t -> {
				throw new IOException("offline");
			});
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS), "no retry is left waiting behind the old lyrics");
			assertEquals(LyricsService.State.READY, s.state());
			assertEquals("made-up old line", firstLine(s));
			assertEquals(LyricsService.Note.UNREACHABLE, s.snapshot().note());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertEquals("made-up old line", saved(A));
	}

	@Test
	void aBackupStandInIsNotTakenOverTheSavedLyrics() throws Exception {
		AtomicReference<LyricsSource> answer = new AtomicReference<>(t -> OLD);
		LyricsService s = serviceAnswering(dir, answer);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			answer.set(t -> NEWER.asStopgap()); // the main site was down; the backup answered
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals("made-up old line", firstLine(s));
			assertEquals(LyricsService.Note.UNREACHABLE, s.snapshot().note());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertEquals("made-up old line", saved(A));
	}

	@Test
	void anAnswerForTheSongBeforeDoesNothingToTheSongNow() throws Exception {
		CountDownLatch asked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicReference<Boolean> again = new AtomicReference<>(false);
		LyricsService s = new LyricsService(t -> {
			if (t.title().equals("Song B")) {
				return OLD;
			}
			if (!again.get()) {
				return OLD;
			}
			asked.countDown();
			// the answer comes late; the lookup is interrupted when the song changes, so answer anyway as a slow site would
			try {
				release.await(10, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return NEWER;
		}, dir, n -> 60_000);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			again.set(true);
			s.retry();
			assertTrue(asked.await(10, TimeUnit.SECONDS));
			s.load(B);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			release.countDown();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(B.title(), s.track().title());
			assertEquals(LyricsService.State.READY, s.state());
			assertEquals("made-up old line", firstLine(s), "B keeps B's own lyrics");
			assertEquals(LyricsService.Note.NONE, s.snapshot().note());
		} finally {
			release.countDown();
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertEquals("made-up old line", saved(B));
	}

	@Test
	void retryOnASongWithNoLyricsWorksAsBefore() throws Exception {
		AtomicReference<LyricsSource> answer = new AtomicReference<>(t -> LrclibClient.Result.NOT_FOUND);
		LyricsService s = serviceAnswering(dir, answer);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.NOT_FOUND, s.state());
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.NOT_FOUND, s.state(), "still nothing: still the no-lyrics message");
			assertEquals(LyricsService.Note.NONE, s.snapshot().note());
			answer.set(t -> NEWER);
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.READY, s.state());
			assertEquals("made-up newer line", firstLine(s));
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	@Test
	void retryWhileTheSitesAreDownOnASongWithNoLyricsStillShowsTheErrorAndKeepsTrying() throws Exception {
		CountDownLatch twice = new CountDownLatch(2);
		LyricsService s = new LyricsService(t -> {
			twice.countDown();
			throw new IOException("offline");
		}, dir, n -> 1);
		try {
			s.load(A);
			assertTrue(twice.await(20, TimeUnit.SECONDS), "it keeps trying while the song plays");
			assertEquals(LyricsService.Note.NONE, s.snapshot().note());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	@Test
	void anOddRefusalWhenLookingAgainIsNotBlamedOnTheConnection() throws Exception {
		AtomicReference<LyricsSource> answer = new AtomicReference<>(t -> OLD);
		LyricsService s = serviceAnswering(dir, answer);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			answer.set(t -> {
				throw new LrclibClient.StatusException(400);
			});
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals("made-up old line", firstLine(s));
			assertEquals(LyricsService.Note.NOTHING_NEWER, s.snapshot().note());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	@Test
	void aMissForTheSongBeforeDoesNotMarkTheNextSongAsFoundWhileItIsStillLooking() throws Exception {
		CountDownLatch asked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch askedB = new CountDownLatch(1);
		CountDownLatch releaseB = new CountDownLatch(1);
		AtomicReference<Boolean> again = new AtomicReference<>(false);
		LyricsService s = new LyricsService(t -> {
			boolean b = t.title().equals("Song B");
			if (!b && !again.get()) {
				return OLD;
			}
			(b ? askedB : asked).countDown();
			CountDownLatch go = b ? releaseB : release;
			for (boolean done = false; !done;) {
				try {
					done = go.await(10, TimeUnit.SECONDS) || true;
				} catch (InterruptedException e) {
					// a slow site answers anyway, after the song changed
				}
			}
			return b ? OLD : LrclibClient.Result.NOT_FOUND;
		}, dir, n -> 60_000);
		try {
			s.load(A);
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			again.set(true);
			s.retry();
			assertTrue(asked.await(10, TimeUnit.SECONDS));
			s.load(B);
			release.countDown();
			assertTrue(askedB.await(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.LOADING, s.state());
			assertEquals(LyricsService.Note.NONE, s.snapshot().note());
		} finally {
			release.countDown();
			releaseB.countDown();
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}
}
