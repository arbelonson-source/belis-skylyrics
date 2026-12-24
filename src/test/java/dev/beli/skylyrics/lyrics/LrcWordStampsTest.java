package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The word stamps of "enhanced" LRC ({@code <mm:ss.xx>} before a word) are kept on the line, each at the letter its word
 * starts, so the layouts can light each word at its own moment. Made-up words only.
 */
class LrcWordStampsTest {
	private static String stamps(LyricLine line) {
		StringBuilder b = new StringBuilder();
		for (int k = 0; k < line.wordStamps(); k++) {
			b.append(line.wordStart(k)).append('@').append(line.wordTime(k)).append(' ');
		}
		return b.append("end ").append(line.wordsEnd()).toString();
	}

	@Test
	void eachStampIsKeptAtItsWord() {
		LyricLine line = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n[00:15.00]Next").get(0);
		assertEquals("Hello world", line.text());
		assertEquals("0@10000 6@13000 end -1", stamps(line));
	}

	@Test
	void syllablesSpacesAndAnEndStamp() {
		LyricLine line = LrcParser.parseSynced("[00:01.00]<00:01.00>Hel<00:01.20>lo <00:01.50>bright <00:02.00>world<00:02.50>\n[00:04.00]next").get(0);
		assertEquals("Hello bright world", line.text());
		assertEquals("0@1000 3@1200 6@1500 13@2000 end 2500", stamps(line));
		// Spaces of any kind around a stamp collapse, as in the text
		LyricLine spaced = LrcParser.parseSynced("[00:05.00] <00:05.00> neon lights <00:06.00> glow​").get(0);
		assertEquals("neon lights glow", spaced.text());
		assertEquals("0@5000 12@6000 end -1", stamps(spaced));
	}

	@Test
	void aLeadingPartTagIsLeftOut() {
		LyricLine line = LrcParser.parseSynced("[00:10.00][Chorus] <00:10.00>Hello <00:11.00>world").get(0);
		assertEquals("Hello world", line.text());
		assertEquals("0@10000 6@11000 end -1", stamps(line));
	}

	@Test
	void aLineWithoutALineStamp() {
		LyricLine line = LrcParser.parseSynced("<00:12.34>Hello <00:12.80>world").get(0);
		assertEquals(12_340, line.timeMs());
		assertEquals("0@12340 6@12800 end -1", stamps(line));
	}

	@Test
	void anOffsetMovesTheWordStampsToo() {
		LyricLine line = LrcParser.parseSynced("[offset:+500]\n[00:10.00]<00:10.00>Hello <00:13.00>world").get(0);
		assertEquals(9_500, line.timeMs());
		assertEquals("0@9500 6@12500 end -1", stamps(line));
	}

	@Test
	void aRepeatedLineHasItsStampsMovedAlong() {
		Lyrics lyrics = LrcParser.parseSynced("[00:10.00][00:40.00]<00:10.00>Hello <00:11.00>world\n[00:20.00]Other\n");
		assertEquals("0@10000 6@11000 end -1", stamps(lyrics.get(0)));
		assertEquals("0@40000 6@41000 end -1", stamps(lyrics.get(2)));
	}

	/** The word stamps were written for the line's second stamp: they belong to that copy, and move along to the first. */
	@Test
	void aRepeatedLineKeepsItsStampsWhenTheyAreForALaterStamp() {
		Lyrics lyrics = LrcParser.parseSynced("[00:30.00][00:10.00]<00:10.00>Again <00:10.80>and again\n[00:40.00]End\n");
		assertEquals("0@10000 6@10800 end -1", stamps(lyrics.get(0)));
		assertEquals("0@30000 6@30800 end -1", stamps(lyrics.get(1)));
		assertTrue(lyrics.wordTimed(0), "the copy the stamps were written for is timed by them");
		assertTrue(lyrics.wordTimed(1), "the other copy too");
	}

