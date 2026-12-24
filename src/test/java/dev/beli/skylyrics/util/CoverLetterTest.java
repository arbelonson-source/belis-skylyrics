package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The library's coloured stand-in, shown while a cover loads, carries the title's first letter. It used to take the
 * first character after spaces whatever it was, so a title starting with a bracket, a quote or "#" showed only that
 * mark, and upper-casing turned "ß" into two letters, "SS". The titles below are made up.
 */
class CoverLetterTest {
	@Test
	void skipsBracketsQuotesAndSigns() {
		assertEquals("I", TextCut.coverLetter("(I Wish) Made Up Song"));
		assertEquals("T", TextCut.coverLetter("'til The Sun Goes"));
		assertEquals("T", TextCut.coverLetter("“Tiny Lights”"));
		assertEquals("A", TextCut.coverLetter("...and Then Some"));
		assertEquals("S", TextCut.coverLetter("[Side B] Song"));
		assertEquals("O", TextCut.coverLetter("¿Onde Vamos?"));
		assertEquals("P", TextCut.coverLetter("+plus"));
	}

	/** A number is part of the name people read ("#1 Crush" reads as "number one"), so the stand-in shows it. */
	@Test
	void keepsTheFirstDigit() {
		assertEquals("1", TextCut.coverLetter("#1 Made Up"));
		assertEquals("9", TextCut.coverLetter("$9 Dream"));
		assertEquals("5", TextCut.coverLetter("50 Ways"));
	}

	@Test
	void sharpSStaysOneLetter() {
		assertEquals("ß", TextCut.coverLetter("ßtraße"));
		assertEquals("ǅ", TextCut.coverLetter("ǆungla"), "a two-letter ligature becomes its title-case form, still one character");
		assertEquals("É", TextCut.coverLetter("  école"));
		assertEquals("I", TextCut.coverLetter("istanbul"), "the same for every language setting");
		assertEquals("\uFB01", TextCut.coverLetter("\uFB01re"), "the fi ligature has no one-letter capital, so it stays as it is");
	}

	/** Pictures are what the title starts with, so they stay: an emoji, a flag, a music note. */
	@Test
	void keepsEmojiAndOtherPictures() {
		assertEquals("😀", TextCut.coverLetter("😀 Happy"));
		assertEquals("🇮🇱", TextCut.coverLetter("🇮🇱 Home"));
		assertEquals("★", TextCut.coverLetter("★ Star"));
		assertEquals("#\uFE0F\u20E3", TextCut.coverLetter("#\uFE0F\u20E3 Keycap"), "a keycap is a picture, not a \"#\"");
	}

	@Test
	void letterAfterTheMarksKeepsItsAccents() {
		assertEquals("É", TextCut.coverLetter("(été)"));
		assertEquals("ש", TextCut.coverLetter("‎(שלום)"));
	}

	/** Nothing but marks: empty, so the library draws its "♪". */
	@Test
	void onlyMarksGiveNothing() {
		assertEquals("", TextCut.coverLetter("?!"));
		assertEquals("", TextCut.coverLetter("..."));
		assertEquals("", TextCut.coverLetter("  "));
		assertEquals("", TextCut.coverLetter(""));
	}
}
