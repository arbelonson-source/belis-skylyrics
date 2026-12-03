package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/** NetEase's romanised lyrics (romalrc): matched to the lines by time, kept only when they are real romaji, and saved with the lyrics. */
class RomajiTest {
	/** Made-up kana lines, not a real song. */
	private static final String MAIN = "[00:12.50]あおいそらをみあげて\n[00:16.00]ひかりのなかへ\n[00:20.50]La la la";
	private static final String ROMAJI = "[00:00.000] 作词 : Somebody\n[00:12.50]aoi sora o miagete\n[00:16.00]hikari no naka e\n[00:20.50]La la la";

	@TempDir
	Path cache;

	private static Lyrics merged(String main, String romaji) {
		return LrcParser.withRomaji(LrcParser.parseSynced(main), romaji);
	}

	@Test
	void romajiIsMatchedToTheLinesByTimeStamp() {
		Lyrics l = merged(MAIN, ROMAJI);
		assertEquals(3, l.lines().size());
		assertEquals("あおいそらをみあげて", l.get(0).text());
		assertEquals("aoi sora o miagete", l.get(0).romaji());
		assertEquals("hikari no naka e", l.get(1).romaji());
	}

	@Test
	void aLineThatIsACopyOfTheMainLineGetsNoRomaji() {
		assertEquals("", merged(MAIN, ROMAJI).get(2).romaji());
		assertFalse(LrcParser.isRomaji("La la la", "La la la"));
		assertFalse(LrcParser.isRomaji("la  LA la", "La la la"), "the same words in other case and spacing are still a copy");
	}

	@Test
	void onlyMostlyLatinTextCountsAsRomaji() {
		assertTrue(LrcParser.isRomaji("aoi sora o miagete", "あおいそらをみあげて"));
		assertTrue(LrcParser.isRomaji("Kyō wa tōi sora", "きょうはとおいそら"), "macrons are Latin letters");
		assertTrue(LrcParser.isRomaji("hikari no naka e (hey!) 2x", "ひかりのなかへ"), "marks, digits and spaces don't count against it");
		assertFalse(LrcParser.isRomaji("光の中へ", "ひかりのなかへ"), "kanji is not romaji");
		assertFalse(LrcParser.isRomaji("Свет внутри", "ひかりのなかへ"), "another script is not romaji");
		assertFalse(LrcParser.isRomaji("hikari の naka へ", "ひかりのなかへ"), "half kana is not romaji");
		assertFalse(LrcParser.isRomaji("", "ひかりのなかへ"));
		assertFalse(LrcParser.isRomaji("♪ ... 123", "ひかりのなかへ"), "no letters at all");
	}

	@Test
	void creditsAndNonLatinLinesAreNotKept() {
		Lyrics l = merged("[00:12.50]あおい\n[00:16.00]ひかり", "[00:12.50]作词 : Somebody\n[00:16.00]光の中へ");
		assertEquals("", l.get(0).romaji());
		assertEquals("", l.get(1).romaji());
	}

	@Test
	void aLineWithNoStampOfItsOwnGetsNoneAndTheRestStillMatch() {
		Lyrics l = merged(MAIN, "[00:12.50]aoi sora o miagete\n[00:30.00]no line here");
		assertEquals("aoi sora o miagete", l.get(0).romaji());
		assertEquals("", l.get(1).romaji());
	}

	@Test
	void aStampJustOffStillMatchesButAFarOneDoesNot() {
		Lyrics near = merged(MAIN, "[00:12.60]aoi sora o miagete\n[00:16.10]hikari no naka e");
		assertEquals("aoi sora o miagete", near.get(0).romaji());
		assertEquals("hikari no naka e", near.get(1).romaji());
		Lyrics far = merged(MAIN, "[00:13.50]aoi sora o miagete\n[00:17.50]hikari no naka e");
		assertEquals("", far.get(0).romaji());
		assertEquals("", far.get(1).romaji());
	}

