package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A Lines line taller than the view (a long line at a big Size, or in a narrow window, cut into many rows) was centred
 * on its spot, so its first words were sung above the screen's top edge and its last ones below the bottom edge. It
 * now scrolls to the words being sung, as a tall Arc line does, and a line that fits stays as it was.
 */
class LinesTallLineTest {
	private static final float ROW = 10;
	/** About what fits in the view at Size 3 in the sky at FOV 70 (see {@link #viewAtSizeThree}). */
	private static final float VIEW = 66;

	/** Where each row of {@code rows} rows of {@code perRow} letters starts. */
	private static int[] starts(int rows, int perRow) {
		int[] starts = new int[rows];
		for (int r = 0; r < rows; r++) {
			starts[r] = r * perRow;
		}
		return starts;
	}

	/** Where the middle of the row holding the sung letter is, from the spot, for a line alone on show. */
	private static float sungRowY(int rows, int perRow, float through, float view) {
		int[] starts = starts(rows, perRow);
		int total = rows * perRow;
		float height = rows * ROW;
		float lean = LyricsRenderer.linesLean(starts, total, through, ROW, view);
		float centre = LyricsRenderer.stack(new float[] {0}, new float[] {height}, new float[] {lean})[0];
		int row = Math.min(rows - 1, (int) (through * total / perRow));
		return centre - height / 2 + (row + 0.5f) * ROW;
	}

	@Test
	void theWordsBeingSungStayInView() {
		// Twelve rows of twenty letters, about 120 units tall in a view of 66
		for (int step = 0; step <= 100; step++) {
			float through = step / 100f;
			float y = sungRowY(12, 20, through, VIEW);
			assertTrue(Math.abs(y) <= VIEW / 2, "sung row at " + y + " with the singing " + through + " of the way through");
		}
	}

	@Test
	void theLinesEndsStopAtTheViewsEdges() {
		float height = 12 * ROW;
		int[] starts = starts(12, 20);
		// Starting out, the top row is at the top of the view, not past it; at the end the bottom row is at the bottom
		float first = LyricsRenderer.stack(new float[] {0}, new float[] {height},
				new float[] {LyricsRenderer.linesLean(starts, 240, 0, ROW, VIEW)})[0];
		assertEquals(-VIEW / 2, first - height / 2, 1e-3);
		float last = LyricsRenderer.stack(new float[] {0}, new float[] {height},
				new float[] {LyricsRenderer.linesLean(starts, 240, 1, ROW, VIEW)})[0];
		assertEquals(VIEW / 2, last + height / 2, 1e-3);
	}

	@Test
	void theScrollGlides() {
		int[] starts = starts(12, 20);
		float before = LyricsRenderer.linesLean(starts, 240, 0, ROW, VIEW);
		for (int step = 1; step <= 1000; step++) {
			float lean = LyricsRenderer.linesLean(starts, 240, step / 1000f, ROW, VIEW);
			assertTrue(lean >= before, "never back up");
			assertTrue(lean - before <= 0.2f, "no hop: " + before + " to " + lean);
			before = lean;
		}
	}

	@Test
	void rowsOfDifferentLengthsStillGlide() {
		int[] starts = {0, 18, 40, 55, 80, 100, 121, 150, 170};
		float before = LyricsRenderer.linesLean(starts, 185, 0, ROW, 40);
		for (int step = 1; step <= 1000; step++) {
			float lean = LyricsRenderer.linesLean(starts, 185, step / 1000f, ROW, 40);
			assertTrue(lean >= before && lean - before <= 0.5f, "no hop: " + before + " to " + lean);
			before = lean;
		}
	}

	@Test
	void aLineThatFitsStaysPut() {
		for (int rows = 1; rows <= 6; rows++) {
			for (int step = 0; step <= 10; step++) {
				assertEquals(0, LyricsRenderer.linesLean(starts(rows, 20), rows * 20, step / 10f, ROW, VIEW), rows + " rows");
			}
		}
		assertEquals(0, LyricsRenderer.linesLean(starts(40, 20), 800, 0.3f, ROW, Float.POSITIVE_INFINITY), "no view limit (title screen)");
		assertEquals(0, LyricsRenderer.linesLean(new int[0], 0, 0.5f, ROW, VIEW), "no rows");
		assertEquals(0, LyricsRenderer.linesLean(starts(3, 20), 60, 0, ROW, 4), "under a row of room: the spot is at the screen's edge");
		assertEquals(0, LyricsRenderer.linesLean(starts(3, 20), 60, 0, ROW, 0), "no room at all");
	}

