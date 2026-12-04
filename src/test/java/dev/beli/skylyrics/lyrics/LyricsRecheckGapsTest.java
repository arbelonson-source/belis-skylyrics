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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * The second look at a saved answer (Romaji for a NetEase file, an aged plain-only file): what the file and the shown lyrics
 * do when the site has nothing, or only a stand-in, or when the main site must not be asked at all. All lyrics are made up.
 */
class LyricsRecheckGapsTest {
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

	private void saveOldNetease() throws Exception {
		Files.writeString(fileOf(SONG), "{\"synced\":\"" + MAIN.replace("\n", "\\n") + "\",\"instrumental\":false,\"savedAt\":"
				+ System.currentTimeMillis() + ",\"v\":3,\"backup\":true}");
	}

	private LyricsService play(LyricsSource source) throws Exception {
		LyricsService s = new LyricsService(source, cache, n -> 1, () -> true, 0, new AtomicBoolean(true)::get);
		s.load(SONG);
		waitFor(() -> s.state() == LyricsService.State.READY);
		return s;
	}

	private static void drain(LyricsService s) throws Exception {
		s.awaitIdle(10, TimeUnit.SECONDS);
		s.shutdownAndWait(10, TimeUnit.SECONDS);
	}

	@Test
	void neteaseNowHavingNoLyricsKeepsTheSavedOnesAndIsNotAskedAgain() throws Exception {
		saveOldNetease();
		AtomicInteger asks = new AtomicInteger();
		LyricsService first = play(t -> {
			asks.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		});
		drain(first);
		assertEquals(3, first.lyrics().lines().size(), "the saved lyrics stay on show");
		assertTrue(Files.readString(fileOf(SONG)).contains("\"romajiAsked\":true"), "the file is marked as asked");
		assertTrue(Files.readString(fileOf(SONG)).contains("あおいそらをみあげて"), "and keeps its lyrics");
		LyricsService second = play(t -> {
			asks.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		});
		drain(second);
		assertEquals(1, asks.get(), "asked once, not on every play");
	}

	@Test
	void aStandInAnswerFromNeteaseLeavesTheFileAloneSoALaterPlayAsksAgain() throws Exception {
		saveOldNetease();
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = play(t -> {
			asks.incrementAndGet();
			return new LrclibClient.Result(ROMAJI, null, false, true, true);
		});
		drain(s);
		assertEquals(1, asks.get());
		assertFalse(Files.readString(fileOf(SONG)).contains("romajiAsked"), "a stand-in is not an answer");
		assertEquals("あおいそらをみあげて", s.lyrics().get(0).text(), "the saved lyrics stay on show");
	}

	@Test
	void theRomajiLookAsksOnlyNeteaseNeverTheMainSite() throws Exception {
		saveOldNetease();
		AtomicInteger main = new AtomicInteger();
		AtomicInteger backup = new AtomicInteger();
		LyricsService s = play(new FallbackSource(t -> {
			main.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		}, t -> {
			backup.incrementAndGet();
			return new LrclibClient.Result(MAIN, null, false).withRomaji(ROMAJI).asFromBackup();
		}));
		waitFor(() -> !s.lyrics().get(0).romaji().isEmpty());
		drain(s);
		assertEquals(0, main.get(), "the saved lyrics are NetEase's: only NetEase can have their romaji");
		assertEquals(1, backup.get());
	}

	@Test
	void anAgedPlainOnlyFileKeepsItsLyricsWhenTheAnswerIsOnlyAStandIn() throws Exception {
		long eightDays = 8L * 24 * 60 * 60 * 1000;
		long savedAt = System.currentTimeMillis() - eightDays;
		Files.writeString(fileOf(SONG), "{\"plain\":\"Made up first\\nMade up second\",\"instrumental\":false,\"savedAt\":" + savedAt + ",\"v\":3}");
		AtomicInteger asks = new AtomicInteger();
		LyricsService s = play(t -> {
			asks.incrementAndGet();
			return new LrclibClient.Result(MAIN, null, false, true, true);
		});
		waitFor(() -> asks.get() >= 1);
		drain(s);
		assertEquals("Made up first", s.lyrics().get(0).text(), "the stand-in is not shown over the saved lyrics");
		assertTrue(Files.readString(fileOf(SONG)).contains("\"savedAt\":" + savedAt), "the file keeps its age, so the next play asks again");
	}
}
