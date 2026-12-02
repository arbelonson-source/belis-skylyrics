package dev.beli.skylyrics.render;

import org.jspecify.annotations.Nullable;

/**
 * Where the block-info panel of Jade or WTHIT (the "Sand / Minecraft" box at the top middle) was drawn last, so the top
 * bar can sit below it instead of under or over it ({@link #clearBelow}). Each tells it (JadeCompat, WthitCompat) only
 * when it is installed; each keeps its own box, and the bar goes below the lower one.
 */
public final class TopPanel {
	/** How far under the panel the bar goes, in GUI units. */
	static final float GAP = 3;
	/** The panel counts as showing this long after it was last drawn (a frame is far shorter). */
	static final long FRESH_NS = 250_000_000L;

	/** The mods that draw a panel; each owns one slot. */
	public enum Source {
		JADE, WTHIT
	}

	private static final float[][] PANELS = new float[Source.values().length][];
	private static final long[] AT = new long[Source.values().length];

	private TopPanel() {
	}

	/** Called as Jade or WTHIT draws its panel, with its box in GUI units. */
	public static void drawn(Source source, float x, float y, float width, float height) {
		PANELS[source.ordinal()] = new float[] {x, y, x + width, y + height};
		AT[source.ordinal()] = System.nanoTime();
	}

	/** {@link #drawn} for a box WTHIT gives in its own scaled space (its overlay scale is applied on top of the GUI). */
	public static void drawnScaled(Source source, float x, float y, float width, float height, float scale) {
		float s = Math.max(0.01f, scale);
		drawn(source, x * s, y * s, width * s, height * s);
	}

	/** {@link #clearBelow(float[][], long[], long, float, float)} for the panels drawn last. */
	static float clearBelow(float barLeft, float barRight, long now) {
		return clearBelow(PANELS, AT, now, barLeft, barRight);
	}

	/** The lowest {@link #clearBelow(float[], long, long, float, float)} of the panels (one per source, null if never drawn). */
	static float clearBelow(float[][] panels, long[] drawnAt, long now, float barLeft, float barRight) {
		float below = 0;
		for (int i = 0; i < panels.length; i++) {
			below = Math.max(below, clearBelow(panels[i], drawnAt[i], now, barLeft, barRight));
		}
		return below;
	}

	/**
	 * Where a top bar spanning {@code barLeft}..{@code barRight} goes: just below the panel when it was drawn lately and it
	 * reaches the bar's width, else 0 (no need to move).
	 *
	 * @param panel the panel (left, top, right, bottom), null if never drawn
	 * @param drawnAt when it was drawn, in nanoTime
	 */
	static float clearBelow(float @Nullable [] panel, long drawnAt, long now, float barLeft, float barRight) {
		if (panel == null || now - drawnAt > FRESH_NS || panel[2] <= barLeft || panel[0] >= barRight) {
			return 0;
		}
		return panel[3] + GAP;
	}
}
