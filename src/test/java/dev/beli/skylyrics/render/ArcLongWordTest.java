package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * An Arc line with one word wider than the room the view leaves (a very long word at a big Size, a long stretch of
 * Thai, which has no spaces to cut at): cutting the line into rows can't help that word, so on main it ran off both
 * sides of the screen. Now it is drawn smaller until it fits. Geometry only, in the layout's units: how long a word has
 * to be for this in a real font is a guess (about 23 letters at Size 2 in a 16:9 window at FOV 70).
 */
class ArcLongWordTest {
	private static final float SPACE = 3f;

	/** How far left or right of the block's middle any group is drawn (its tilted box), in layout units. */
	private static float reach(List<ArcLayout.Group> groups, float[] widths) {
		float worst = 0;
		for (ArcLayout.Group g : groups) {
			float half = ArcLayout.width(widths, null, g.from(), g.to(), SPACE) * g.scale() / 2;
			double a = Math.toRadians(g.angle());
			float across = (float) (half * Math.cos(a) + 4 * g.scale() * Math.abs(Math.sin(a)));
			worst = Math.max(worst, Math.abs(g.x()) + across);
		}
		return worst;
	}

	/** Every group's words, place, tilt and size, and where its words sit in it. */
	private static String dump(List<ArcLayout.Group> groups) {
		StringBuilder b = new StringBuilder();
		for (ArcLayout.Group g : groups) {
			b.append(g.from()).append('-').append(g.to()).append(' ').append(g.x()).append(',').append(g.y()).append(' ')
					.append(g.angle()).append(' ').append(g.scale()).append(' ').append(Arrays.toString(g.wordX())).append('\n');
		}
		return b.toString();
	}

	private static List<ArcLayout.Group> fit(float[] widths, long seed, float room) {
		return ArcLayout.fit(widths, new boolean[widths.length], null, SPACE, seed, ArcLayout.straight(widths.length, false), room);
	}

	@Test
	void aWordTooWideForTheViewIsDrawnSmallerToFit() {
		Random rnd = new Random(20261129);
		for (int t = 0; t < 300; t++) {
			int n = 1 + rnd.nextInt(12);
			float[] widths = new float[n];
			for (int i = 0; i < n; i++) {
				widths[i] = 6 + rnd.nextInt(35);
			}
			int at = rnd.nextInt(n);
			float room = 40 + rnd.nextInt(120);
			widths[at] = room * (3 + rnd.nextFloat() * 2); // wider than the room on a row of its own, at any group size
			List<ArcLayout.Group> groups = fit(widths, ArcLayout.seed(t, "made up " + t), room);
			assertTrue(reach(groups, widths) <= room + 1e-3f,
					"line " + t + ": reaches " + reach(groups, widths) + " with a room of " + room);
			int covered = 0;
			for (ArcLayout.Group g : groups) {
				assertEquals(covered, g.from(), "every word stays, in order");
				covered = g.to();
				assertTrue(g.scale() > 0, "still drawn");
			}
			assertEquals(n, covered);
		}
	}

	@Test
	void aLineWhoseWordsFitComesOutAsBefore() {
		float[] widths = {20, 18, 24, 16, 22, 30, 20, 18, 24, 16};
		long seed = ArcLayout.seed(1, "made up");
		List<ArcLayout.Group> plain = ArcLayout.place(widths, ArcLayout.rows(widths, new boolean[widths.length], null), SPACE, seed,
				null, ArcLayout.straight(widths.length, false));
		assertEquals(dump(plain), dump(fit(widths, seed, Float.POSITIVE_INFINITY)));
		assertEquals(dump(plain), dump(fit(widths, seed, 1000)));
	}
}
