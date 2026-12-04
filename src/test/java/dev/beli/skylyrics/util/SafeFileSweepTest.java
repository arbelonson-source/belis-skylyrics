package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Gaps a mutation sweep found in SafeFile: what a player's save, damaged-file copy and clean-up depend on. */
class SafeFileSweepTest {
	@TempDir
	Path dir;

	@Test
	void theRetryCountsAreWhatTheComments_Promise() {
		assertEquals(6, SafeFile.TRIES);
		assertEquals(3, SafeFile.READ_TRIES);
		assertTrue(SafeFile.PAUSE_MS > 0 && SafeFile.READ_PAUSE_MS > 0, "a lock needs a pause to let go");
		assertTrue(SafeFile.MAX_SETTINGS_FILE > 1_500_000, "the worst settings file the game can write must still load");
		assertTrue(SafeFile.MAX_SMALL_FILE >= 500_000);
	}

	@Test
	void aMissingFileIsNotRetried() {
		AtomicInteger calls = new AtomicInteger();
		assertThrows(NoSuchFileException.class, () -> SafeFile.readText(dir.resolve("x"), f -> {
			calls.incrementAndGet();
			throw new NoSuchFileException(f.toString());
		}, 3, 0));
		assertEquals(1, calls.get());
	}

	@Test
	void aLockedReadIsTriedAllTheTimesThenFails() {
		AtomicInteger calls = new AtomicInteger();
		assertThrows(IOException.class, () -> SafeFile.readText(dir.resolve("x"), f -> {
			calls.incrementAndGet();
			throw new IOException("locked");
		}, 3, 0));
		assertEquals(3, calls.get());
	}

	@Test
	void noTriesStillFailsInsteadOfAnswering() {
		assertThrows(IOException.class, () -> SafeFile.readText(dir.resolve("x"), f -> "text", 0, 0));
		assertThrows(IOException.class, () -> SafeFile.remove(dir.resolve("x"), f -> true, 0, 0));
		assertThrows(IOException.class, () -> SafeFile.replace(dir.resolve("a"), dir.resolve("b"), (a, b, o) -> { }, 0, 0));
	}

	@Test
	void aNameWithAccentsAndMusicNotesReadsBackAsWritten() throws IOException {
		Path f = dir.resolve("t.json");
		String text = "{\"song\":\"Café ♪ 日本語\"}";
		Files.write(f, text.getBytes(StandardCharsets.UTF_8));
		assertEquals(text, SafeFile.readText(f));
		Path tmp = Files.createFile(dir.resolve("t.tmp"));
		SafeFile.writeDurably(tmp, text, false);
		assertEquals(text, Files.readString(tmp, StandardCharsets.UTF_8));
	}

	@Test
	void aShorterTextReplacesALongerOneWithoutLeftoverBytes() throws IOException {
		Path tmp = Files.writeString(dir.resolve("t.tmp"), "a much longer old text that must not survive");
		SafeFile.writeDurably(tmp, "short");
		assertEquals("short", Files.readString(tmp));
	}

	private Path[] bads(Path f, int n) throws IOException {
		Path[] out = new Path[n];
		for (int i = 0; i < n; i++) {
			out[i] = f.resolveSibling(f.getFileName() + (i == 0 ? ".bad" : ".bad." + i));
			Files.writeString(out[i], "old" + i);
		}
		return out;
	}

	@Test
	void theNinthExtraNameIsStillFree() throws IOException {
		Path f = Files.writeString(dir.resolve("c.json"), "now");
		bads(f, 9); // .bad and .bad.1 to .bad.8
		Path moved = SafeFile.moveAside(f);
		assertEquals(dir.resolve("c.json.bad.9"), moved);
		assertFalse(Files.exists(f), "moved, not copied");
		assertEquals("now", Files.readString(moved));
	}

	@Test
	void whenAllTenNamesAreTakenMoveAsideFailsAndKeepsTheFile() throws IOException {
		Path f = Files.writeString(dir.resolve("c.json"), "now");
		bads(f, 10);
		assertThrows(IOException.class, () -> SafeFile.moveAside(f));
		assertEquals("now", Files.readString(f));
		assertEquals("old0", Files.readString(dir.resolve("c.json.bad")));
	}

	@Test
	void allTenTakenReplacesTheOldestIncludingThePlainBad() throws IOException {
		Path f = Files.writeString(dir.resolve("c.json"), "now");
		Path[] b = bads(f, 10);
		for (int i = 0; i < 10; i++) {
			Files.setLastModifiedTime(b[i], FileTime.fromMillis(1_000_000L + (i == 0 ? 0 : 1000L * i)));
		}
		Path kept = SafeFile.keepBad(f);
		assertEquals(b[0], kept, "the oldest is .bad itself");
		assertEquals("now", Files.readString(b[0]));
		for (int i = 1; i < 10; i++) {
			assertEquals("old" + i, Files.readString(b[i]));
		}
	}

