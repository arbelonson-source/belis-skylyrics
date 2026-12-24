package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.render.RecordCard;

/**
 * The Music tab's Now playing card and the Record card show the same song's times. The card used to count minutes
 * without hours and cut the length down to the whole second, so a 75-minute mix read "75:03" on one and "1:15:03" on
 * the other, and a 3:07.6 song "3:07" and "3:08".
 */
class NowPlayingTimesTest {
	@Test
	void hoursPastAnHour() {
		assertEquals("1:15:03", SkyLyricsScreen.nowPlayingTimes(0, 4_503_000)[1]);
		assertEquals("1:02:05", SkyLyricsScreen.nowPlayingTimes(3_725_400, 4_503_000)[0]);
	}

	@Test
	void lengthRoundsLikeTheRecordCard() {
		assertEquals(RecordCard.times(0, 187_600)[1].substring(1), SkyLyricsScreen.nowPlayingTimes(0, 187_600)[1]);
		assertEquals("3:08", SkyLyricsScreen.nowPlayingTimes(0, 187_600)[1]);
	}

	@Test
	void playedMatchesTheRecordCardAndStopsAtTheEnd() {
		for (long pos : new long[] {0, 999, 1_000, 65_400, 187_400, 187_600, 190_000}) {
			assertEquals(RecordCard.times(pos, 187_600)[0], SkyLyricsScreen.nowPlayingTimes(pos, 187_600)[0], "at " + pos + " ms");
		}
	}

	@Test
	void noLengthShowsDashesAndTheTimePlayed() {
		assertArrayEquals(new String[] {"1:05", "--:--"}, SkyLyricsScreen.nowPlayingTimes(65_400, 0));
		assertArrayEquals(new String[] {"1:00:00", "--:--"}, SkyLyricsScreen.nowPlayingTimes(3_600_000, -1));
		assertEquals("0:00", SkyLyricsScreen.nowPlayingTimes(-500, 0)[0]);
	}
}
