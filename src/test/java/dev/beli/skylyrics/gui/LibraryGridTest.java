package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

class LibraryGridTest {
	@Test
	void coversFillTheRowWithoutSpillingOver() {
		for (int width : new int[] {20, 56, 120, 436, 600}) {
			int cols = LibraryGrid.columns(width);
			int cell = LibraryGrid.cellWidth(width);
			assertTrue(cols >= 1);
			assertTrue(cols * cell + (cols - 1) * LibraryGrid.GAP <= Math.max(width, cell), "width " + width);
			assertTrue(cols == 1 || cell >= LibraryGrid.COVER, "width " + width);
		}
		assertEquals(6, LibraryGrid.columns(436));
	}

	@Test
	void selectionStaysOnTheGrid() {
		assertEquals(-1, LibraryGrid.move(3, 1, 0));
		assertEquals(0, LibraryGrid.move(-1, 7, 10));
		assertEquals(8, LibraryGrid.move(1, 7, 10));
		assertEquals(5, LibraryGrid.move(5, 7, 10));
		assertEquals(0, LibraryGrid.move(0, -1, 10));
	}

	@Test
	void coversPopInWithASmallOvershoot() {
		assertEquals(0, LibraryGrid.popIn(-1));
		assertEquals(1, LibraryGrid.popIn(2));
		float peak = 0;
		for (float t = 0; t <= 1; t += 0.01f) {
			peak = Math.max(peak, LibraryGrid.popIn(t));
		}
		assertTrue(peak > 1 && peak < 1.15f, "peak " + peak);
	}

	@Test
	void placeholderColourIsSteadyPerName() {
		assertEquals(LibraryGrid.hue("Rainy cabin"), LibraryGrid.hue("Rainy cabin"));
		float h = LibraryGrid.hue("anything");
		assertTrue(h >= 0 && h < 1);
	}

	private static dev.beli.skylyrics.media.LibraryItem song(String title, String artists) {
		return new dev.beli.skylyrics.media.LibraryItem("id", "spotify:track:id", title, artists, "", "", 0, "");
	}

	private static dev.beli.skylyrics.media.Track playing(String title, String artist) {
		return new dev.beli.skylyrics.media.Track(title, artist, "", 0, "", "spotify");
	}

	@Test
	void theSongPlayingNowIsFoundEvenWhenThePlayerListsArtistsDifferently() {
		assertTrue(LibraryGrid.isPlaying(song("Neon Skyline", "SkyLyrics Demo"), playing("Neon Skyline", "SkyLyrics Demo")));
		assertTrue(LibraryGrid.isPlaying(song("Glass Over", "Ana, The Quiet Birds"), playing("glass over ", "The Quiet Birds")));
		assertTrue(LibraryGrid.isPlaying(song("Glass Over", "Ana, Bo"), playing("Glass Over", "Bo & Ana")));
		assertTrue(LibraryGrid.isPlaying(song("Glass Over", "Ana"), playing("Glass Over", "")));
	}

	@Test
	void otherSongsAreNotMarkedAsPlaying() {
		assertFalse(LibraryGrid.isPlaying(song("Glass Over", "Ana"), playing("Glass Over", "Someone Else")));
		assertFalse(LibraryGrid.isPlaying(song("Glass Over", "Ana"), playing("Lantern Home", "Ana")));
		assertFalse(LibraryGrid.isPlaying(song("Glass Over", "Ana"), dev.beli.skylyrics.media.Track.NONE));
	}

