package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;
import org.junit.jupiter.api.Test;

/**
 * "Enhanced" LRC gives every word its own stamp ({@code <mm:ss.xx>}). A line with them is swept word by word at those
 * stamps in every layout (World, Lines and its Type animation, the top bar), not spread over the line by letter count,
 * so a held word stays lit while it is held and a fast word comes when it is sung. Made-up words only.
 */
class WordStampTimingTest {
	/** "Hello " is held for three seconds, then "world" comes; the next line is at 15 s. */
	private static final Lyrics HELD = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n[00:15.00]Next made up line\n");
	private static final long LEAD = LyricsRenderer.LEAD_MS;
	private static final int TOTAL = "Hello world".length();

	@Test
	void worldThrowsTheSecondWordAtItsOwnStamp() {
		float before = LyricsRenderer.sungChars(HELD, 0, 12_900 + LEAD, TOTAL);
		assertTrue(before <= 6, "\"world\" isn't out before 13 s: " + before + " letters sung at 12.9 s");
		assertTrue(before >= 5, "\"Hello\" is out by then: " + before);
		float after = LyricsRenderer.sungChars(HELD, 0, 13_400 + LEAD, TOTAL);
		assertTrue(after > 6, "\"world\" comes once its stamp is passed: " + after);
		assertTrue(LyricsRenderer.sungChars(HELD, 0, 15_000 - LEAD + LEAD, TOTAL) >= TOTAL, "all out before the next line takes over");
	}

	@Test
	void linesAndTypeSweepByTheStamps() {
		float share = LyricsRenderer.linesSung(HELD, 0, 12_900 + LEAD);
		assertTrue(share * TOTAL <= 6, "the Lines fill hasn't reached \"world\" at 12.9 s: " + share * TOTAL);
		assertTrue(LyricsRenderer.linesSung(HELD, 0, 11_500 + LEAD) * TOTAL < 6, "\"Hello\" is lit over its three seconds");
		assertTrue(LyricsRenderer.linesSung(HELD, 0, 13_500 + LEAD) * TOTAL > 6);
	}

	@Test
	void theTopBarSweepsByTheStamps() {
		assertTrue(NowPlayingHud.barThrough(HELD, 0, 12_900 + LEAD) * TOTAL <= 6);
		assertTrue(NowPlayingHud.barThrough(HELD, 0, 13_500 + LEAD) * TOTAL > 6);
	}

	@Test
	void theLastWordGetsItsTime() {
		// "world" starts at 13 s: the line isn't over by letter count (10 s + 1 s + 11 x 220 ms = 13.42 s) but runs on to the next line
		assertTrue(HELD.sungEnd(0) > 13_420, "sung end " + HELD.sungEnd(0));
		assertTrue(HELD.sungEnd(0) <= 15_000);
	}

	/** A fast word right after the stamp is out at once, ahead of where letter count would have it. */
	@Test
	void aFastWordComesAtOnce() {
		Lyrics fast = LrcParser.parseSynced("[00:10.00]<00:10.00>Go <00:10.20>now <00:10.40>and then <00:12.80>stay\n[00:16.00]Next made up line\n");
		// At 10.6 s "and" has been reached (7 letters of 20 before it), by letter count only ~2
		assertTrue(LyricsRenderer.linesSung(fast, 0, 10_600 + LEAD) * "Go now and then stay".length() >= 7);
	}

	/** Lines without word stamps are timed as before, by letter count over the line. */
	@Test
	void linesWithoutStampsDontChange() {
		Lyrics plain = LrcParser.parseSynced("[00:10.00]Hello world\n[00:15.00]Next made up line\n");
		long start = 10_000, end = plain.sungEnd(0);
		assertEquals(10_000 + 1_000 + 220L * TOTAL, end);
		for (long t = 9_000; t <= 16_000; t += 100) {
			assertEquals(LyricsRenderer.progress(t - LEAD, start, end), LyricsRenderer.linesSung(plain, 0, t), 1e-6f, "at " + t);
		}
	}
}
