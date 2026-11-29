package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner;
import org.junit.jupiter.api.Test;

/**
 * From 26.3 the game draws F3 (its text, its charts, the pie and the light map) at the GUI Scale set on its Debug Options
 * screen (F3 + F6), Auto in a new game: half the biggest GUI scale the window allows, so at 1280x720 and GUI scale 3 F3 is drawn at scale 1, a third of
 * the size of the rest of the game. Its lines and charts were measured as if they had the game's GUI scale, three times
 * too big there, so a bar at the bottom or a bottom left Record card hid while F3 was open although F3's small text ends
 * far above them, and F3+2's small charts along the bottom hid a bar they don't reach.
 */
class F3OwnScaleTest {
	private static final float[][] NO_CHARTS = new float[0][];

	/** The window's GUI scale for {@code max} (0 for the biggest), as Window.calculateScale works it out (no forced Unicode). */
	private static int windowScale(int width, int height, int max) {
		int scale = 1;
		while (scale != max && scale < width && scale < height && width / (scale + 1) >= 320 && height / (scale + 1) >= 240) {
			scale++;
		}
		return scale;
	}

	/**
	 * F3's frame for the Debug Options screen's GUI Scale {@code option} in a window {@code w} x {@code h} at GUI scale
	 * {@code guiScale}.
	 */
	private static DebugText.Frame frame(int w, int h, int guiScale, int option) {
		int f3 = DebugText.f3Scale(option, guiScale, windowScale(w, h, Math.max(0, option)));
		return DebugText.frame((int) Math.ceil(w / (double) guiScale), (int) Math.ceil(h / (double) guiScale), guiScale, f3, w, h);
	}

	/** F3's text in its frame: {@code left} rows on the left, {@code right} on the right, each this wide in F3's units. */
	private static float[][] f3Text(DebugText.Frame frame, int left, int leftW, int right, int rightW) {
		int[] l = new int[left], r = new int[right];
		java.util.Arrays.fill(l, leftW);
		java.util.Arrays.fill(r, rightW);
		float[][] a = DebugText.boxes(l, true, frame), b = DebugText.boxes(r, false, frame);
		float[][] both = new float[a.length + b.length][];
		System.arraycopy(a, 0, both, 0, a.length);
		System.arraycopy(b, 0, both, a.length, b.length);
		return both;
	}

	/** A bar at the bottom with the reference look's clock and stats; {@code survival} puts hearts under it. */
	private static float[] bottomBar(int guiW, int guiH, boolean survival) {
		float top = TopBarLayout.bottomTop(guiH, survival);
		TopBarLayout.Fit fit = TopBarLayout.fit(guiW, 1, 30, 45);
		return TopBarLayout.barBox(guiW, 1, fit.pill(), 30, fit.clock(), 45, fit.stats(), top);
	}

	private static float[] card(CardCorner corner, int guiW, int guiH) {
		float[] at = RecordCard.corner(corner, guiW, guiH);
		return new float[] {at[0], at[1], at[0] + RecordCard.W, at[1] + RecordCard.H};
	}

	@Test
	void f3sScaleIsTheGames() {
		// Auto: half the biggest GUI scale the window allows (3 at 1280x720, 4 at 1920x1080), rounded down
		assertEquals(3, windowScale(1280, 720, 0));
		assertEquals(1, DebugText.f3Scale(0, 3, 3));
		assertEquals(1, DebugText.f3Scale(0, 2, 3));
		assertEquals(4, windowScale(1920, 1080, 0));
		assertEquals(2, DebugText.f3Scale(0, 3, 4));
		assertEquals(2, DebugText.f3Scale(0, 2, 4), "the same as the GUI scale: nothing shrinks");
		// A window too small for scale 2: half of 1 is none, F3 keeps the GUI scale
		assertEquals(1, DebugText.f3Scale(0, 1, windowScale(320, 240, 0)));
		// Unchanged keeps the GUI scale; a scale picked is taken as far as the window allows, and never above the GUI's
		assertEquals(3, DebugText.f3Scale(-1, 3, 3));
		assertEquals(1, DebugText.f3Scale(1, 3, windowScale(1280, 720, 1)));
		assertEquals(2, DebugText.f3Scale(2, 3, windowScale(1280, 720, 2)));
		assertEquals(3, DebugText.f3Scale(6, 3, windowScale(1280, 720, 6)));
		assertEquals(2, DebugText.f3Scale(4, 2, windowScale(1920, 1080, 4)));
	}

	@Test
	void aSmallerF3IsLaidOutOnTheWindowAndShrunk() {
		DebugText.Frame small = frame(1280, 720, 3, 0);
		assertEquals(1280, small.width());
		assertEquals(720, small.height());
		assertEquals(1 / 3f, small.shrink(), 1e-6f);
		DebugText.Frame same = frame(1280, 720, 3, -1);
		assertEquals(427, same.width());
		assertEquals(240, same.height());
		assertEquals(1, same.shrink());
		// A line 2 down and 2 in at scale 1 is less than one GUI unit in at GUI scale 3
		float[] line = DebugText.boxes(new int[] {100}, true, small)[0];
		assertArrayEquals(new float[] {1 / 3f, 1 / 3f, 103 / 3f, 10 / 3f}, line, 1e-4f);
		// The right column ends at the window's right edge, which is the GUI's right edge too
		float[] right = DebugText.boxes(new int[] {100}, false, small)[0];
		assertEquals(1279 / 3f, right[2], 1e-4f);
		assertTrue(right[2] <= 427);
	}

