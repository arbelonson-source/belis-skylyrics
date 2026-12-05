package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.Formats;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;

/** Edge cases of small pure helpers in the screens that a mutation sweep found nothing checking. */
class GuiGapsTest {
	@Test
	void gridMoveStaysOnTheLastCard() {
		assertEquals(2, LibraryGrid.move(2, 1, 3));
		assertEquals(0, LibraryGrid.move(0, -1, 3));
		assertEquals(1, LibraryGrid.move(0, 1, 3));
	}

	@Test
	void listSizeCountsEverythingWhenTheNextPageStartsAtZero() {
		assertEquals(25, LibraryGrid.listSize(5, 0, 20));
		assertEquals(5, LibraryGrid.listSize(5, -1, 20));
		assertEquals(5, LibraryGrid.listSize(5, 30, 20));
	}

	@Test
	void popInStartsAtExactlyZeroAndEndsAtOne() {
		assertEquals(0f, LibraryGrid.popIn(0f), 0f);
		assertEquals(1f, LibraryGrid.popIn(1f), 0f);
	}

	@Test
	void carouselAlphaFadesLinearlyBeyondTheFirstNeighbour() {
		assertEquals(0.275f, LibraryViews.alpha(2f), 1e-6f);
		assertEquals(0.55f, LibraryViews.alpha(1f), 1e-6f);
		assertEquals(0f, LibraryViews.alpha(3f), 0f);
	}

	@Test
	void tailLinesHitHasEightPixelsOfWidthAround() {
		// box: x - 4 .. x + w + 4 (width w + 8)
		assertTrue(LibraryViews.linesHit(10 + 20 + 3, 20, 10, 20, 20, 1));
		assertFalse(LibraryViews.linesHit(10 + 20 + 4, 20, 10, 20, 20, 1));
		assertTrue(LibraryViews.linesHit(10 - 4, 20, 10, 20, 20, 1));
		assertFalse(LibraryViews.linesHit(10 - 5, 20, 10, 20, 20, 1));
	}

	@Test
	void focusAfterHiddenKeepsRowZero() {
		boolean[] rows = {true, true, true};
		assertEquals(0, Focus.afterHidden(rows, rows, 0));
		assertEquals(2, Focus.afterHidden(new boolean[] {false, false, true}, new boolean[] {true, true, true}, 1));
	}

	@Test
	void clipKeepsTextThatExactlyFits() {
		assertEquals("abc", Ui.clipBy("abc", 3, String::length));
		assertEquals("ab…", Ui.clipBy("abcd", 3, String::length));
	}

	@Test
	void insideIncludesTheTopLeftEdgeOnly() {
		assertTrue(Ui.inside(5, 5, 5, 5, 10, 10));
		assertFalse(Ui.inside(15, 10, 5, 5, 10, 10));
		assertFalse(Ui.inside(10, 15, 5, 5, 10, 10));
		assertFalse(Ui.inside(4.9, 10, 5, 5, 10, 10));
		assertFalse(Ui.inside(10, 4.9, 5, 5, 10, 10));
		assertTrue(Ui.inside(14.9, 14.9, 5, 5, 10, 10));
	}

	@Test
	void foldTreatsEveryApostropheLigatureAndFinalLetterAlike() {
		assertEquals("'", SettingsSearch.fold("\u2018"));
		assertEquals("'", SettingsSearch.fold("\u2019"));
		assertEquals("'", SettingsSearch.fold("\u02bc"));
		assertEquals("ae", SettingsSearch.fold("\u00e6"));
		assertEquals("oe", SettingsSearch.fold("\u0153"));
		assertEquals("\u05e4", SettingsSearch.fold("\u05e3"));
		assertEquals("\u05e6", SettingsSearch.fold("\u05e5"));
		assertEquals("\u05db\u05de\u05e0", SettingsSearch.fold("\u05da\u05dd\u05df"));
	}

	@Test
	void clipBoxDoesNotOpenWhenTheTopStartsAtTheWindowsBottom() {
		// GUI scale 2: a box from y = 10 is at pixel row 20, the window's last row is 19
		assertFalse(ClipBox.opens(0, 10, 10, 20, 100, 100, 200, 20, 2));
		assertTrue(ClipBox.opens(0, 9, 10, 20, 100, 100, 200, 20, 2));
		assertFalse(ClipBox.opens(10, 0, 20, 10, 100, 100, 20, 200, 2));
		assertTrue(ClipBox.opens(9, 0, 20, 10, 100, 100, 20, 200, 2));
	}

	private static final class Counter implements ClickRescue.Target {
		int clicks;
		int drags;
		double lastDx;

		@Override
		public boolean click(MouseButtonEvent event) {
			clicks++;
			return true;
		}

		@Override
		public boolean drag(MouseButtonEvent event, double dx, double dy) {
			drags++;
			lastDx = dx;
			return true;
		}

		@Override
		public boolean release(MouseButtonEvent event) {
			return true;
		}
	}