	@Test
	void anIdenticalCopyAsTheLastNameIsReusedNotCopiedAgain() throws IOException {
		Path f = Files.writeString(dir.resolve("c.json"), "now");
		Path nine = dir.resolve("c.json.bad.9");
		Files.writeString(nine, "now");
		assertEquals(nine, SafeFile.keepBad(f));
		assertFalse(Files.exists(dir.resolve("c.json.bad")));
	}

	@Test
	void aCopyOfTheSameSizeButOtherBytesIsNotTakenForTheFile() throws IOException {
		Path f = Files.writeString(dir.resolve("c.json"), "now");
		Files.writeString(dir.resolve("c.json.bad"), "NOW");
		Path kept = SafeFile.keepBad(f);
		assertEquals(dir.resolve("c.json.bad.1"), kept);
		assertEquals("NOW", Files.readString(dir.resolve("c.json.bad")));
		assertEquals("now", Files.readString(kept));
	}

	@Test
	void theSizeLimitIsExclusiveAndAMissingFileIsNotTooBig() throws IOException {
		Path f = Files.write(dir.resolve("s"), new byte[10]);
		assertFalse(SafeFile.tooBig(f, 10));
		assertTrue(SafeFile.tooBig(f, 9));
		assertFalse(SafeFile.tooBig(dir.resolve("nothing"), 0), "a file that can't be sized is left to the read to explain");
		assertFalse(SafeFile.tooBig(f), "a few bytes is nowhere near the default limit");
	}

	@Test
	void aLinkThroughALinkedFolderGivesTheRealFolder() throws IOException {
		Path real = Files.createDirectories(dir.resolve("real"));
		Path folderLink = dir.resolve("folderLink");
		Path link = dir.resolve("game").resolve("heard.json");
		try {
			Files.createSymbolicLink(folderLink, real);
			Files.createDirectories(link.getParent());
			Files.createSymbolicLink(link, folderLink.resolve("heard.json"));
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no symbolic links here: " + e);
		}
		assertEquals(real.toRealPath().resolve("heard.json"), SafeFile.writeTarget(link));
	}

	@Test
	void growingPausesBetweenTries() throws IOException {
		// a pause is never shorter than asked, so the sum of the gaps has a floor: 20 + 40 + 80 ms
		List<Long> times = new ArrayList<>();
		Path tmp = Files.writeString(dir.resolve("a.tmp"), "x");
		assertThrows(IOException.class, () -> SafeFile.replace(tmp, dir.resolve("a"), (a, b, o) -> {
			times.add(System.nanoTime());
			throw new IOException("locked");
		}, 4, 20));
		assertEquals(4, times.size());
		assertTrue(times.get(1) - times.get(0) >= 20_000_000L);
		assertTrue(times.get(2) - times.get(1) >= 40_000_000L);
		assertTrue(times.get(3) - times.get(2) >= 80_000_000L);
		assertFalse(Files.exists(tmp), "the temp file is cleaned up after giving up");
		List<Long> removes = new ArrayList<>();
		assertThrows(IOException.class, () -> SafeFile.remove(dir.resolve("r"), f -> {
			removes.add(System.nanoTime());
			throw new IOException("held");
		}, 4, 20));
		assertEquals(4, removes.size());
		assertTrue(removes.get(2) - removes.get(1) >= 40_000_000L);
		assertTrue(removes.get(3) - removes.get(2) >= 80_000_000L);
	}

	@Test
	void aFileSystemWithoutAtomicMovesStillSavesOnTheFirstAndOnlyTry() throws IOException {
		Path tmp = Files.writeString(dir.resolve("a.tmp"), "new");
		Path target = Files.writeString(dir.resolve("a"), "old");
		List<String> seen = new ArrayList<>();
		SafeFile.replace(tmp, target, (from, to, options) -> {
			seen.add(options.length + "");
			if (options.length == 2) {
				throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "no");
			}
			Files.move(from, to, options);
		}, 1, 0);
		assertEquals(List.of("2", "1"), seen);
		assertEquals("new", Files.readString(target));
	}

	@Test
	void theFallbackMoveStillReplacesAnExistingFile() throws IOException {
		Path tmp = Files.writeString(dir.resolve("a.tmp"), "new");
		Path target = Files.writeString(dir.resolve("a"), "old");
		SafeFile.replace(tmp, target, (from, to, options) -> {
			if (options.length == 2) {
				throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "no");
			}
			Files.move(from, to, options);
		}, 3, 0);
		assertEquals("new", Files.readString(target));
		assertFalse(Files.exists(tmp));
	}

	@Test
	void aFallbackThatKeepsFailingGivesUpAfterTheTriesAndCleansTheTemp() throws IOException {
		Path tmp = Files.writeString(dir.resolve("a.tmp"), "new");
		AtomicInteger calls = new AtomicInteger();
		assertThrows(AtomicMoveNotSupportedException.class, () -> SafeFile.replace(tmp, dir.resolve("a"), (from, to, options) -> {
			calls.incrementAndGet();
			throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "no");
		}, 2, 0));
		assertEquals(3, calls.get(), "one atomic probe, then two real tries");
		assertFalse(Files.exists(tmp));
	}
}
