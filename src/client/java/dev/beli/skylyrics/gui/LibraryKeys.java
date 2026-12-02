package dev.beli.skylyrics.gui;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.config.SkyLyricsConfig.LibraryView;

/** Small keyboard and hover decisions of the song library, kept free of the screen so they can be tested. */
final class LibraryKeys {
	private LibraryKeys() {
	}

	/** Space plays the chosen song, unless it is being typed into the search box or nothing is chosen. */
	static boolean spacePlays(boolean typing, int selected, int count) {
		return !typing && selected >= 0 && selected < count;
	}

	/** Moves the keyboard focus over {@code count} buttons, wrapping; from nothing it lands on the first (or last going back). */
	static int nextButton(int current, int count, int dir) {
		if (count <= 0) {
			return -1;
		}
		if (current < 0) {
			return dir > 0 ? 0 : count - 1;
		}
		return Math.floorMod(current + dir, count);
	}

	/** The chosen cover after the mouse moved: the one under it, or the same as before when it is over none. */
	static int afterHover(int selected, int hit) {
		return hit >= 0 ? hit : selected;
	}

	/**
	 * The chosen cover on the shelf after a frame, {@code hit} being the one under the mouse (-1 for none) and
	 * {@code wheeled} whether the wheel has scrolled the shelf since the last key. Once the wheel has slid the shelf under
	 * a mouse that stays put, the cover under it is chosen (its name shows), as if the mouse had moved there
	 * ({@link #afterHover}); before that a still mouse leaves the keyboard's choice alone.
	 */
	static int afterShelfFrame(int selected, int hit, boolean wheeled) {
		return wheeled ? afterHover(selected, hit) : selected;
	}

	/** How long after a click opened a playlist a second click is still part of the same double-click. */
	static final long DOUBLE_CLICK_NS = 400_000_000L;

	/** The search shelf still shows the answer to an older query while a new one is being typed: it can't be chosen. */
	static boolean staleResults(boolean searchView, boolean searchDirty) {
		return searchView && searchDirty;
	}

	/** Whether the shelf may ask for its next page: not while it still shows an older search's answer, which is about to be thrown away. */
	static boolean mayLoadMore(boolean searchView, boolean searchDirty) {
		return !staleResults(searchView, searchDirty);
	}

	/**
	 * Which section tab a click at {@code mx} on the tabs' line picks: the tabs are {@code widths} wide, the first at
	 * {@code left} and each {@code gap} from the next; -1 for none. None either for the second click of a double-click on
	 * "‹ Playlists", which sits where the first tabs are: {@code sinceBackNs} after that button closed the playlist, the
	 * click is still the same double-click (see {@link #tooSoonAfterOpen}), so it stays on the playlists.
	 */
	static int sectionAt(double mx, int left, int[] widths, int gap, long sinceBackNs) {
		if (tooSoonAfterOpen(sinceBackNs)) {
			return -1;
		}
		int x = left;
		for (int i = 0; i < widths.length; i++) {
			if (mx >= x && mx < x + widths[i]) {
				return i;
			}
			x += widths[i] + gap;
		}
		return -1;
	}

	/** A click this soon after one opened a playlist is the double-click's second half and must not pick a song of it. */
	static boolean tooSoonAfterOpen(long sinceOpenNs) {
		return sinceOpenNs >= 0 && sinceOpenNs < DOUBLE_CLICK_NS;
	}

	/**
	 * Moves the keyboard over the header stops (the Open Music tab button, the grid/shelf/carousel buttons, the recent
	 * searches): back goes toward the first and stays there, forward past the last leaves them for the songs (-1).
	 */
	static int stopMove(int current, int count, int dir) {
		if (count <= 0) {
			return -1;
		}
		int to = current + dir;
		return to < 0 ? 0 : to >= count ? -1 : to;
	}

	/** Where the keyboard lands on the header stops: the first recent search when there are no songs to look at, else the current view's button. */
	static int enterStop(boolean hasSongs, int viewStop, int firstChip) {
		return !hasSongs && firstChip >= 0 ? firstChip : viewStop;
	}

	/** Whether Up has nowhere left to go in the songs: none chosen, the top row of a grid or of a shelf column, or any carousel. */
	static boolean atTop(dev.beli.skylyrics.config.SkyLyricsConfig.LibraryView view, int selected, int cols, int shelfRows) {
		if (selected < 0) {
			return true;
		}
		return switch (view) {
			case GRID -> selected < cols;
			case SHELF -> LibraryViews.shelfRow(selected, shelfRows) == 0;
			case CAROUSEL -> true;
		};
	}

