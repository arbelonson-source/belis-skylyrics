package dev.beli.skylyrics.gui;

import java.util.Locale;

import dev.beli.skylyrics.media.LibraryItem;
import dev.beli.skylyrics.media.Track;

/** The sums behind the song library's grid of covers, kept apart from drawing so they can be tested. */
final class LibraryGrid {
	static final int COVER = 56;
	static final int GAP = 8;

	private LibraryGrid() {
	}

	/** How many covers fit side by side in {@code width}, always at least one. */
	static int columns(int width) {
		return Math.max(1, (width + GAP) / (COVER + GAP));
	}

	/** How wide each cover gets once the row is stretched to fill {@code width}. */
	static int cellWidth(int width) {
		int cols = columns(width);
		return Math.max(1, (width - (cols - 1) * GAP) / cols);
	}

	/** Where the selection lands after moving by {@code step}, staying on the grid. */
	static int move(int selected, int step, int count) {
		if (count <= 0) {
			return -1;
		}
		if (selected < 0) {
			return 0;
		}
		if (selected >= count) {
			// Left over from a longer list that was swapped for this one: come back to its end instead of staying out of reach
			return count - 1;
		}
		int next = selected + step;
		return next < 0 || next >= count ? selected : next;
	}

	/**
	 * How many cards the list has altogether, for the Narrator's "3 of 40" and "40 results": the {@code loaded} cards
	 * plus the ones still to come, which Spotify counts in {@code total} past {@code next} (where the next page starts,
	 * -1 once the last page is in). Entries left out of a loaded page (local files, repeats) are not counted.
	 */
	static int listSize(int loaded, int next, int total) {
		return next < 0 ? loaded : loaded + Math.max(0, total - next);
	}

	/** Room above and below the grid, so a hovered card's glow isn't cut off at the edge. */
	static final int PAD = 3;

	/**
	 * Scrolls the least that brings card {@code selected} of a grid {@code cols} wide wholly into a view {@code viewH} tall,
	 * the grid being drawn {@code pad} below the view's top: with that room kept above and below the card, as at the grid's
	 * two ends. Without the room below, Down left the chosen card {@code pad} past the view's bottom, its artist line cut.
	 * In a view with room for the card but not for both, the room below gives way first, then the room above, never the
	 * card: the ring round a chosen card is drawn just above it.
	 */
	static float reveal(float scrollTarget, int selected, int cols, int cellH, int viewH, int pad) {
		int y = (selected / cols) * (cellH + GAP);
		if (cellH <= viewH && cellH + 2 * pad > viewH) {
			return y + Math.max(0, cellH + pad - viewH);
		}
		if (y < scrollTarget) {
			return y;
		}
		if (y + cellH + 2 * pad > scrollTarget + viewH) {
			return y + cellH + 2 * pad - viewH;
		}
		return scrollTarget;
	}

	/** How many whole rows of cards {@code cellH} tall fit in a view {@code viewH} tall with {@code pad} above and below, at least one. */
	static int pageRows(int viewH, int cellH, int pad) {
		return Math.max(1, (viewH - 2 * pad + GAP) / (cellH + GAP));
	}

	/**
	 * The cards {@code [from, to)} (as {@code {from, to}}) a grid scrolled {@code scroll} down shows in a view {@code viewH} tall
	 * ({@code pad} above): a card whose row touches the view. The frame lays out only these, however long the list is.
	 */
	static int[] visibleRange(int scroll, int viewH, int cellH, int cols, int count, int pad) {
		int step = cellH + GAP;
		int first = Math.max(0, Math.floorDiv(scroll - pad - cellH + step - 1, step));
		int lastRow = Math.floorDiv(viewH + scroll - pad, step);
		int from = Math.min(count, first * cols);
		int to = Math.max(from, Math.min(count, (lastRow + 1) * cols));
		return new int[] {from, to};
	}

	/** Room under the last row for one line: "Loading…" while the next page comes, or why it failed (a click on it, or Enter with the keyboard on it, tries again). */
	static final int FOOTER = 16;

	/** Height of {@code count} cards in rows of {@code cols} with {@code pad} above and below, plus the line under them while a page loads or after one failed. */
	static int contentHeight(int count, int cols, int cellH, int pad, boolean loading, boolean failed) {
		int rows = (count + cols - 1) / cols;
		// A failed page's message takes the Loading line's place: without its room it would sit below the bottom of the scroll
		return Math.max(0, rows * (cellH + GAP) - GAP) + 2 * pad + (loading || failed ? FOOTER : 0);
	}

	/**
	 * Whether the next page should load: the view is scrolled close to the end of the {@code contentH} tall grid, or the
	 * chosen card has nothing below it (Down stays put there, so the keyboard alone would never scroll to the end).
	 */
	static boolean nearEnd(float scrollTarget, int viewH, int contentH, int cellH, int selected, int count, int cols) {
		return scrollTarget + viewH > contentH - cellH || selected >= 0 && selected + cols >= count;
	}

	/** Covers of one page pop in one after another, but only the first few; a long page must not keep its tail hidden for seconds. */
	static final int STAGGER_COVERS = 12;

	/** When card {@code index} of a freshly loaded page starts showing, given the clock now. */
	static float revealAt(float clock, int index, float stagger) {
		return clock + Math.min(index, STAGGER_COVERS) * stagger;
	}

	/** Eases 0..1 to 0..1, overshooting a little near the end, so covers pop in. */
	static float popIn(float t) {
		if (t <= 0) {
			return 0;
		}
		if (t >= 1) {
			return 1;
		}
		float c1 = 1.70158f;
		float u = t - 1;
		return 1 + (c1 + 1) * u * u * u + c1 * u * u;
	}

	/** A steady colour for a cover that has no picture yet, picked from the album or playlist name. */
	static float hue(String name) {
		return (name.hashCode() & 0xFFFF) / 65536f;
	}

	/**
	 * True if this is the song playing now. Players list several artists differently
	 * ("A, B", "A & B" or just "A"), so one artist in common is enough: a whole name, not part of another one ("Ana" is
	 * not in "Dianara").
	 */
	static boolean isPlaying(LibraryItem item, Track track) {
		if (track.isNone() || !item.title().strip().equalsIgnoreCase(track.title().strip())) {
			return false;
		}
		if (track.artist().isBlank()) {
			return true;
		}
		String artists = item.artists().toLowerCase(Locale.ROOT);
		for (String name : track.artist().toLowerCase(Locale.ROOT).split(",|&|\\bfeat\\.")) {
			if (!name.isBlank() && hasName(artists, name.strip())) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code name} is in {@code artists} with no letter or digit right before or after it. */
	private static boolean hasName(String artists, String name) {
		for (int at = artists.indexOf(name); at >= 0; at = artists.indexOf(name, at + 1)) {
			int end = at + name.length();
			if ((at == 0 || !Character.isLetterOrDigit(artists.codePointBefore(at)))
					&& (end == artists.length() || !Character.isLetterOrDigit(artists.codePointAt(end)))) {
				return true;
			}
		}
		return false;
	}

	/** Height, 0 to 1, of bar {@code i} of the little moving bars on the song playing now. */
	static float bar(int i, float clock) {
		return 0.3f + 0.7f * (float) Math.abs(Math.sin(clock * (4.3f + i * 1.9f) + i * 1.1f));
	}
}
