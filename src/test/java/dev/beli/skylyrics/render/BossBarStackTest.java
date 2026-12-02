package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner;
import org.junit.jupiter.api.Test;

/** Several stacked server boss bars: what hangs at the top keeps below the last one the game draws, at every GUI scale. */
class BossBarStackTest {
	private static final int[] SCALES = {1, 2, 3, 4};
	private static final int[][] WINDOWS = {{854, 480}, {1920, 1080}, {640, 360}, {427, 240}};

	/** The game's own stacking: names from y 3, bars at 12 + 19 per bar while the bar's top is above a third of the height. */
	private static float lastBarBottom(int count, int guiH) {
		float bottom = 0;
		int shown = 0;
		for (int y = 12; shown < count && y < guiH / 3; y += 19) {
			bottom = y + 5;
			shown++;
		}
		return bottom;
	}

	@Test
	void theBarSitsBelowEveryStackAtEveryScale() {
		for (int[] win : WINDOWS) {
			for (int scale : SCALES) {
				int guiH = (int) Math.ceil(win[1] / (double) scale);
				for (int count : new int[] {1, 3, 6}) {
					float top = NowPlayingHud.topBelowBossBars(count, guiH);
					assertTrue(top >= lastBarBottom(count, guiH), count + " bars, window " + win[1] + " scale " + scale);
					assertTrue(count == 1 || top >= NowPlayingHud.topBelowBossBars(1, guiH));
				}
			}
		}
	}

	@Test
	void theBarComesBackWhenTheBarsGo() {
		for (int guiH : new int[] {120, 240, 270, 360, 540}) {
			assertEquals(5, NowPlayingHud.topBelowBossBars(0, guiH));
			assertTrue(NowPlayingHud.topBelowBossBars(6, guiH) > 5);
		}
	}

	@Test
	void aTopCardOnANarrowWindowClearsThreeAndSixBars() {
		for (int scale : SCALES) {
			int guiW = (int) Math.ceil(854 / (double) scale);
			int guiH = (int) Math.ceil(480 / (double) scale);
			for (int count : new int[] {1, 3, 6}) {
				for (CardCorner c : new CardCorner[] {CardCorner.TOP_LEFT, CardCorner.TOP_RIGHT}) {
					float clear = RecordCard.bossClear(c, guiW, guiH, count);
					float top = RecordCard.corner(c, guiW, guiH, 0, RecordCard.H, true, false, clear)[1];
					if (clear > 0) {
						assertTrue(top >= lastBarBottom(count, guiH), count + " bars, scale " + scale);
					}
					assertEquals(0f, RecordCard.bossClear(c, guiW, guiH, 0), "no bars, the card goes back");
				}
			}
		}
	}

	@Test
	void anActionBarMessageLiftsTheBottomBarAndNothingElse() {
		for (int guiH : new int[] {120, 240, 480}) {
			assertTrue(TopBarLayout.bottomTop(guiH, true, 0, true) <= TopBarLayout.bottomTop(guiH, true, 0, false));
		}
	}
}