	/** Where the keyboard goes when an opened playlist closes: back on the playlist it was opened from, or nowhere. */
	static int afterClose(int openedFrom, int count) {
		return openedFrom < 0 || count <= 0 ? -1 : Math.min(openedFrom, count - 1);
	}

	/**
	 * The header stop the keyboard is on once Esc has closed a playlist, from {@code stop} (-1 for none): off the header,
	 * so it is back on the playlist's card like Esc from the songs, and the Narrator names the playlist and the section.
	 */
	static int stopAfterClose(int stop) {
		return -1;
	}

	/**
	 * Whether an arrow takes the keyboard onto the line under the songs that says why the next page failed (where Enter
	 * tries again, as a click does): the arrow toward that line ({@code towardIt}, see {@link #towardFooter}), from a card
	 * it can't move past ({@code stuck}), while the line shows ({@code failed}).
	 */
	static boolean ontoFooter(boolean towardIt, boolean stuck, boolean failed) {
		return towardIt && stuck && failed;
	}

	/** Whether Enter (or Space) presses Try again: on the line under the songs, or in an empty list that failed to load. */
	static boolean triesAgain(boolean onFooter, boolean emptyAndFailed) {
		return onFooter || emptyAndFailed;
	}

	/**
	 * The arrow that goes past the last card onto the line after the songs: Down under the grid, Right after the shelf's
	 * last column, and Right (or Down, which also goes on to the next cover there) after the carousel's last cover.
	 */
	static boolean towardFooter(LibraryView view, boolean right, boolean down) {
		return switch (view) {
			case GRID -> down;
			case SHELF -> right;
			case CAROUSEL -> right || down;
		};
	}

	/**
	 * Where the arrow that reached the line after the songs takes the keyboard once the page tried again has come: on
	 * from card {@code selected} the way it went, onto the first new card (a row down in a grid {@code cols} wide, a column
	 * on along a shelf {@code shelfRows} high, the next cover in the carousel).
	 */
	static int pastCard(LibraryView view, int selected, int cols, int shelfRows, int count) {
		return switch (view) {
			case GRID -> LibraryGrid.move(selected, cols, count);
			case SHELF -> LibraryViews.shelfMove(selected, 1, 0, shelfRows, count);
			case CAROUSEL -> LibraryGrid.move(selected, 1, count);
		};
	}

	/** Backspace takes the last letter off the search: with the keyboard in the search box, and something in it. */
	static boolean backspaceEdits(boolean typing, String query) {
		return typing && !query.isEmpty();
	}

	/**
	 * Whether the keyboard is in the search box after a recent search is picked (a click on it, or Enter with the keyboard
	 * on it): it is, as if the search had been typed there, so Backspace takes a letter off at once as typed letters go on.
	 */
	static boolean typingAfterRecentSearch() {
		return true;
	}

	/** Home, End, Page Up and Page Down among the songs. */
	enum Jump { HOME, END, PAGE_UP, PAGE_DOWN }

	/** The jump a key makes among the songs, or null for any other key. */
	static @Nullable Jump jumpOf(int key) {
		return switch (key) {
			case InputConstants.KEY_HOME -> Jump.HOME;
			case InputConstants.KEY_END -> Jump.END;
			case InputConstants.KEY_PAGEUP -> Jump.PAGE_UP;
			case InputConstants.KEY_PAGEDOWN -> Jump.PAGE_DOWN;
			default -> null;
		};
	}

	/**
	 * Home and End stay in the search box while it is being typed in, as Left and Right do (they are a text box's keys);
	 * Page Up and Page Down leave it for the songs, as Up and Down do.
	 */
	static boolean jumpsWhileTyping(Jump jump) {
		return jump == Jump.PAGE_UP || jump == Jump.PAGE_DOWN;
	}

	/**
	 * Where a jump takes the keyboard among {@code count} cards from {@code selected} (-1 for none): Home to the first,
	 * End to the last one loaded (the next page then loads, as after an arrow there), Page Up and Page Down {@code page}
	 * cards back or on (a screenful: whole rows of the grid, columns of the shelf, the covers the carousel shows), never
	 * past either end. With no card chosen yet they start at the first, as the arrows do; End still goes to the last.
	 */
	static int jump(Jump jump, int selected, int count, int page) {
		if (count <= 0) {
			return -1;
		}
		int from = Math.min(selected, count - 1);
		return switch (jump) {
			case HOME -> 0;
			case END -> count - 1;
			case PAGE_UP -> from < 0 ? 0 : Math.max(0, from - page);
			case PAGE_DOWN -> from < 0 ? 0 : Math.min(count - 1, from + page);
		};
	}
}
