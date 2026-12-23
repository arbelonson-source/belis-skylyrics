package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * A piece of a right-to-left line that has no Hebrew or Arabic letter of its own (an English word, a number) still takes
 * its trailing punctuation on the line's side, the left, as the whole line would show it: "שנה 2024, טובה" reads with
 * the comma left of 2024.
 */
class RtlLinePunctuationTest {
	private static String drawn(String piece, boolean lineRtl) {
		LyricsRenderer.Display d = LyricsRenderer.Display.of(piece, lineRtl);
		return new String(d.cps(), 0, d.cps().length);
	}

	@Test
	void aNumberWithACommaInAHebrewLineHasTheCommaOnTheLeft() {
		assertEquals(",2024", drawn("2024,", true));
		assertEquals(",2024", TopBarWords.shown("2024,", true));
	}

	@Test
	void anEnglishWordWithPunctuationInAHebrewLineHasItOnTheLeft() {
		assertEquals("!Hi", drawn("Hi!", true));
		// Each drawn letter still points at its own letter in the text, so the karaoke fill stays on it
		assertArrayEquals(new int[] {2, 0, 1}, LyricsRenderer.Display.of("Hi!", true).logical());
	}

	@Test
	void theSameWordsInALeftToRightLineStayAsTheyAre() {
		assertEquals("2024,", drawn("2024,", false));
		assertEquals("Hi!", drawn("Hi!", false));
	}

	@Test
	void plainEnglishWordsAndNumbersInAHebrewLineStayInTheirOwnOrder() {
		assertEquals("hello", drawn("hello", true));
		assertEquals("Hi there", drawn("Hi there", true));
		assertEquals("2024", drawn("2024", true));
		assertEquals("", drawn("", true));
		assertArrayEquals(new int[] {0, 1, 2, 3, 4}, LyricsRenderer.Display.of("hello", true).logical());
	}
}
