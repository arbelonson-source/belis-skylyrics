package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * A lyrics site may send a reply of several MB (the local reader stops at 1 MB). Parsing 5 MB of whatever shape must
 * take a fraction of a second, since it runs on the lyrics worker while the song plays.
 */
class LrcBigFileTest {
	private static final int SIZE = 5 * 1024 * 1024;
	// 5 MB took 100-950 ms in the worst shapes before lines were read lazily and cut; now 5-220 ms on a slow laptop, and
	// up to ~650 ms on a busy GitHub Mac runner, so the guard is set for those machines (the old code took seconds there)
	private static final long LIMIT_MS = 2_000;

	private static String repeatTo(String unit, int size) {
		return unit.repeat(size / unit.length() + 1).substring(0, size);
	}

	private static String stamped(int size) {
		StringBuilder b = new StringBuilder(size + 64);
		for (int i = 0; b.length() < size; i++) {
			b.append(String.format(Locale.ROOT, "[%02d:%02d.%02d]la la la la %d\n", i / 3600 % 100, i / 60 % 60, i % 60, i));
		}
		return b.toString();
	}

	private static void within(String what, Supplier<String> text) {
		String s = text.get();
		LrcParser.parseSynced(s.substring(0, Math.min(s.length(), 200_000))); // warm up the regexes
		// The fastest of three: one pause of a busy runner (a collection, another job) made one shape take 2148 ms on a
		// GitHub Mac runner that usually needs 650; slow code is slow every time, so this still catches it
		long ms = Long.MAX_VALUE;
		for (int run = 0; run < 3 && ms >= LIMIT_MS / 4; run++) {
			long start = System.nanoTime();
			LrcParser.parseSynced(s);
			ms = Math.min(ms, (System.nanoTime() - start) / 1_000_000);
		}
		System.out.println("5 MB " + what + ": " + ms + " ms (fastest run)");
		assertTrue(ms < LIMIT_MS, what + " took " + ms + " ms");
	}

	@Test
	void stampedLines() {
		within("stamped lines", () -> stamped(SIZE));
	}

	@Test
	void stampedLinesWithCrlf() {
		within("stamped lines, CRLF", () -> stamped(SIZE).replace("\n", "\r\n"));
	}

	@Test
	void linesWithoutStamps() {
		within("lines without stamps", () -> repeatTo("just some words, no stamp here\n", SIZE));
	}

	@Test
	void blankLines() {
		within("blank lines", () -> "[00:01.00]a\n" + repeatTo("\r\n", SIZE));
	}

	@Test
	void oneLongLine() {
		within("one long line", () -> "[00:01.00]" + repeatTo("word ", SIZE));
	}

	@Test
	void oneLineOfStamps() {
		within("one line of stamps", () -> repeatTo("[00:01.00]", SIZE) + "words");
	}

	@Test
	void oneLineOfWordStamps() {
		within("one line of word stamps", () -> "[00:01.00]" + repeatTo("<00:01.00>ab", SIZE));
	}

	@Test
	void oneLineOfBrackets() {
		within("one line of brackets", () -> "[00:01.00]" + repeatTo("[x] [00:", SIZE));
	}

	@Test
	void manyStampsOnManyLines() {
		within("many stamps on many lines", () -> repeatTo("[00:01.00][00:02.00][00:03.00][00:04.00]x\n", SIZE));
	}

	@Test
	void manyOffsetLines() {
		within("offset lines", () -> repeatTo("[offset:+100]\n", SIZE) + "[00:01.00]a");
	}

	@Test
	void everyLineAtOneStamp() {
		within("every line at one stamp", () -> repeatTo("[00:00.00]line of words\n", SIZE));
	}

	@Test
	void fullWidthBrackets() {
		within("full width brackets", () -> repeatTo("［00：01．00］words\n", SIZE));
	}
}