	@Test
	void aSongOfTheSameNameByAnArtistWhoseNameHoldsThePlayingOnesIsNotMarked() {
		// "Intro" or "Home" by Ana playing: the "Intro" of Dianara, or of Banana Club, isn't the song playing; the moving
		// bars went on every card of that name whose artist had "ana" anywhere in it
		assertFalse(LibraryGrid.isPlaying(song("Glass Over", "Dianara"), playing("Glass Over", "Ana")));
		assertFalse(LibraryGrid.isPlaying(song("Glass Over", "Banana Club, Bo"), playing("Glass Over", "Ana")));
		assertFalse(LibraryGrid.isPlaying(song("Glass Over", "Mo"), playing("Glass Over", "M")));
		// the whole name is still found among several, however they are joined
		assertTrue(LibraryGrid.isPlaying(song("Glass Over", "Bo x Ana"), playing("Glass Over", "Ana")));
		assertTrue(LibraryGrid.isPlaying(song("Glass Over", "The Quiet Birds feat. Ana"), playing("Glass Over", "ana")));
		assertTrue(LibraryGrid.isPlaying(song("Glass Over", "Ana (Live Band)"), playing("Glass Over", "Ana")));
	}

	@Test
	void thePlayingBarsStayInsideTheirBadge() {
		for (int i = 0; i < 3; i++) {
			for (float clock = 0; clock < 5; clock += 0.05f) {
				float h = LibraryGrid.bar(i, clock);
				assertTrue(h >= 0.3f - 1e-6f && h <= 1 + 1e-6f);
			}
		}
	}

	@Test
	void aLongPageDoesNotKeepItsTailHidden() {
		assertEquals(10f, LibraryGrid.revealAt(10f, 0, 0.03f), 1e-4);
		assertEquals(10.09f, LibraryGrid.revealAt(10f, 3, 0.03f), 1e-4);
		assertEquals(10f + LibraryGrid.STAGGER_COVERS * 0.03f, LibraryGrid.revealAt(10f, 500, 0.03f), 1e-4);
	}

	@Test
	void aFailedPageSaysSoWhereTheLoadingLineWas() {
		// 50 liked songs in rows of 6 cards 88 tall, 3 px padding: the view scrolls to the bottom of this height
		int rows = LibraryGrid.contentHeight(50, 6, 88, 3, false, false);
		assertEquals(9 * (88 + LibraryGrid.GAP) - LibraryGrid.GAP + 6, rows);
		assertEquals(rows + LibraryGrid.FOOTER, LibraryGrid.contentHeight(50, 6, 88, 3, true, false));
		// the next page failed: its message (a click on it tries again) takes the Loading line's place, inside what can be scrolled to
		assertEquals(rows + LibraryGrid.FOOTER, LibraryGrid.contentHeight(50, 6, 88, 3, false, true),
				"a failed page's message needs the room under the last row, or it sits below the bottom of the scroll");
		assertEquals(6, LibraryGrid.contentHeight(0, 6, 88, 3, false, false));
	}

	@Test
	void downWithNothingBelowLoadsTheNextPage() {
		// 50 songs in rows of 6: the last row holds 2, so from song 46 (row 7, column 3) Down has nowhere to go
		int cellH = 88, viewH = 236, content = LibraryGrid.contentHeight(50, 6, cellH, 3, false, false);
		assertEquals(45, LibraryGrid.move(45, 6, 50));
		float scroll = 7 * (cellH + LibraryGrid.GAP) + cellH - viewH; // row 7 scrolled into view at the bottom
		assertTrue(LibraryGrid.nearEnd(scroll, viewH, content, cellH, 45, 50, 6),
				"Down is stuck on song 46 of 50, so the next page must load or the list seems to end there");
		// the middle of the list loads nothing yet
		assertFalse(LibraryGrid.nearEnd(0, viewH, content, cellH, 10, 50, 6));
		// scrolled to the bottom by the mouse still loads, with nothing chosen too
		assertTrue(LibraryGrid.nearEnd(content - viewH, viewH, content, cellH, -1, 50, 6));
	}

