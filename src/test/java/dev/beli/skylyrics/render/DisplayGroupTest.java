package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Per-letter effects (karaoke fill, typing in, dissolving) go by character, so a mark is never shown apart from its letter. */
class DisplayGroupTest {
	@Test
	void thaiMarksShareTheirLettersGroup() {
		LyricsRenderer.Display d = LyricsRenderer.Display.of("ที่นี่");
		assertArrayEquals(new int[] {0, 0, 0, 3, 3, 3}, d.group());
	}

	@Test
	void plainTextGroupsAreTheLetterIndexes() {
		LyricsRenderer.Display d = LyricsRenderer.Display.of("hello");
		assertArrayEquals(new int[] {0, 1, 2, 3, 4}, d.group());
	}

	@Test
	void emojiAndAccentsGroupAsOne() {
		// "x", a thumbs-up with skin tone, "e" with a combining accent
		LyricsRenderer.Display d = LyricsRenderer.Display.of("x👍🏽é");
		assertArrayEquals(new int[] {0, 1, 1, 3, 3}, d.group());
	}

	@Test
	void hebrewKeepsGroupsWhenReversed() {
		// shin, qamats, shin dot, lamed: drawn lamed first, then the shin with both its marks behind it
		LyricsRenderer.Display d = LyricsRenderer.Display.of("שָׁל", true);
		assertArrayEquals(new int[] {3, 0, 1, 2}, d.logical());
		assertArrayEquals(new int[] {3, 0, 0, 0}, d.group());
	}

	@Test
	void arabicMarksDroppedLeaveTheLettersGroups() {
		// beh with fatha, then alef: the fatha is not drawn
		LyricsRenderer.Display d = LyricsRenderer.Display.of("بَا", true);
		assertEquals(d.cps().length, d.group().length);
		assertEquals(2, d.group().length);
	}

	@Test
	void aMarkIsFilledTogetherWithItsLetter() {
		LyricsRenderer.Display d = LyricsRenderer.Display.of("ที่นี่");
		for (float sung : new float[] {0f, 0.4f, 1f, 2.5f, 3f, 5f}) {
			for (int v = 0; v < d.cps().length; v++) {
				// All glyphs of one character are filled the same, as many as their letter has been sung
				float letter = LyricsRenderer.fillOf(sung, 0, d.group()[v]);
				assertEquals(LyricsRenderer.fillOf(sung, 0, d.group()[d.group()[v]]), letter, "glyph " + v + " at " + sung);
			}
		}
		assertEquals(0.5f, LyricsRenderer.fillOf(0.5f, 0, d.group()[2]));
		assertEquals(0f, LyricsRenderer.fillOf(0.5f, 0, d.group()[3]));
	}
}