	@Test
	void aBottomBarStaysUnderF3sSmallerText() {
		// 1280x720 at GUI scale 3 (427x240) with F3 on Auto (scale 1): 26 rows on the left end 26 GUI units down
		float[][] text = f3Text(frame(1280, 720, 3, 0), 26, 220, 15, 140);
		for (boolean survival : new boolean[] {false, true}) {
			float[] bar = bottomBar(427, 240, survival);
			assertFalse(NowPlayingHud.f3Hides(true, true, bar, text, NO_CHARTS), "survival " + survival);
		}
		// F3 at the GUI scale (Unchanged, and every version before 26.3): its rows reach the bar, which steps aside
		float[][] full = f3Text(frame(1280, 720, 3, -1), 26, 220, 15, 140);
		assertTrue(NowPlayingHud.f3Hides(true, true, bottomBar(427, 240, false), full, NO_CHARTS));
	}

	@Test
	void aBottomLeftCardStaysUnderF3sSmallerText() {
		float[] box = card(CardCorner.BOTTOM_LEFT, 427, 240);
		assertFalse(RecordCard.f3Covers(CardCorner.BOTTOM_LEFT, box, true, f3Text(frame(1280, 720, 3, 0), 26, 220, 15, 140), NO_CHARTS));
		assertTrue(RecordCard.f3Covers(CardCorner.BOTTOM_LEFT, box, true, f3Text(frame(1280, 720, 3, -1), 26, 220, 15, 140), NO_CHARTS));
	}

	@Test
	void theChartsShrinkWithF3() {
		// 1920x1080 at GUI scale 3 (640x360), F3 on Auto (scale 2): F3+2's charts are 161 wide and 46 tall, under the bar
		DebugText.Frame frame = frame(1920, 1080, 3, 0);
		float[][] lines = DebugCharts.boxes(frame, 3, true, false, false);
		assertArrayEquals(new float[] {0, 314, 242 * 2 / 3f, 360}, lines[0], 1e-3f);
		assertEquals(640, lines[1][2], 1e-3f);
		float[][] text = f3Text(frame, 26, 220, 15, 140);
		for (boolean survival : new boolean[] {false, true}) {
			assertFalse(NowPlayingHud.f3Hides(true, true, bottomBar(640, 360, survival), text, lines), "survival " + survival);
		}
		// The profiler's pie (in its box from 1.21.2) still reaches the bar, so it still steps aside for it
		float[][] pie = DebugText.inGui(new float[][] {DebugCharts.pie(960, 540, DebugCharts.PIE_LIFT, DebugCharts.PIE_HALF)}, frame.shrink());
		assertTrue(NowPlayingHud.f3Hides(true, true, bottomBar(640, 360, true), text, pie));
		// The light map keeps to the bottom right corner, 2 F3 units in
		float[][] map = DebugCharts.boxes(frame, 3, false, false, true);
		assertArrayEquals(new float[] {(960 - 67) * 2 / 3f, (540 - 67) * 2 / 3f, 959 * 2 / 3f, 539 * 2 / 3f}, map[0], 1e-3f);
		// With F3 at the GUI scale, the same charts as before
		DebugText.Frame same = frame(1920, 1080, 3, -1);
		assertArrayEquals(DebugCharts.boxes(640, 360, 3, true, true, true), DebugCharts.boxes(same, 3, true, true, true));
		assertTrue(NowPlayingHud.f3Hides(true, true, bottomBar(640, 360, false), text, DebugCharts.boxes(same, 3, true, false, false)));
	}

	@Test
	void aTopBarKeepsJustBelowASmallerPinnedLine() {
		// F3 closed, the FPS line pinned to show (1.21.9 and later), 26.3 at 1280x720 and GUI scale 3 with F3 on Auto: the
		// line is 3 1/3 GUI units tall, so the bar keeps the usual gap below that, not below a line three times as big
		float[][] small = DebugText.boxes(new int[] {200}, true, frame(1280, 720, 3, 0));
		float[][] full = DebugText.boxes(new int[] {200}, true, frame(1280, 720, 3, -1));
		float[] bar = TopBarLayout.topBarBox(427, 1, TopBarLayout.fit(427, 1, 30, 45).pill(), 30, true, 45, true, 2);
		assertEquals(10 / 3f + TopBarLayout.DODGE_GAP, NowPlayingHud.topBelowPinned(2, bar, small, 240), 1e-4f);
		assertEquals(10 + TopBarLayout.DODGE_GAP, NowPlayingHud.topBelowPinned(2, bar, full, 240), 1e-4f);
	}
}