	@Test
	void theNarratorsPlaceAndResultCountTakeInTheSongsStillToCome() {
		// the made-up library's 28 liked songs come 12 a page: two pages in, the last card loaded is "24 of 28", not
		// "24 of 24" as if the list ended there (and a search finding 20 says "20 results", not "12 results")
		var second = new dev.beli.skylyrics.media.SpotifyLibrary.Page<>(java.util.Collections.nCopies(12, "song"), 28, 12);
		assertEquals(28, LibraryGrid.listSize(24, second.next(), second.total()));
		var firstHits = new dev.beli.skylyrics.media.SpotifyLibrary.Page<>(java.util.Collections.nCopies(12, "song"), 20, 0);
		assertEquals(20, LibraryGrid.listSize(12, firstHits.next(), firstHits.total()));
		// Spotify sent 50 of 300 liked songs and 2 of them were left out (local files): 48 cards and 250 to come
		assertEquals(298, LibraryGrid.listSize(48, 50, 300));
		// the last page is in: exactly the cards that show, even when Spotify's count was off
		assertEquals(27, LibraryGrid.listSize(27, -1, 28));
		// songs unliked while scrolling made Spotify's count smaller than what already shows
		assertEquals(60, LibraryGrid.listSize(60, 60, 50));
		assertEquals(0, LibraryGrid.listSize(0, 0, 0));
	}

	@Test
	void aChoicePastTheEndOfAShorterListComesBackOnTheArrows() {
		// the list was swapped for a shorter one under the keyboard: card 10 chosen, 3 cards now
		assertEquals(2, LibraryGrid.move(9, 1, 3), "Right");
		assertEquals(2, LibraryGrid.move(9, -1, 3), "Left");
		assertEquals(2, LibraryGrid.move(9, -6, 3), "Up");
	}

	@Test
	void downNeverCutsTheBottomOfTheChosenCardsArtistLine() {
		// The grid is drawn 3 px below the view's top (room for a hovered card's glow), but Down scrolled as if it started at
		// the top: the chosen card ended 3 px below the view, and its artist line lost its bottom row of pixels
		List<String> cut = new ArrayList<>();
		for (int[] screen : new int[][] {{320, 240}, {320, 180}, {426, 240}, {640, 360}, {960, 540}}) {
			for (int strip : new int[] {0, LibraryViews.BANNER_ONE, LibraryViews.BANNER_TWO}) {
				int viewW = LibraryScreen.viewWidth(LibraryScreen.panelW(screen[0]));
				int viewH = LibraryScreen.viewHeight(screen[1], strip);
				int cols = LibraryGrid.columns(viewW), cellH = LibraryScreen.cellHeight(viewW);
				if (cellH + 2 * LibraryGrid.PAD > viewH) {
					continue; // no card fits whole: the smallest window under the two-line Recently heard strip
				}
				int songs = 48;
				float max = Math.max(0, LibraryGrid.contentHeight(songs, cols, cellH, LibraryGrid.PAD, false, false) - viewH);
				float target = 0;
				// Down from the first card to the last row, then Up back to the top
				List<Integer> picks = new ArrayList<>();
				for (int i = 0; i < songs; i += cols) {
					picks.add(i);
				}
				for (int i = songs - 1 - (songs - 1) % cols; i >= 0; i -= cols) {
					picks.add(i);
				}
				for (int picked : picks) {
					target = Mth.clamp(LibraryGrid.reveal(target, picked, cols, cellH, viewH, LibraryGrid.PAD), 0, max);
					int top = LibraryGrid.PAD + (picked / cols) * (cellH + LibraryGrid.GAP) - Math.round(target);
					if (top < 0 || top + cellH > viewH) {
						cut.add(screen[0] + "x" + screen[1] + " strip " + strip + ": card " + picked + " drawn " + top + " to " + (top + cellH) + " in a view " + viewH + " high");
					}
				}
			}
		}
		assertTrue(cut.isEmpty(), "the chosen card is cut by the edge of the view: " + cut);
	}

