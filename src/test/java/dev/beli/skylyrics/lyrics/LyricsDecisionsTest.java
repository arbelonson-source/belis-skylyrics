package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonParseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.DemoSource;
import dev.beli.skylyrics.media.Track;

/** The yes-or-no decisions of the lyrics lookup and the files beside songs, at the values where the answer turns. */
class LyricsDecisionsTest {
	private static final long DAY = 24L * 60 * 60 * 1000;
	private static final Track SONG = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");

	@TempDir
	Path dir;

	@Test
	void aSavedNoLyricsAnswerStandsForThreeDaysAndAFoundOneForEver() {
		long now = 100 * DAY;
		Lyrics found = LrcParser.parseSynced("[00:01.00]a made-up line");
		assertTrue(LyricsService.keepCached(Lyrics.NONE, now - 2 * DAY, now));
		assertFalse(LyricsService.keepCached(Lyrics.NONE, now - 3 * DAY, now));
		assertFalse(LyricsService.keepCached(Lyrics.NONE, now - 4 * DAY, now));
		assertTrue(LyricsService.keepCached(found, now - 400 * DAY, now));
	}

	@Test
	void anAnswerIsOldExactlyWhenItsTimeIsUpAndOneDatedFarAheadIsOldToo() {
		long ttl = 7 * DAY;
		long now = 100 * DAY;
		assertTrue(LyricsService.aged(now - ttl, now, ttl));
		assertFalse(LyricsService.aged(now - ttl + 1, now, ttl));
		assertFalse(LyricsService.aged(now + 10 * 3_600_000L, now, ttl), "ten hours ahead is another PC's clock, not an old answer");
		assertTrue(LyricsService.aged(now + 25 * 3_600_000L, now, ttl));
	}

	@Test
	void badJsonAndOddStatusesAreWhetherWeTryAgain() {
		assertTrue(LyricsService.temporary(new JsonParseException("cut off")));
		assertTrue(LyricsService.temporary(new LrclibClient.StatusException(302)));
		assertTrue(LyricsService.temporary(new LrclibClient.StatusException(403)));
		assertTrue(LyricsService.temporary(new LrclibClient.StatusException(407)));
		assertTrue(LyricsService.temporary(new LrclibClient.StatusException(408)));
		assertTrue(LyricsService.temporary(new LrclibClient.StatusException(429)));
		assertTrue(LyricsService.temporary(new LrclibClient.StatusException(500)));
		assertFalse(LyricsService.temporary(new LrclibClient.StatusException(400)));
		assertFalse(LyricsService.temporary(new LrclibClient.StatusException(404)));
	}

