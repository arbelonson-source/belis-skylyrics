package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/**
 * Right-to-left lyric files (Hebrew, Arabic, Persian) are often written or copied with a direction mark or an embedding
 * in front of every line, stamp and all, and pages copied from the web put no-break spaces where plain ones were. Those
 * invisible characters must not cost a line, a stamp or a pause.
 */
class LrcDirectionMarkTest {
	private static final String HEBREW = "שלום עולם";

	private static String dump(Lyrics l) {
		StringBuilder b = new StringBuilder();
		for (LyricLine x : l.lines()) {
			b.append(x.timeMs()).append('=').append(x.text()).append('|');
		}
		return b.toString();
	}

	private static String hex(String s) {
		return s.codePoints().mapToObj(Integer::toHexString).collect(Collectors.joining(" "));
	}

	@Test
	void aDirectionMarkInFrontOfTheStampKeepsTheLine() {
		// RLM, LRM, the Arabic letter mark, a right-to-left embedding and isolate, and a mark followed by an embedding
		for (String mark : new String[] {"‏", "‎", "؜", "‫", "⁧", "‏‫"}) {
			Lyrics l = LrcParser.parseSynced(mark + "[00:05.00]" + HEBREW + "\n" + mark + "[00:09.00]next");
			assertEquals("5000=" + HEBREW + "|9000=next|", dump(l), hex(mark));
		}
	}

	@Test
	void aNoBreakZeroWidthOrDirectionCharacterBetweenARepeatedLinesStampsKeepsEveryStamp() {
		for (String gap : new String[] {" ", " ", " ", "​", "⁠", "﻿", "‏", "   "}) {
			Lyrics l = LrcParser.parseSynced("[00:05.00]" + gap + "[00:30.00]chorus words\n[00:10.00]verse");
			assertEquals("5000=chorus words|10000=verse|30000=chorus words|", dump(l), hex(gap));
		}
	}

	@Test
	void aLineOfOnlyMarksOrOfAMarkedPauseMarkerIsAPause() {
		for (String line : new String[] {"‏", "‎‎", "؜", "‏♪", "♪‏", "‏♪ ♪‏",
				"‎(Instrumental)", "‏(Guitar Solo)", "‏[Chorus]"}) {
			Lyrics l = LrcParser.parseSynced("[00:01.00]sing\n[00:05.00]" + line + "\n[00:09.00]more");
			assertEquals("1000=sing|5000=|9000=more|", dump(l), hex(line));
		}
	}

	@Test
	void aMarkOnlyLineOnItsTranslationsStampLeavesNoStraySlash() {
		// It was joined with the words like a sung line, and the sky showed "/ Hello" or "Hello /"
		assertEquals("10000=Hello|12000=next|", dump(LrcParser.parseSynced("[00:10.00]‏\n[00:10.00]Hello\n[00:12.00]next")));
		assertEquals("10000=Hello|12000=next|", dump(LrcParser.parseSynced("[00:10.00]Hello\n[00:10.00]‏\n[00:12.00]next")));
	}

	@Test
	void aFileOfOnlyMarkedPausesIsInstrumental() {
		assertSame(Lyrics.INSTRUMENTAL, LrcParser.parseSynced("[00:00.00]‏\n[00:30.00]‏♪\n[01:00.00]‏"));
	}

	@Test
	void plainLinesOfOnlyMarksArePausesToo() {
		Lyrics l = LrcParser.parsePlain("‏\nfirst line\n‏\nsecond line\n‏♪", 60_000);
		// At either end an empty pause goes, as a blank line does; in the middle it is a pause
		assertEquals(3, l.lines().size(), dump(l));
		assertEquals("first line", l.get(0).text());
		assertTrue(l.get(1).isBreak());
		assertEquals("second line", l.get(2).text());
	}

	@Test
	void marksInsideSungLinesStay() {
		String line = "‏" + HEBREW + " ♪‏";
		assertEquals("1000=" + line + "|", dump(LrcParser.parseSynced("‏[00:01.00]" + line)));
		assertEquals("1000=a‍b ‎c|", dump(LrcParser.parseSynced("[00:01.00]a‍b ‎c")));
	}
}
