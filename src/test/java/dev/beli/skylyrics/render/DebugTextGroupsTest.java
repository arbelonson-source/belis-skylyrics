package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * From 26.4 the debug screen (F3) is drawn in groups (a title over a box of facts and lines) instead of plain lines, and
 * SkyLyrics saw none of it: a bar or a Record card at the bottom went by where F3's text usually ends, and lines pinned to
 * show with F3 closed didn't push a top bar or card down. Now each group's box is noted as the game draws it and a
 * frame's boxes are kept once F3 is drawn, the same way the lines were before.
 */
class DebugTextGroupsTest {
	private static final long MS = 1_000_000L;
	/** Far later than any other test's F3 frames, so only this test's boxes count as drawn lately. */
	private static long clock = 1_000_000_000L * MS;

	private static long later() {
		clock += 10_000 * MS;
		return clock;
	}

	/**
	 * One column laid out as the game does it (DebugColumn and DebugGroupContents.extract): the first group's text 2 down,
	 * 3 in from its side, each next one 9 below the one before; {@code sizes} holds each group's width and height.
	 */
	private static List<int[]> column(boolean left, int f3Width, int[]... sizes) {
		List<int[]> out = new ArrayList<>();
		int top = 2;
		for (int[] size : sizes) {
			int x = left ? 3 : f3Width - 3 - size[0];
			out.add(new int[] {x, top, size[0], size[1]});
			top += size[1] + 9;
		}
		return out;
	}

	/** One frame of F3: these groups in each column, drawn in {@code frame} at {@code now}. */
	private static void draw(DebugText.Frame frame, List<int[]> left, List<int[]> right, long now) {
		DebugText.GROUPS.start(frame);
		for (int[] g : left) {
			DebugText.groupDrawn(true, g[0], g[1], g[2], g[3], false);
		}
		for (int[] g : right) {
			DebugText.groupDrawn(false, g[0], g[1], g[2], g[3], false);
		}
		DebugText.GROUPS.end(now);
	}

	/** A made-up F3 at its default size: four groups on the left reaching about 228 down, two short ones on the right. */
	private static List<int[]> leftGroups(int f3Width) {
		return column(true, f3Width, new int[] {150, 45}, new int[] {140, 63}, new int[] {150, 54}, new int[] {120, 36});
	}

	private static List<int[]> rightGroups(int f3Width) {
		return column(false, f3Width, new int[] {120, 36}, new int[] {110, 27});
	}

	private static float[] bottomBar(int guiW, int guiH) {
		TopBarLayout.Fit fit = TopBarLayout.fit(guiW, 1, 30, 45);
		return TopBarLayout.barBox(guiW, 1, fit.pill(), 30, fit.clock(), 45, fit.stats(), TopBarLayout.bottomTop(guiH, false));
	}

	@Test
	void aGroupsBoxIsItsBackgroundAndReachesTheEdgeWithAnAccentStrip() {
		// The game fills one unit round the box it hands back
		assertArrayEquals(new float[] {2, 1, 104, 39}, DebugText.groupBox(true, 3, 2, 100, 36, false, 426));
		assertArrayEquals(new float[] {342, 1, 424, 39}, DebugText.groupBox(false, 343, 2, 80, 36, false, 426));
		// and draws a group's accent colour as a strip at the screen's edge, from x 0 or up to the screen's width
		assertArrayEquals(new float[] {0, 1, 104, 39}, DebugText.groupBox(true, 3, 2, 100, 36, true, 426));
		assertArrayEquals(new float[] {342, 1, 426, 39}, DebugText.groupBox(false, 343, 2, 80, 36, true, 426));
	}

	@Test
	void aFramesGroupsAreKeptForBothColumnsOnceF3IsDrawn() {
		long now = later();
		DebugText.Frame frame = new DebugText.Frame(640, 360, 1);
		DebugText.GROUPS.start(frame);
		DebugText.groupDrawn(true, 3, 2, 150, 45, false);
		DebugText.groupDrawn(false, 640 - 3 - 120, 2, 120, 36, false);
		DebugText.groupDrawn(true, 3, 56, 140, 63, false);
		assertNull(DebugText.recent(now), "nothing is kept halfway through a frame");
		DebugText.GROUPS.end(now);
		float[][] boxes = DebugText.recent(now);
		assertNotNull(boxes);
		assertEquals(3, boxes.length);
		assertArrayEquals(new float[] {2, 1, 154, 48}, boxes[0]);
		assertArrayEquals(new float[] {2, 55, 144, 120}, boxes[1], "the left column's groups first, in the order drawn");
		assertArrayEquals(new float[] {516, 1, 638, 39}, boxes[2]);
	}

