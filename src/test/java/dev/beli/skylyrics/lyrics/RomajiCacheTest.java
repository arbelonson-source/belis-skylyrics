package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * Songs saved before Romaji existed: with Romaji on, NetEase's synced lyrics are asked for their romaji once; nothing else
 * saved is asked again, and with Romaji off nothing changes.
 */
class RomajiCacheTest {
	/** Made-up kana lines, not a real song. */
	private static final String MAIN = "[00:12.50]あおいそらをみあげて\n[00:16.00]ひかりのなかへ\n[00:20.50]La la la";
	private static final String ROMAJI = "[00:12.50]aoi sora o miagete\n[00:16.00]hikari no naka e\n[00:20.50]La la la";
	private static final Track SONG = new Track("Made Up Sky", "Made Up Band", "Made Up Album", 201_000, "", "spotify");

	@TempDir
	Path cache;

	private Path fileOf(Track t) throws Exception {
		String id = (t.artist() + "\n" + t.title() + "\n" + t.album() + "\n" + Math.round(t.lengthMs() / 2000.0)).toLowerCase(Locale.ROOT);
		byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
		return cache.resolve(HexFormat.of().formatHex(hash, 0, 12) + ".json");
	}

	private static void waitFor(BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out");
			Thread.sleep(10);
		}
	}

	/** A file as a version before Romaji wrote it (v 3, no romaji and no romajiAsked field). */
	private void saveOld(boolean backup) throws Exception {
		Files.writeString(fileOf(SONG), "{\"synced\":\"" + MAIN.replace("\n", "\\n") + "\",\"instrumental\":false,\"savedAt\":"
				+ System.currentTimeMillis() + ",\"v\":3" + (backup ? ",\"backup\":true" : "") + "}");
	}

	private LyricsService service(LyricsSource source, AtomicBoolean romaji) {
		return new LyricsService(source, cache, n -> 1, () -> true, 0, romaji::get);
	}

	/** Plays the song, waits until its shown lyrics are READY, closes the service (so any ask after the lyrics is done). */
	private LyricsService play(LyricsSource source, boolean romajiOn) throws Exception {
		LyricsService s = service(source, new AtomicBoolean(romajiOn));
		s.load(SONG);
		waitFor(() -> s.state() == LyricsService.State.READY);
		return s;
	}

	private static void drain(LyricsService s) throws Exception {
		// Let the lookup finish (and its cache file be written) first: shutting down interrupts the worker, and on a slow
		// runner that could cut the write short
		s.awaitIdle(10, TimeUnit.SECONDS);
		s.shutdownAndWait(10, TimeUnit.SECONDS);
	}

	private static LrclibClient.Result neteaseWith(String romaji) {
		return new LrclibClient.Result(MAIN, null, false).withRomaji(romaji).asFromBackup();
	}

	@Test
	void anOldNeteaseFileIsAskedOnceForRomajiWhenItIsOnAndThenNotAgain() throws Exception {
		saveOld(true);
		AtomicInteger asks = new AtomicInteger();
		LyricsService first = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(ROMAJI);
		}, true);
		try {
			waitFor(() -> !first.lyrics().get(0).romaji().isEmpty());
			assertEquals("aoi sora o miagete", first.lyrics().get(0).romaji());
			assertEquals("hikari no naka e", first.lyrics().get(1).romaji());
		} finally {
			drain(first);
		}
		assertEquals(1, asks.get());
		assertTrue(Files.readString(fileOf(SONG)).contains("aoi sora o miagete"), "the file keeps the romaji");

		LyricsService second = play(t -> {
			asks.incrementAndGet();
			throw new IOException("the saved file should be enough");
		}, true);
		try {
			assertEquals("hikari no naka e", second.lyrics().get(1).romaji(), "from the file");
		} finally {
			drain(second);
		}
		assertEquals(1, asks.get(), "asked once, not again");
	}

	@Test
	void anOldNeteaseFileWhoseSongHasNoRomajiIsAskedOnceAndRemembered() throws Exception {
		saveOld(true);
		AtomicInteger asks = new AtomicInteger();
		LyricsService first = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(null);
		}, true);
		drain(first);
		assertEquals(1, asks.get());
		assertEquals("", first.lyrics().get(0).romaji());
		assertTrue(Files.readString(fileOf(SONG)).contains("\"romajiAsked\":true"), "the answer is saved as asked, with no romaji");

		LyricsService second = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(null);
		}, true);
		drain(second);
		assertEquals(1, asks.get(), "no romaji from NetEase is an answer, not a reason to ask on every play");
	}

	@Test
	void withRomajiOffAnOldNeteaseFileIsNotAsked() throws Exception {
		saveOld(true);
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(ROMAJI);
		}, false);
		drain(s);
		assertEquals(0, asks.get());
		assertFalse(Files.readString(fileOf(SONG)).contains("romaji"), "the file is as it was");
		assertEquals("", s.lyrics().get(0).romaji());
	}

	@Test
	void anOldFileThatIsNotNeteasesIsNeverAskedForRomaji() throws Exception {
		saveOld(false);
		AtomicInteger asks = new AtomicInteger();
		// LRCLIB itself is asked once, for its word times
		LyricsService s = play(new FallbackSource(t -> LrclibClient.Result.NOT_FOUND, t -> {
			asks.incrementAndGet();
			return neteaseWith(ROMAJI);
		}), true);
		drain(s);
		assertEquals(0, asks.get(), "an LRCLIB answer has no romaji to ask for");
	}

	@Test
	void aFileSavedWithRomajiAsNoneIsNotAskedAgain() throws Exception {
		// saved by the service itself (so by the version with Romaji): NetEase had lyrics and no romaji
		AtomicInteger asks = new AtomicInteger();
		LyricsService first = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(null);
		}, false);
		drain(first);
		assertEquals(1, asks.get(), "the first lookup");
		LyricsService second = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(ROMAJI);
		}, true);
		drain(second);
		assertEquals(1, asks.get(), "saved after Romaji existed: NetEase had none then");
		assertEquals("", second.lyrics().get(0).romaji());
	}

	@Test
	void neteaseBeingDownKeepsTheSavedLyricsAndAsksOnce() throws Exception {
		saveOld(true);
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = service(t -> {
			asks.incrementAndGet();
			throw new IOException("NetEase is down");
		}, new AtomicBoolean(true));
		s.load(SONG);
		waitFor(() -> asks.get() >= 1);
		waitFor(() -> s.state() == LyricsService.State.READY);
		Thread.sleep(300); // a retry loop would have asked again by now (the retry wait is 1 ms here)
		drain(s);
		assertEquals(1, asks.get(), "one try, no loop");
		assertEquals(3, s.lyrics().lines().size(), "the saved lyrics stay on show");
		assertEquals("", s.lyrics().get(0).romaji());
		assertFalse(Files.readString(fileOf(SONG)).contains("romajiAsked"), "the file is untouched, so a later play can try again");
	}

	@Test
	void aFileSavedByAnOlderVersionThanThreeStillGetsItsOwnCheckNotTheRomajiOne() throws Exception {
		// a v 2 NetEase file: the older-version re-check (the main site first) runs as before; Romaji adds no second ask
		Files.writeString(fileOf(SONG), "{\"synced\":\"" + MAIN.replace("\n", "\\n") + "\",\"instrumental\":false,\"savedAt\":"
				+ System.currentTimeMillis() + ",\"v\":2,\"backup\":true}");
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = play(t -> {
			asks.incrementAndGet();
			return neteaseWith(ROMAJI);
		}, true);
		drain(s);
		assertEquals(1, asks.get());
	}


	@Test
	void anAgedNeteaseFileIsStillAskedAboutAfterAWeekWithRomajiOff() throws Exception {
		// saved by a version before Romaji (no romajiAsked), a week and a day ago: the weekly re-check goes ahead although Romaji is off
		Files.writeString(fileOf(SONG), "{\"synced\":\"" + MAIN.replace("\n", "\\n") + "\",\"instrumental\":false,\"savedAt\":"
				+ (System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000) + ",\"v\":3,\"backup\":true}");
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = play(t -> {
			asks.incrementAndGet();
			return new LrclibClient.Result("[00:12.50]a fresh line from the main site\n[00:16.00]and another", null, false);
		}, false);
		try {
			waitFor(() -> s.lyrics().get(0).text().equals("a fresh line from the main site"));
		} finally {
			drain(s);
		}
		assertEquals(1, asks.get());
	}

	@Test
	void netEasePlainWordsDoNotReplaceTheSyncedLyricsWhenRomajiIsLookedFor() throws Exception {
		saveOld(true);
		LyricsService s = play(t -> new LrclibClient.Result(null, "only plain words\nand more", false).asFromBackup(), true);
		drain(s);
		assertTrue(s.lyrics().synced(), "the saved timed lyrics stay");
		assertEquals(3, s.lyrics().lines().size());
		String file = Files.readString(fileOf(SONG));
		assertTrue(file.contains("\"romajiAsked\":true"));
		assertTrue(file.contains("synced"));
		assertFalse(file.contains("only plain words"));
	}

	@Test
	void otherPlainWordsFromTheMainSiteReplaceTheOnesSavedByAnOlderVersion() throws Exception {
		Files.writeString(fileOf(SONG), "{\"plain\":\"old words\\nmore old words\",\"instrumental\":false,\"savedAt\":" + System.currentTimeMillis() + ",\"v\":2}");
		LyricsService s = play(t -> new LrclibClient.Result(null, "new words\nmore new words", false), false);
		try {
			waitFor(() -> s.lyrics().get(0).text().equals("new words"));
		} finally {
			drain(s);
		}
		assertTrue(Files.readString(fileOf(SONG)).contains("new words"));
	}
}
