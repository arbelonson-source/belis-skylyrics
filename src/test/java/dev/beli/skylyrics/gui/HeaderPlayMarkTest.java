package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The settings header's song pill shows whether the music plays or is paused by the mark before the song's name. It was
 * only the colour of a 4-pixel dot: the cover's colour while playing, grey while paused. With a grey or dark cover, and
 * for colour-blind players, the two looked the same; with a cover whose colour is the paused grey they were the very
 * same dot. Paused now has its own shape.
 */
class HeaderPlayMarkTest {
	@Test
	void pausedLooksDifferentFromPlayingWithACoverInThePausedGrey() {
		int grey = Ui.MUTED & 0xFFFFFF; // the cover's colour, as the album art gives it (no alpha)
		SkyLyricsScreen.PlayMark playing = SkyLyricsScreen.playMark(true, true, grey);
		SkyLyricsScreen.PlayMark paused = SkyLyricsScreen.playMark(true, false, grey);
		assertNotEquals(playing.bars(), paused.bars(), "playing and paused are told apart by shape, not only colour");
		assertNotEquals(playing, paused);
	}

	@Test
	void pausedIsTwoBarsAndPlayingADotInTheCoversColour() {
		SkyLyricsScreen.PlayMark playing = SkyLyricsScreen.playMark(true, true, 0x123456);
		assertFalse(playing.bars());
		assertEquals(0xFF123456, playing.color());
		SkyLyricsScreen.PlayMark paused = SkyLyricsScreen.playMark(true, false, 0x123456);
		assertTrue(paused.bars());
		assertEquals(Ui.MUTED, paused.color());
	}

	@Test
	void withNoSongItStaysADimDot() {
		// "Nothing playing" says it in words; whether the player was left playing doesn't matter
		assertEquals(new SkyLyricsScreen.PlayMark(false, Ui.DIM), SkyLyricsScreen.playMark(false, true, 0x123456));
		assertEquals(new SkyLyricsScreen.PlayMark(false, Ui.DIM), SkyLyricsScreen.playMark(false, false, 0x123456));
	}

	@Test
	void theTwoBarsTakeTheDotsPlace() {
		// Centred where the 4-pixel dot was (7 to 11 across the pill, 18 to 22 down the header), clear of the name at 15
		int[][] bars = SkyLyricsScreen.pauseBars(100, 50);
		assertEquals(2, bars.length);
		int left = bars[0][0];
		int right = bars[1][0] + bars[1][2];
		int top = bars[0][1];
		int bottom = bars[0][1] + bars[0][3];
		assertEquals(100 + 9, (left + right) / 2.0, 0.5);
		assertEquals(50 + 20, (top + bottom) / 2.0, 0.5);
		assertTrue(right <= 100 + 15 - 2, "a gap before the song's name");
		assertTrue(bars[1][0] > bars[0][0] + bars[0][2], "a gap between the bars");
		assertEquals(bars[0][1], bars[1][1]);
		assertEquals(bars[0][3], bars[1][3]);
		assertTrue(bars[0][3] > bars[0][2], "bars are taller than wide");
	}
}