	@Test
	void aSwallowedClickIsReplayedOnTheThirdHeldFrameNotTheSecond() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		r.poll(5, 5, true, c);
		r.poll(5, 5, true, c);
		assertEquals(0, c.clicks);
		r.poll(5, 5, true, c);
		assertEquals(1, c.clicks);
	}

	@Test
	void aDragAlongOneAxisIsReplayed() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		for (int i = 0; i < 3; i++) {
			r.poll(5, 5, true, c);
		}
		r.poll(9, 5, true, c);
		assertEquals(1, c.drags);
		assertEquals(4, c.lastDx, 0);
	}

	@Test
	void visibleRangeFarPastTheEndIsEmptyAtTheEnd() {
		int[] r = LibraryGrid.visibleRange(100_000, 200, 80, 6, 30, LibraryGrid.PAD);
		assertEquals(30, r[0]);
		assertEquals(30, r[1]);
	}

	@Test
	void visibleRangeCountsThePaddingAtTheBottom() {
		// Row 1 starts at 3 + 88 = 91, just below a view 90 high: only row 0 shows
		int[] r = LibraryGrid.visibleRange(0, 90, 80, 1, 10, LibraryGrid.PAD);
		assertEquals(0, r[0]);
		assertEquals(1, r[1]);
	}

	@Test
	void revealCountsBothPaddingsWhenTheCardIsBelowTheView() {
		// card in row 3 (y = 3 * (80 + 8) = 264), view 200 high, pad 3: the bottom edge 264 + 80 + 6 = 350 shows at scroll 150
		assertEquals(150f, LibraryGrid.reveal(0, 3, 1, 80, 200, 3), 0f);
	}

	@Test
	void nearEndWhenTheLastRowIsSelected() {
		assertTrue(LibraryGrid.nearEnd(0, 100, 10_000, 80, 44, 50, 6));
		assertFalse(LibraryGrid.nearEnd(0, 100, 10_000, 80, 43, 50, 6));
	}

	@Test
	void hueIsTheLowSixteenBitsOverSixtyFiveThousandFiveHundredThirtySix() {
		assertEquals(0.5f, LibraryGrid.hue("\u8000"), 0f);
		assertEquals(0f, LibraryGrid.hue(""), 0f);
	}

	@Test
	void equalizerBarsSwingBetweenThreeTenthsAndOne() {
		assertEquals(0.3f, LibraryGrid.bar(0, 0f), 1e-6f);
		assertEquals(1f, LibraryGrid.bar(0, (float) (Math.PI / 2 / 4.3f)), 1e-3f);
	}

	@Test
	void carouselTailLineSitsHigherTheMoreLinesThereAre() {
		assertEquals(46, LibraryViews.carouselTailY(0, 100, 1));
		assertEquals(41, LibraryViews.carouselTailY(0, 100, 2));
		assertEquals(36, LibraryViews.carouselTailY(0, 100, 3));
	}

	@Test
	void pageScrollMovesAtLeastOnePixelInATinyView() {
		assertEquals(1f, Focus.page(0, 1, 10, 100), 0f);
		assertEquals(0f, Focus.page(1, -1, 10, 100), 0f);
	}

	@Test
	void clipDropsTheSpaceBeforeTheEllipsis() {
		assertEquals("ab\u2026", Ui.clipBy("ab cd", 4, String::length));
	}

	@Test
	void speakingKeepsALetterBeforeTheUnitAsItIs() {
		String unit = Formats.afterNumber(Formats.SECONDS);
		Assumptions.assumeFalse(unit.isEmpty());
		String word = "x" + unit;
		assertEquals(word, Narration.speakable(word, "percent", "degrees", "times", "seconds"));
		assertEquals("3 seconds", Narration.speakable("3" + unit, "percent", "degrees", "times", "seconds"));
	}

	@Test
	void themeTilesAreFourPixelsApart() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Themes.apply(Themes.ALL.get(0), cfg);
		ThemePicker picker = new ThemePicker(cfg);
		picker.x = 0;
		picker.y = 0;
		picker.w = 200;
		// tiles are (200 - 20 - 8) / 3 = 57 wide: the second one runs from x = 71 to 127
		assertTrue(picker.click(126, 30));
		assertEquals(Themes.ALL.get(1), Themes.active(cfg));
		// the gap between the first and the second tile hits nothing
		assertFalse(picker.click(68, 30));
	}

	@Test
	void keysPickedViewFollowsAResizeFromAZeroSizedFirstFrame() {
		PickInView p = new PickInView();
		p.keyPicked();
		assertFalse(p.follow(0, 0));
		assertTrue(p.follow(10, 10));
	}

	@Test
	void aLeftoverOfAWheelNotchCountsTowardTheNextStep() {
		ScrollSteps s = new ScrollSteps();
		assertEquals(-1, s.step(1.5));
		assertEquals(-1, s.step(0.5));
		assertEquals(0, s.step(0.4));
	}

	@Test
	void anUnreadableNotificationTimeCountsAsOne() {
		Assumptions.assumeTrue(Minecraft.getInstance() == null);
		assertEquals(1, ToastTime.multiplier(), 0);
	}
}
