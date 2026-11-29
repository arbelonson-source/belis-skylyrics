package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;

/**
 * The recent searches under an empty search box, measured with the game's own letter widths (see
 * {@link TranslationFitTest}): every chip inside the songs' view, in the smallest windows too.
 */
class LibraryChipsTest {
	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
	}

	private static List<int[]> chips(List<String> recent, int viewW, int viewH) {
		return LibraryScreen.chipPlaces(recent, 0, 0, viewW, viewH, (text, room) -> Ui.clipBy(text, room, TranslationFitTest::width),
				TranslationFitTest::width);
	}

	/** Made-up searches as long as a song's whole name and band typed in (the made-up library's, which a test game can search). */
	private static final List<String> LONG = List.of("deepslate lullaby night shift choir", "cherry grove waltz the quiet biomes",
			"snowy taiga morning the quiet biomes", "warped forest radio void orchard", "soul fire slowdance void orchard",
			"last light at spawn night shift choir");

	/**
	 * 320x240 is the smallest the game gives (a 1280x960 window at GUI scale 4); 320x180 is a 1280x720 window with Force
	 * Unicode Font on, which turns an odd GUI scale 3 into 4; then 1280x720 and 1920x1080 at GUI scale 3.
	 */
	private static final int[][] SCREENS = {{320, 240}, {320, 180}, {426, 240}, {640, 360}};

	@Test
	void sixLongRecentSearchesStayInsideTheView() {
		assertEquals(SkyLyricsConfig.MAX_RECENT_SEARCHES, LONG.size(), "as many searches as the library remembers");
		List<String> out = new ArrayList<>();
		List<String> missing = new ArrayList<>();
		for (int[] screen : SCREENS) {
			int viewW = LibraryScreen.viewWidth(LibraryScreen.panelW(screen[0]));
			// Spotify's songs (no strip), and Recently heard under its sign-in strip of one or two lines
			for (int strip : new int[] {0, LibraryViews.BANNER_ONE, LibraryViews.BANNER_TWO}) {
				int viewH = LibraryScreen.viewHeight(screen[1], strip);
				String where = screen[0] + "x" + screen[1] + " strip " + strip + " (view " + viewW + "x" + viewH + ")";
				List<int[]> chips = chips(LONG, viewW, viewH);
				for (int[] c : chips) {
					// 16 tall, with the keyboard's ring 2 more round it
					if (c[1] + 16 + 2 > viewH || c[0] - 2 < 0 || c[0] + c[2] + 2 > viewW) {
						out.add(where + ": chip at " + c[0] + "," + c[1] + " " + c[2] + " wide");
					}
				}
				// Three rows of two fit from 96 high: every search shows there
				if (viewH >= 34 + 2 * 22 + 16 + 2 && chips.size() < LONG.size()) {
					missing.add(where + ": " + chips.size() + " of " + LONG.size());
				}
			}
		}
		assertTrue(out.isEmpty(), out.size() + " recent search chips hang out of the songs' view (below the library under the Recently heard strip): " + out);
		assertTrue(missing.isEmpty(), "recent searches left out though there is room for them: " + missing);
	}

	@Test
	void shortSearchesKeepTheirWholeWordsAndSitSideBySide() {
		int viewW = LibraryScreen.viewWidth(LibraryScreen.panelW(320));
		List<int[]> chips = chips(List.of("rain", "moss", "beacon hum"), viewW, LibraryScreen.viewHeight(180, LibraryViews.BANNER_TWO));
		assertEquals(3, chips.size());
		for (int[] c : chips) {
			assertEquals(chips.get(0)[1], c[1], "short chips share the first row");
		}
		assertEquals(TranslationFitTest.width("beacon hum") + 16, chips.get(2)[2], "a short search is shown whole");
	}
}
