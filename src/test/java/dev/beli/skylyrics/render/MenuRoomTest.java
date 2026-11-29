package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MenuRoomTest {
	// A 427-wide title screen (854 px window at GUI scale 2): vanilla's 200-wide buttons in the middle, the footer at 228
	private static final int W = 427, BOTTOM = 228;
	private static final int[] QUIT = {113, 200, 168};

	@Test
	void theLyricsGoUnderTheMiddleButtons() {
		MenuRoom.Room room = MenuRoom.of(W, BOTTOM, new int[][] {{113, 200, 120}, QUIT});
		assertEquals(168, room.top());
		assertEquals(W - 2 * MenuRoom.SIDE, room.maxWidth());
	}

	@Test
	void aCornerButtonDoesNotPushTheLyricsDownButKeepsThemNarrow() {
		// another mod's 20 px button in the bottom-left corner, lower than the middle buttons
		MenuRoom.Room room = MenuRoom.of(W, BOTTOM, new int[][] {QUIT, {4, 20, 210}});
		assertEquals(168, room.top(), "the corner button would have left only 18 px");
		assertEquals(2 * MenuRoom.HALF_COLUMN, room.maxWidth());
		assertTrue(4 + 20 < W / 2 - room.maxWidth() / 2, "the narrowed lyrics stay clear of it");
	}

	@Test
	void aCornerButtonAboveTheMiddleButtonsChangesNothing() {
		MenuRoom.Room room = MenuRoom.of(W, BOTTOM, new int[][] {{4, 20, 30}, QUIT});
		assertEquals(168, room.top());
		assertEquals(W - 2 * MenuRoom.SIDE, room.maxWidth());
	}

	@Test
	void aButtonReachingIntoTheColumnStillCounts() {
		MenuRoom.Room room = MenuRoom.of(W, BOTTOM, new int[][] {QUIT, {60, 40, 200}});
		assertEquals(200, room.top());
	}

	@Test
	void theFooterRowIsLeftOut() {
		MenuRoom.Room room = MenuRoom.of(W, BOTTOM, new int[][] {QUIT, {300, 120, 238}});
		assertEquals(168, room.top());
	}

	private static final long MS = 1_000_000L;

	@Test
	void quittingWithTheLyricsUpShowsNoneOnTheTitleScreenWithMainMenuOff() {
		// The world's lyrics were fully up (1) when you quit; the title screen's first frame comes a while after its last
		// one (before the world). Main menu off: nothing, where the last line faded out under the buttons for a quarter
		// of a second (0.7 on the first frame, as the step is at most 0.1 s)
		assertEquals(0f, LyricsRenderer.menuFade(1, false, 0.1f, 60_000 * MS));
		// Main menu on: they fade in from nothing too, rather than carry on from the world's fade
		assertEquals(0f, LyricsRenderer.menuFade(1, true, 0.1f, 60_000 * MS));
		assertEquals(0.05f, LyricsRenderer.menuFade(0, true, 1 / 60f, 17 * MS), 1e-4f);
	}

	@Test
	void afterAResourceReloadTheTitleScreenLyricsFadeInAgain() {
		// The loading screen draws the title screen under it while it fades away, without the lyrics: when it's gone they
		// popped in at full
		assertEquals(0f, LyricsRenderer.menuFade(1, true, 0.1f, 4_000 * MS));
	}

	@Test
	void fromFrameToFrameTheTitleScreenLyricsFadeAsBefore() {
		assertEquals(1f, LyricsRenderer.menuFade(1, true, 1 / 60f, 17 * MS));
		// Hide when paused: the music paused on the title screen fades them out
		assertEquals(1 - 0.05f, LyricsRenderer.menuFade(1, false, 1 / 60f, 17 * MS), 1e-4f);
		// A stall of a fifth of a second is the same visit
		assertEquals(0.7f, LyricsRenderer.menuFade(1, false, 0.1f, 200 * MS), 1e-4f);
	}

	@Test
	void aNarrowWindowCapsTheSizeByWidth() {
		// tall and narrow: lots of height, 266 wide: at most 250 / 260 of size 1, not 1.5
		float scale = LyricsRenderer.menuScale(400, 266 - 2 * MenuRoom.SIDE, 1);
		assertEquals(250f / 260, scale, 1e-6f);
		// a wide window keeps the height limit
		assertEquals(1.5f, LyricsRenderer.menuScale(400, 1000, 1), 1e-6f);
	}
}