	@Test
	void groupsOutsideAFrameOfF3AreNotKept() {
		long now = later();
		// F3 not measured (no bar or card that needs it): the game still draws its groups
		DebugText.groupDrawn(true, 3, 2, 150, 45, false);
		DebugText.GROUPS.end(now);
		assertNull(DebugText.recent(now));
	}

	@Test
	void f3DrawnSmallerIsShrunkToGuiUnits() {
		long now = later();
		// 1280x720 at GUI scale 2 with F3 at scale 1: F3 lays out on 1280x720 and is drawn at half size
		DebugText.Frame frame = new DebugText.Frame(1280, 720, 0.5f);
		DebugText.GROUPS.start(frame);
		DebugText.groupDrawn(false, 1280 - 3 - 120, 2, 120, 36, true);
		DebugText.GROUPS.end(now);
		float[][] boxes = DebugText.recent(now);
		assertNotNull(boxes);
		assertArrayEquals(new float[] {578, 0.5f, 640, 19.5f}, boxes[0]);
	}

	@Test
	void theSameGroupsFrameAfterFrameAreNotPutTogetherAgain() {
		DebugText.Frame frame = new DebugText.Frame(640, 360, 1);
		long now = later();
		draw(frame, leftGroups(640), rightGroups(640), now);
		float[][] first = DebugText.recent(now);
		draw(frame, leftGroups(640), rightGroups(640), now + 16 * MS);
		assertSame(first, DebugText.recent(now + 16 * MS), "unchanged groups keep their arrays, so the bar and card reuse them");
		draw(frame, column(true, 640, new int[] {160, 45}), rightGroups(640), now + 32 * MS);
		assertEquals(3, DebugText.recent(now + 32 * MS).length);
	}

	@Test
	void aBottomBarStepsAsideOnlyWhereF3sGroupsReachIt() {
		// 1280x720 at GUI scale 3 (426x240): the left column runs down past the bar's top
		long now = later();
		draw(new DebugText.Frame(426, 240, 1), leftGroups(426), rightGroups(426), now);
		float[] bar = bottomBar(426, 240);
		assertTrue(NowPlayingHud.f3Hides(true, true, bar, DebugText.recent(now)));
		// at GUI scale 2 (640x360) the same groups end far above it
		now = later();
		draw(new DebugText.Frame(640, 360, 1), leftGroups(640), rightGroups(640), now);
		assertFalse(NowPlayingHud.f3Hides(true, true, bottomBar(640, 360), DebugText.recent(now)));
	}

	@Test
	void aBottomCardStepsAsideOnlyWhereF3sGroupsReachIt() {
		long now = later();
		draw(new DebugText.Frame(640, 360, 1), leftGroups(640), rightGroups(640), now);
		float[] at = RecordCard.corner(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.BOTTOM_LEFT, 640, 360);
		float[] card = {at[0], at[1], at[0] + RecordCard.W, at[1] + RecordCard.H};
		assertFalse(RecordCard.f3Covers(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.BOTTOM_LEFT, card, true, DebugText.recent(now)));
		now = later();
		draw(new DebugText.Frame(640, 360, 1),
				column(true, 640, new int[] {150, 90}, new int[] {150, 90}, new int[] {150, 90}, new int[] {150, 60}), rightGroups(640), now);
		assertTrue(RecordCard.f3Covers(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.BOTTOM_LEFT, card, true, DebugText.recent(now)));
	}

	/**
	 * A frame of F3 whose groups SkyLyrics never saw (the group hook didn't apply, or a mod draws them its own way): not
	 * taken as an F3 with no text, which kept a bottom bar under F3's text, but left to the estimate (J84).
	 */
	@Test
	void aFrameWithNoGroupSeenLeavesTheBarToItsEstimate() {
		long now = later();
		draw(new DebugText.Frame(426, 240, 1), List.of(), List.of(), now);
		assertNull(DebugText.recent(now), "a frame with no group seen should leave the bar to its estimate");
		assertTrue(NowPlayingHud.f3Hides(true, true, bottomBar(426, 240), DebugText.recent(now)), "F3 open, a bottom bar at GUI scale 3: hidden by the estimate");
	}
}
