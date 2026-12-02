package dev.beli.skylyrics.render;

import org.jspecify.annotations.Nullable;

/**
 * Where Jade's block-info panel (the "Sand / Minecraft" box at the top middle) was drawn last, so the top bar can sit
 * below it instead of under or over it ({@link #clearBelow}). Jade tells it (JadeCompat) only when Jade is installed.
 */
public final class JadePanel {
	/** How far under the panel the bar goes, in GUI units. */
	static final float GAP = 3;
	/** The panel counts as showing this long after Jade last drew it (a frame is far shorter). */
	static final long FRESH_NS = 250_000_000L;

	private static volatile float[] panel;
	private static volatile long at;

	private JadePanel() {
	}

	/** Called as Jade draws its panel, with its box in GUI units. */
	public static void drawn(float x, float y, float width, float height) {
		panel = new float[] {x, y, x + width, y + height};
		at = System.nanoTime();
	}

	/** {@link #clearBelow(float[], long, long, float, float)} for the panel Jade drew last. */
	static float clearBelow(float barLeft, float barRight, long now) {
		return clearBelow(panel, at, now, barLeft, barRight);
	}

	/**
	 * Where a top bar spanning {@code barLeft}..{@code barRight} goes: just below the panel when Jade drew it lately and it
	 * reaches the bar's width, else 0 (no need to move).
	 *
	 * @param panel Jade's panel (left, top, right, bottom), null if Jade never drew one
	 * @param drawnAt when it was drawn, in nanoTime
	 */
	static float clearBelow(float @Nullable [] panel, long drawnAt, long now, float barLeft, float barRight) {
		if (panel == null || now - drawnAt > FRESH_NS || panel[2] <= barLeft || panel[0] >= barRight) {
			return 0;
		}
		return panel[3] + GAP;
	}
}