	@Test
	void aJoinedLineKeepsTheOriginalsStamps() {
		Lyrics lyrics = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n[00:10.00]Kyzzy jux\n[00:15.00]Next\n");
		LyricLine line = lyrics.get(0);
		assertEquals("Hello world / Kyzzy jux", line.text());
		assertEquals("Hello world", line.sungText());
		assertEquals("0@10000 6@13000 end -1", stamps(line));
		assertTrue(lyrics.wordTimed(0));
		// Romaji matched in keeps them too
		assertEquals(stamps(line), stamps(LrcParser.withRomaji(lyrics, "[00:10.00]Haro waarudo\n").get(0)));
	}

	@Test
	void linesWithoutWordStampsHaveNone() {
		Lyrics lyrics = LrcParser.parseSynced("[00:10.00]Hello world\n[00:15.00]Next\n");
		assertEquals(0, lyrics.get(0).wordStamps());
		assertFalse(lyrics.wordTimed(0));
		assertEquals(new LyricLine(10_000, "Hello world"), lyrics.get(0));
	}

	@Test
	void changedWordTimingIsNotTheSameLyrics() {
		Lyrics a = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n");
		Lyrics b = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:12.00>world\n");
		assertNotEquals(a.get(0), b.get(0));
		assertFalse(a.sameAs(b));
		assertTrue(a.sameAs(LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n")));
	}

	/** Stamps far outside the line (written for another line, or counted from zero) are not used: letter count is. */
	@Test
	void brokenStampsFallBackToLetterCount() {
		Lyrics lyrics = LrcParser.parseSynced("[01:10.00]<00:00.00>Hello <00:03.00>world\n[01:15.00]Next\n");
		assertFalse(lyrics.wordTimed(0));
		Lyrics plain = LrcParser.parseSynced("[01:10.00]Hello world\n[01:15.00]Next\n");
		assertEquals(plain.sungEnd(0), lyrics.sungEnd(0));
		for (long t = 69_000; t < 76_000; t += 250) {
			assertEquals(plain.sungShare(0, t), lyrics.sungShare(0, t), 1e-6f);
		}
	}

	@Test
	void sungShareFollowsTheStamps() {
		Lyrics lyrics = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n[00:15.00]Next\n");
		assertEquals(0f, lyrics.sungShare(0, 10_000), 1e-6f);
		assertEquals(3 / 11f, lyrics.sungShare(0, 11_500), 1e-6f, "\"Hello \" over its three seconds");
		assertEquals(6 / 11f, lyrics.sungShare(0, 13_000), 1e-6f);
		assertEquals(15_000, lyrics.sungEnd(0), "\"world\" runs on to the next line (slow singing of it would take till 15.1 s)");
		assertEquals(1f, lyrics.sungShare(0, 15_000), 1e-6f);
	}

	/** Arc asks when a word's first letter is reached: the inverse, at the word's own stamp. */
	@Test
	void sungAtIsTheWordsStamp() {
		Lyrics lyrics = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:13.00>world\n[00:15.00]Next\n");
		assertEquals(10_000, lyrics.sungAt(0, 0, 11));
		assertEquals(13_000, lyrics.sungAt(0, 6, 11));
		assertEquals(15_000, lyrics.sungAt(0, 11, 11));
		// Without stamps: spread by letters, as Arc always did
		Lyrics plain = LrcParser.parseSynced("[00:10.00]Hello world\n[00:15.00]Next\n");
		long end = plain.sungEnd(0);
		assertEquals(10_000 + (end - 10_000) * 6 / 11, plain.sungAt(0, 6, 11));
	}

	/** Two stamps before one word ("<a> <b>word"): the one right before the word is its own. */
	@Test
	void theStampRightBeforeAWordIsItsOwn() {
		LyricLine line = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello<00:10.50> <00:11.00>world\n[00:15.00]Next").get(0);
		assertEquals("0@10000 5@10500 6@11000 end -1", stamps(line));
		LyricLine twice = LrcParser.parseSynced("[00:10.00]<00:10.00>Hello <00:10.50> <00:11.00>world\n[00:15.00]Next").get(0);
		assertEquals("0@10000 6@11000 end -1", stamps(twice));
	}
}