	@Test
	void aTooManyRequestsAnswerWaitsAsLongAsAskedAndNeverLessThanUsual() {
		assertEquals(2_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 0), 2_000), "Retry-After: 0 is no wait asked for");
		assertEquals(6_000, LyricsService.delayFor(new LrclibClient.StatusException(429), 2_000));
		assertEquals(9_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 9_000), 2_000));
		assertEquals(2_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 500), 2_000));
		assertEquals(60_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 600_000), 2_000));
	}

	@Test
	void aLateAlbumOrLengthIsTheSameSongButALateArtistIsNot() {
		Track bare = new Track("Song", "Band", "", 0, "", "mpris");
		Track withAlbum = new Track("Song", "Band", "Album", 200_000, "", "mpris");
		assertTrue(LyricsService.moreDetails(bare, withAlbum));
		assertTrue(LyricsService.moreDetails(withAlbum, bare), "an album that goes missing is still the same song");
		assertFalse(LyricsService.moreDetails(withAlbum, new Track("Song", "Band", "Other Album", 200_000, "", "mpris")));
		assertFalse(LyricsService.moreDetails(new Track("Song", "", "", 0, "", "mpris"), bare));
	}

	@Test
	void whatIsShownForAnotherArtistsSongIsNotTheOldSongs() {
		LyricsService.Snapshot shown = new LyricsService.Snapshot(new Track("Song", "Band", "", 0, "", "mpris"),
				LrcParser.parseSynced("[00:01.00]line"), LyricsService.State.READY);
		assertEquals(shown, shown.forSong(new Track("Song", "Band", "Album", 1, "", "mpris")));
		assertEquals(LyricsService.State.IDLE, shown.forSong(new Track("Song", "Other Band", "", 0, "", "mpris")).state());
	}

	@Test
	void aRetryOnTheDemoSongAsksNobody() throws Exception {
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = new LyricsService(t -> {
			asks.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		}, dir, n -> 1);
		try {
			s.load(new Track("Demo", "Demo", "", 100_000, "", DemoSource.PLAYER));
			assertEquals(LyricsService.State.READY, s.state());
			s.retry();
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.READY, s.state());
			assertEquals(0, asks.get());
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	@Test
	void eachFailedTryWaitsTheNextStepOfTheRetryList() throws Exception {
		List<Integer> asked = new ArrayList<>();
		CountDownLatch three = new CountDownLatch(3);
		LyricsService s = new LyricsService(t -> {
			throw new java.io.IOException("no network");
		}, dir, n -> {
			synchronized (asked) {
				asked.add(n);
			}
			three.countDown();
			return 1;
		});
		try {
			s.load(SONG);
			assertTrue(three.await(30, TimeUnit.SECONDS));
		} finally {
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		synchronized (asked) {
			assertEquals(List.of(1, 2, 3), asked.subList(0, 3));
		}
	}

	@Test
	void aFailedLookupLogsNoHomeFolderOrToken() throws Exception {
		// What a source throws can carry a path or a request's text: only the scrubbed error reaches the info and warn lines
		for (Exception thrown : List.<Exception>of(new java.io.IOException("test: no answer for /home/zedsecret/x token=abcdefgh12345"),
				new IllegalStateException("test: broke at /home/zedsecret/x token=abcdefgh12345"))) {
			try (dev.beli.skylyrics.LogCapture log = new dev.beli.skylyrics.LogCapture()) {
				CountDownLatch retried = new CountDownLatch(1);
				LyricsService s = new LyricsService(t -> {
					if (thrown instanceof java.io.IOException io) {
						throw io;
					}
					throw (RuntimeException) thrown;
				}, dir, n -> {
					retried.countDown();
					return 60_000;
				});
				try {
					s.load(SONG);
					if (thrown instanceof java.io.IOException) {
						assertTrue(retried.await(10, TimeUnit.SECONDS));
					} else {
						assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
					}
				} finally {
					s.shutdownAndWait(10, TimeUnit.SECONDS);
				}
				List<String> shown = log.lines().stream().filter(l -> l.startsWith("INFO") || l.startsWith("WARN") || l.startsWith("ERROR"))
						.filter(l -> l.contains("lyrics")).toList();
				assertEquals(1, shown.size(), log.lines().toString());
				assertTrue(shown.get(0).contains("test: "), shown.get(0));
				assertFalse(shown.get(0).contains("zedsecret") || shown.get(0).contains("abcdefgh12345"), shown.get(0));
			}
		}
	}

	@Test
	void theLibrarysOwnWaitsGrowStepByStepAndRepeatTheLast() {
		assertEquals(2_000, LyricsService.retryDelayMs(1));
		assertEquals(5_000, LyricsService.retryDelayMs(2));
		assertEquals(60_000, LyricsService.retryDelayMs(7));
		assertEquals(60_000, LyricsService.retryDelayMs(50));
	}

	private static String lrc(int bytes) {
		StringBuilder b = new StringBuilder("[00:01.00]a made-up line\n");
		while (b.length() < bytes) {
			b.append(' ');
		}
		return b.toString();
	}

	@Test
	void aLyricsFileOfExactlyOneMegabyteIsRead() throws Exception {
		Path song = dir.resolve("Song.flac");
		Files.writeString(dir.resolve("Song.lrc"), lrc(LocalLrc.MAX_BYTES));
		assertEquals(LocalLrc.MAX_BYTES, Files.size(dir.resolve("Song.lrc")));
		assertNotNull(LocalLrc.read(song.toUri().toString()));
		Files.writeString(dir.resolve("Song.lrc"), lrc(LocalLrc.MAX_BYTES + 1));
		assertNull(LocalLrc.read(song.toUri().toString()), "one byte more is too big");
	}

	@Test
	void aFileWithNoNameBeforeTheEndingHasNoLyricsFile() throws Exception {
		Files.writeString(dir.resolve(".lrc"), lrc(100));
		assertNull(LocalLrc.read(dir.resolve(".mp3").toUri().toString()));
	}

	@Test
	void aFiveLetterEndingIsAnEndingButASixLetterOneIsNot() throws Exception {
		Files.writeString(dir.resolve("Song.lrc"), lrc(100));
		assertNotNull(LocalLrc.read(dir.resolve("Song.abcde").toUri().toString()));
		assertNull(LocalLrc.read(dir.resolve("Song.abcdef").toUri().toString()));
	}

	@Test
	void theFileAddressIsReadWhateverTheCaseOfItsStartOrOfLocalhost() {
		assertTrue(LocalLrc.isFileAddress("FILE:///music/x.mp3"));
		Path song = dir.resolve("x.mp3");
		String uri = song.toUri().toString();
		assertEquals(LocalLrc.songFile(uri), LocalLrc.songFile(uri.replace("file:///", "file://LOCALHOST/")));
		assertNotNull(LocalLrc.songFile(uri.replace("file:///", "file://LOCALHOST/")));
	}

	@Test
	void aLineIsSungUntilItsEndPlusTheGraceAndNoLongerNorOnABreak() {
		Lyrics l = new Lyrics(List.of(new LyricLine(1000, "a"), new LyricLine(20_000, "b")), true, false);
		long end = l.lineEnd(0);
		assertEquals(0, l.sungIndexAt(end + Lyrics.STALE_MS));
		assertEquals(-1, l.sungIndexAt(end + Lyrics.STALE_MS + 1));
		Lyrics withBreak = new Lyrics(List.of(new LyricLine(1000, "a"), new LyricLine(5000, ""), new LyricLine(9000, "b")), true, false);
		assertEquals(-1, withBreak.sungIndexAt(5500));
		assertEquals("b", withBreak.nextLineAfter(1000).text(), "the line after the one being sung, not that one");
	}

	@Test
	void aLineOfOnlySpacesIsABreak() {
		assertTrue(new LyricLine(0, "   ").isBreak());
		assertFalse(new LyricLine(0, " a ").isBreak());
	}

	@Test
	void koreanBeforeAnRIsSaidThroughAnM() {
		assertEquals("simni", HangulRomanizer.romanize("십리"));
	}


	@Test
	void aSongThatGetsItsLengthAfterNoLyricsWereFoundIsLookedUpAgainAtOnce() throws Exception {
		CountDownLatch release = new CountDownLatch(1);
		AtomicInteger calls = new AtomicInteger();
		LyricsService s = new LyricsService(t -> {
			if (calls.incrementAndGet() > 1) {
				release.await();
			}
			return LrclibClient.Result.NOT_FOUND;
		}, dir, n -> 1);
		try {
			s.load(new Track("Song", "Band", "", 0, "", "mpris"));
			assertTrue(s.awaitIdle(10, TimeUnit.SECONDS));
			assertEquals(LyricsService.State.NOT_FOUND, s.state());
			s.load(new Track("Song", "Band", "Album", 200_000, "", "mpris"));
			assertEquals(LyricsService.State.LOADING, s.state(), "no lyrics were on show, so the new lookup shows as loading");
		} finally {
			release.countDown();
			s.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}
}