	@Test
	void oneRomajiLineGoesToOneMainLineOnly() {
		Lyrics l = merged("[00:10.00]あ\n[00:10.20]い", "[00:10.10]a i");
		assertEquals(1, l.lines().stream().filter(x -> !x.romaji().isEmpty()).count());
	}

	@Test
	void aStampOffByAFewMsGoesToTheNearerLineNotTheEarlierOne() {
		// catches: an earlier line taking a romaji stamped nearer to its neighbour (A at 10.00 took 10.20, 100 ms from B at 10.30)
		Lyrics l = merged("[00:10.00]あ\n[00:10.30]い", "[00:10.20]i");
		assertEquals("", l.get(0).romaji());
		assertEquals("i", l.get(1).romaji());
	}

	@Test
	void romajiThatIsNotTimedOrEmptyChangesNothing() {
		Lyrics plain = LrcParser.parseSynced(MAIN);
		assertTrue(plain.sameAs(LrcParser.withRomaji(plain, "")));
		assertTrue(plain.sameAs(LrcParser.withRomaji(plain, "just words, no stamps")));
		assertTrue(plain.sameAs(LrcParser.withRomaji(plain, "[ar:Someone]")));
		assertTrue(plain.sameAs(LrcParser.withRomaji(plain, "[00:12.50]\n[00:16.00]")));
	}

	@Test
	void lyricsWithAndWithoutRomajiAreNotTheSameLyrics() {
		assertFalse(LrcParser.parseSynced(MAIN).sameAs(merged(MAIN, ROMAJI)));
	}

	@Test
	void romajiLinesTakeTheSameOffsetAsTheMainOnes() {
		// both texts carry [offset:] the same way, so a shifted song keeps its romaji on the right lines
		Lyrics l = merged("[offset:500]\n" + MAIN, "[offset:500]\n" + ROMAJI);
		assertEquals("aoi sora o miagete", l.get(0).romaji());
	}

	// --- saved with the lyrics ---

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

	private static final Track SONG = new Track("Made Up Sky", "Made Up Band", "Made Up Album", 201_000, "", "spotify");

	@Test
	void theRomajiIsSavedWithTheLyricsAndComesBackFromTheFile() throws Exception {
		LyricsService first = new LyricsService(t -> new LrclibClient.Result(MAIN, null, false).withRomaji(ROMAJI), cache);
		try {
			first.load(SONG);
			waitFor(() -> first.state() == LyricsService.State.READY);
			assertEquals("aoi sora o miagete", first.lyrics().get(0).romaji());
		} finally {
			first.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		assertTrue(Files.readString(fileOf(SONG)).contains("aoi sora o miagete"), "the file keeps the romaji");
		AtomicInteger asks = new AtomicInteger();
		LyricsService second = new LyricsService(t -> {
			asks.incrementAndGet();
			throw new java.io.IOException("the saved file should be enough");
		}, cache);
		try {
			second.load(SONG);
			waitFor(() -> second.state() == LyricsService.State.READY);
			assertEquals("hikari no naka e", second.lyrics().get(1).romaji());
			assertEquals(0, asks.get());
		} finally {
			second.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	@Test
	void aFileSavedBeforeRomajiExistedStillLoadsWithNoRomaji() throws Exception {
		Files.writeString(fileOf(SONG), "{\"synced\":\"" + MAIN.replace("\n", "\\n") + "\",\"instrumental\":false,\"savedAt\":"
				+ System.currentTimeMillis() + ",\"v\":3,\"backup\":true}");
		LyricsService service = new LyricsService(t -> {
			throw new java.io.IOException("the saved file should be enough");
		}, cache);
		try {
			service.load(SONG);
			waitFor(() -> service.state() == LyricsService.State.READY);
			assertEquals(3, service.lyrics().lines().size());
			assertEquals("", service.lyrics().get(0).romaji());
		} finally {
			service.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}
}