	@Test
	void noLeanIsTheOldStack() {
		float[] r = {-1, 0, 1};
		float[] heights = {10, 30, 7};
		assertArrayEquals(LyricsRenderer.stack(r, heights), LyricsRenderer.stack(r, heights, new float[3]));
		float[] shifted = {-0.6f, 0.4f, 1.4f};
		assertArrayEquals(LyricsRenderer.stack(shifted, heights), LyricsRenderer.stack(shifted, heights, new float[3]));
	}

	@Test
	void theNeighboursMoveWithTheTallLine() {
		// The line before and the one after keep their gaps to the scrolled line
		float[] r = {-1, 0, 1};
		float[] heights = {10, 120, 10};
		float[] plain = LyricsRenderer.stack(r, heights);
		float[] leaned = LyricsRenderer.stack(r, heights, new float[] {0, -27, 0});
		for (int k = 0; k < 3; k++) {
			assertEquals(plain[k] + 27, leaned[k], 1e-3);
		}
	}

	@Test
	void theRiseToTheNextLineGlides() {
		// Rise: a tall line sung to its end gives way to a tall next line, starting out. The stack slides from one to the
		// other with no hop (shift 1 is the frame before the change, 0 the settled new line)
		float[] heights = {120, 90};
		float oldLean = LyricsRenderer.linesLean(starts(12, 20), 240, 1, ROW, VIEW);
		float newLean = LyricsRenderer.linesLean(starts(9, 20), 180, 0, ROW, VIEW);
		float[] before = null;
		for (int step = 0; step <= 200; step++) {
			float shift = 1 - step / 200f;
			float[] ys = LyricsRenderer.stack(new float[] {-1 + shift, shift}, heights, new float[] {oldLean, newLean});
			if (before != null) {
				for (int k = 0; k < 2; k++) {
					assertTrue(Math.abs(ys[k] - before[k]) < 2, "a hop at shift " + shift);
				}
			}
			before = ys;
		}
		// Settled: the new line's top row at the top of the view
		assertEquals(-VIEW / 2, before[1] - heights[1] / 2, 1e-3);
	}

	@Test
	void viewAtSizeThree() {
		// In the sky at FOV 70 a row at Size 1 is 3.4 degrees tall, so about 20 rows fit; at Size 3 about 6.6
		assertEquals(200, LyricsRenderer.linesView(true, 1, 70, 0), 3);
		assertEquals(VIEW, LyricsRenderer.linesView(true, 3, 70, 0), 1);
		// Floating, the spot sits 11 degrees above the crosshair (Height 22), so less fits above it
		assertEquals(55, LyricsRenderer.linesView(false, 3, 70, 11), 1);
		assertTrue(LyricsRenderer.linesView(false, 3, 70, 11) < LyricsRenderer.linesView(false, 3, 70, 0));
		// A low FOV fits less, and the view never comes out below nothing
		assertTrue(LyricsRenderer.linesView(true, 3, 30, 0) < LyricsRenderer.linesView(true, 3, 70, 0));
		assertEquals(0, LyricsRenderer.linesView(true, 3, 20, 15), 1e-6);
	}

	@Test
	void usualLinesNeverScroll() {
		// Three rows at the biggest Size, in the sky or floating at the usual Height and FOV: still in view as before
		float view = Math.min(LyricsRenderer.linesView(true, 3, 70, 0), LyricsRenderer.linesView(false, 3, 70, 11));
		assertEquals(0, LyricsRenderer.linesLean(starts(3, 20), 60, 0, ROW, view));
		assertEquals(0, LyricsRenderer.linesLean(starts(3, 20), 60, 1, ROW, view));
	}
}