	@Test
	void aCardThatFitsShowsWholeWhenThePaddingAroundItDoesNot() {
		// A view just a few pixels taller than a card: room for the card but not for the 3 px kept above and below it as
		// well. Down kept the room below and cut the card's top (its cover and the ring round it), Up the other way round
		List<String> cut = new ArrayList<>();
		int seen = 0;
		for (int width = 200; width <= 480; width++) {
			for (int height = 150; height <= 330; height++) {
				for (int strip : new int[] {0, LibraryViews.BANNER_ONE, LibraryViews.BANNER_TWO}) {
					int viewW = LibraryScreen.viewWidth(LibraryScreen.panelW(width));
					int viewH = LibraryScreen.viewHeight(height, strip);
					int cols = LibraryGrid.columns(viewW), cellH = LibraryScreen.cellHeight(viewW);
					if (cellH > viewH || cellH + 2 * LibraryGrid.PAD <= viewH) {
						continue; // no card fits, or one fits with its padding too (the test above)
					}
					seen++;
					int songs = 24;
					float max = Math.max(0, LibraryGrid.contentHeight(songs, cols, cellH, LibraryGrid.PAD, false, false) - viewH);
					float target = 0;
					List<Integer> picks = new ArrayList<>();
					for (int i = 0; i < songs; i += cols) {
						picks.add(i);
					}
					for (int i = songs - 1 - (songs - 1) % cols; i >= 0; i -= cols) {
						picks.add(i);
					}
					for (int picked : picks) {
						target = Mth.clamp(LibraryGrid.reveal(target, picked, cols, cellH, viewH, LibraryGrid.PAD), 0, max);
						int top = LibraryGrid.PAD + (picked / cols) * (cellH + LibraryGrid.GAP) - Math.round(target);
						if (top < 0 || top + cellH > viewH) {
							cut.add(width + "x" + height + " strip " + strip + ": card " + picked + " drawn " + top + " to " + (top + cellH)
									+ " in a view " + viewH + " high");
						}
					}
				}
			}
		}
		assertTrue(seen > 0, "no window size has a view this tight");
		assertTrue(cut.isEmpty(), cut.size() + " cut cards, the first: " + cut.subList(0, Math.min(10, cut.size())));
	}

	@Test
	void pageUpAndPageDownMoveByTheRowsTheViewShows() {
		// 1920x1080 at GUI scale 2: two rows of six cards 88 high in a view 236 high
		int viewW = LibraryScreen.viewWidth(LibraryScreen.panelW(960));
		assertEquals(2, LibraryGrid.pageRows(LibraryScreen.viewHeight(540, 0), LibraryScreen.cellHeight(viewW), LibraryGrid.PAD));
		// The smallest window shows one whole row, and a view too small for one still moves a row
		int small = LibraryScreen.viewWidth(LibraryScreen.panelW(320));
		assertEquals(1, LibraryGrid.pageRows(LibraryScreen.viewHeight(240, 0), LibraryScreen.cellHeight(small), LibraryGrid.PAD));
		assertEquals(1, LibraryGrid.pageRows(40, 88, LibraryGrid.PAD));
	}

	@Test
	void aFiveThousandSongListLaysOutOnlyTheRowsInView() {
		int cellH = 80;
		int viewH = 200;
		int cols = 6;
		int n = 5000;
		for (int scroll : new int[] {0, 1, 40, 91, 500, 40_000, 69_000}) {
			int[] r = LibraryGrid.visibleRange(scroll, viewH, cellH, cols, n, LibraryGrid.PAD);
			int from = n;
			int to = 0;
			for (int i = 0; i < n; i++) {
				int y = LibraryGrid.PAD - scroll + (i / cols) * (cellH + LibraryGrid.GAP);
				if (!(y + cellH < 0 || y > viewH)) {
					from = Math.min(from, i);
					to = i + 1;
				}
			}
			if (to > 0) {
				assertTrue(r[0] <= from && r[1] >= to, "covers every card in view at " + scroll);
			}
			assertTrue(r[1] - r[0] <= (viewH / (cellH + LibraryGrid.GAP) + 3) * cols, "bounded at " + scroll + ": " + (r[1] - r[0]));
		}
	}
}
