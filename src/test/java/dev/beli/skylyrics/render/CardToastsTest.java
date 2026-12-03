package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner;
import org.junit.jupiter.api.Test;

/** The top right Record card steps under the vanilla toasts (recipe, advancement, tutorial) as it does under the effect icons. */
class CardToastsTest {
	private static final int W = 427, H = 240;

	private static float topAt(int effects, int toastSlots) {
		return RecordCard.corner(CardCorner.TOP_RIGHT, W, H, RecordCard.topRightBottom(effects, toastSlots))[1];
	}

	@Test
	void noToastsLeavesTheUsualPlace() {
		assertEquals(RecordCard.MARGIN, topAt(0, 0));
		assertEquals(RecordCard.corner(CardCorner.TOP_RIGHT, W, H, RecordCard.GOOD_ROW)[1], topAt(RecordCard.GOOD_ROW, 0));
	}

	@Test
	void twoToastsPutTheCardBelowThem() {
		// Each toast slot is 32 high, so two reach 64 down from the top edge
		float top = topAt(0, 2);
		assertTrue(top >= 2 * 32, "card top " + top + " is inside the two toasts");
		assertTrue(top < 2 * 32 + 8, "card top " + top + " leaves a gap far bigger than the effect row's");
	}

	@Test
	void theLowerOfToastsAndEffectsWins() {
		// One toast (32) is lower than no effects but higher than the bad effects row; two good effects rows reach 51
		assertEquals(topAt(0, 3), topAt(RecordCard.BAD_ROW, 3));
		assertEquals(topAt(RecordCard.BAD_ROW, 0), topAt(RecordCard.BAD_ROW, 1));
		assertTrue(topAt(RecordCard.BAD_ROW, 1) > topAt(0, 1));
	}

	@Test
	void otherCornersDoNotMove() {
		for (CardCorner c : new CardCorner[] {CardCorner.TOP_LEFT, CardCorner.BOTTOM_LEFT, CardCorner.BOTTOM_RIGHT}) {
			assertEquals(RecordCard.corner(c, W, H, 0)[1], RecordCard.corner(c, W, H, RecordCard.topRightBottom(0, 4))[1]);
		}
	}

	private static float top(CardCorner c, int music) {
		return RecordCard.corner(c, W, H, 0, RecordCard.H, true, false, RecordCard.musicClear(c, music))[1];
	}

	@Test
	void theMusicToastPutsATopLeftCardBelowIt() {
		// The "Now Playing" toast slides in from the left edge at the top, 30 high
		float top = top(CardCorner.TOP_LEFT, RecordCard.MUSIC_TOAST_HEIGHT);
		assertTrue(top >= RecordCard.MUSIC_TOAST_HEIGHT, "card top " + top + " is inside the music toast");
		assertTrue(top < RecordCard.MUSIC_TOAST_HEIGHT + 8, "card top " + top + " leaves a far bigger gap");
		assertEquals(RecordCard.MARGIN, top(CardCorner.TOP_LEFT, 0));
	}

	@Test
	void theMusicToastNeverMovesTheOtherCorners() {
		for (CardCorner c : new CardCorner[] {CardCorner.TOP_RIGHT, CardCorner.BOTTOM_LEFT, CardCorner.BOTTOM_RIGHT}) {
			assertEquals(top(c, 0), top(c, RecordCard.MUSIC_TOAST_HEIGHT), c.name());
		}
	}
}
