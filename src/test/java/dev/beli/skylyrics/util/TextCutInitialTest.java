package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TextCutInitialTest {
	@Test
	void hundredsOfCombiningMarksDrawOnlyTheBaseLetter() {
		assertEquals("a", TextCut.initial("a" + "́".repeat(300) + "bc"));
	}

	@Test
	void ordinaryFirstCharactersStayWhole() {
		assertEquals("é", TextCut.initial("  école"));
		assertEquals("👨‍👩‍👧‍👦", TextCut.initial("👨‍👩‍👧‍👦 x"));
		assertEquals("", TextCut.initial("   "));
	}

	@Test
	void baseCutKeepsASurrogatePair() {
		assertEquals("😀", TextCut.initial("😀" + "́".repeat(50)));
	}

	// red if an invisible mark in front of the first letter (Hebrew and Arabic titles often start with U+200E/U+200F) is taken as the initial
	@Test
	void invisibleMarksBeforeTheFirstLetterAreSkipped() {
		assertEquals("\u05E9", TextCut.initial("\u200E\u05E9\u05DC\u05D5\u05DD"));
		assertEquals("\u05E9", TextCut.first("\u200F \u202B\u05E9\u05DC\u05D5\u05DD"));
		assertEquals("h", TextCut.initial("\uFEFF\u200Bhello"));
		assertEquals("h", TextCut.initial("\u00A0hello"));
		assertEquals("", TextCut.initial("\u200E\u200B "));
	}
}
