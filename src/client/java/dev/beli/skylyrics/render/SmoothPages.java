package dev.beli.skylyrics.render;

/**
 * Which font pages are drawn smooth. Minecraft gives every font its own pages, and a letter one of our fonts lacks
 * (Chinese, Japanese, Korean, Thai, Devanagari, an emoji) is borrowed from Minecraft's font but still put on our font's
 * pages. Those pixel letters were then blurred like our smooth ones, worst in the sky and the World layout where they
 * show many times their size. So a page of one of our fonts is smooth only for our own TrueType letters, and every
 * other letter, borrowed or Minecraft's missing-letter box, goes on a page of its own that keeps Minecraft's sharp
 * pixels and size. Read by the font mixins; render thread only.
 */
public final class SmoothPages {
	/** True while one of our own smooth letters is being put on a page. */
	private static boolean placing;

	private SmoothPages() {
	}

	/** Whether a letter for the font in {@code namespace} is one of ours to draw smooth: a TrueType letter of one of our fonts. */
	static boolean smooth(String namespace, Object bitmap) {
		return bitmap instanceof RgbaGlyph && "skylyrics".equals(namespace);
	}

	/**
	 * Starts putting {@code bitmap} on a page of the font in {@code namespace}: one of our smooth letters is marked to be
	 * stored as a picture ({@link RgbaGlyph}) and the pages hear it is one. Gives back what to hand {@link #end} once the
	 * letter is on a page (or that failed).
	 */
	public static boolean begin(String namespace, Object bitmap) {
		boolean smooth = smooth(namespace, bitmap);
		if (smooth) {
			((RgbaGlyph) bitmap).skylyrics$asPicture();
		}
		boolean before = placing;
		placing = smooth;
		return before;
	}

	/** Ends what {@link #begin} started. */
	public static void end(boolean before) {
		placing = before;
	}

	/** Whether a page made now is a smooth one: it is made for one of our smooth letters. */
	public static boolean newPageSmooth() {
		return placing;
	}

	/** Whether a page that is smooth or not takes the letter being placed: smooth pages only our smooth letters, the rest every other. */
	public static boolean takes(boolean smoothPage) {
		return smoothPage == placing;
	}
}
