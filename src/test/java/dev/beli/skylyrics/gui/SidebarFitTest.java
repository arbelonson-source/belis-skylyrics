package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The settings' sidebar in every window the game allows down to 320x180 (Force Unicode Font turns 1280x720 at GUI scale
 * 3 into 4): the search box, the five tabs and, under a line, the Lyrics switch, none on top of another. Before, the tabs
 * kept their full size and ran under the switch in any window less than 216 tall (320x180, 341x192 from 1366x768, 320x200
 * from 1280x800): About lay under the switch's name, the line crossed Display, and a click on the switch opened one of
 * those tabs instead. The tabs' height doesn't depend on the language (their names are on one line, TranslationPlacesTest),
 * nor does the switch's (its name fits beside it, TranslationFitTest).
 */
class SidebarFitTest {
	/** Smaller than this the tab names (8 px letters) would touch their highlight's edges. */
	private static final int LEAST_TAB_H = 10;

	@Test
	void theTabsStayBetweenTheSearchBoxAndTheLyricsSwitchAtEverySize() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			List<String> wrong = new ArrayList<>();
			for (int width : new int[] {320, 341, 427, 480}) {
				for (int height = 180; height <= 320; height++) {
					s.size(width, height);
					int py = s.get("py");
					int ph = s.get("ph");
					Controls.Row lyrics = s.get("masterToggle");
					int step = SkyLyricsScreen.tabStep(ph), tabH = SkyLyricsScreen.tabHeight(ph);
					int line = py + ph - SkyLyricsScreen.SWITCH_LINE;
					int above = py + SkyLyricsScreen.SEARCH_Y + SkyLyricsScreen.SEARCH_H;
					String at = width + "x" + height + ": ";
					if (tabH < LEAST_TAB_H) {
						wrong.add(at + "tabs " + tabH + " tall");
					}
					if (step < tabH) {
						wrong.add(at + "tabs " + tabH + " tall only " + step + " apart");
					}
					int first = py + SkyLyricsScreen.TABS_Y;
					if (first < above) {
						wrong.add(at + "the first tab starts at " + first + ", in the search box (to " + above + ")");
					}
					int lastEnd = first + (5 - 1) * step + tabH;
					if (lastEnd > line) {
						wrong.add(at + "About ends at " + lastEnd + ", " + (lastEnd - line) + " px past the line over the switch");
					}
					if (lyrics.y <= line || lyrics.y + lyrics.height() > py + ph) {
						wrong.add(at + "the switch " + lyrics.y + " to " + (lyrics.y + lyrics.height()) + ", the line at " + line
								+ ", the panel's bottom at " + (py + ph));
					}
				}
			}
			assertTrue(wrong.isEmpty(), wrong.size() + " sizes wrong, the first: " + wrong.subList(0, Math.min(8, wrong.size())));
		}
	}

	@Test
	void aClickOnEachTabOpensItAndOneOnTheSwitchFlipsIt() throws Exception {
		// 320x180, Force Unicode Font at 1280x720; 341x192, at 1366x768; 427x240, the usual 1280x720 at GUI scale 3
		for (int[] size : new int[][] {{320, 180}, {341, 192}, {427, 240}}) {
			try (SettingsScreenHarness s = new SettingsScreenHarness()) {
				s.size(size[0], size[1]);
				String at = size[0] + "x" + size[1] + ": ";
				int px = s.get("px");
				int py = s.get("py");
				int ph = s.get("ph");
				int step = SkyLyricsScreen.tabStep(ph), tabH = SkyLyricsScreen.tabHeight(ph);
				for (int i = 4; i >= 0; i--) {
					s.click(px + 40, py + SkyLyricsScreen.TABS_Y + i * step + tabH / 2.0);
					assertEquals(i, (int) s.get("tab"), at + "a click in the middle of tab " + i);
				}
				// On the switch's knob, then on its name: both flip it, and no tab opens
				Controls.Row lyrics = s.get("masterToggle");
				s.click(lyrics.x + lyrics.w - 15, lyrics.y + lyrics.height() / 2.0);
				assertFalse(s.lyricsOn[0], at + "the click on the switch turns the lyrics off");
				assertEquals(0, (int) s.get("tab"), at + "and opens no tab");
				s.click(lyrics.x + 12, lyrics.y + 4);
				assertTrue(s.lyricsOn[0], at + "a click near the top of its name turns them back on");
				assertEquals(0, (int) s.get("tab"), at + "and opens no tab");
				assertEquals(List.of(), s.errors());
			}
		}
	}
}
