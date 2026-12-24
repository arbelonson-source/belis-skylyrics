package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The Music tab's Player row ("Player", "Which app to follow", then a button as wide as the widest choice) in every
 * language, with each system's list of players. A test run only sees the list of the system it runs on, so before this
 * nobody checked that Windows' "Media Player" (about 6 px wider than Linux's widest, "Spotify Web") leaves the row's
 * name and description whole. In the smallest window (320 wide), a 1280x720 one at GUI scale 4 (427, the game caps it at
 * 3) and 480 wide, each row shows its texts whole: beside the button, or with the button on a line of its own.
 */
class PlayerRowFitTest {
	private static final Font FONT = new CutRowTooltipTest.GameFont();
	private static final int[] SCREEN_WIDTHS = {320, 427, 480};
	private static final Map<String, String[]> KEYS = new LinkedHashMap<>();
	private static final Map<String, List<String>> NAMES = new LinkedHashMap<>();
	private static Map<String, Map<String, String>> all;

	static {
		KEYS.put("Windows", SkyLyricsScreen.WINDOWS_PLAYER_KEYS);
		NAMES.put("Windows", SkyLyricsScreen.WINDOWS_PLAYER_NAMES);
		KEYS.put("Mac", SkyLyricsScreen.MAC_PLAYER_KEYS);
		NAMES.put("Mac", SkyLyricsScreen.MAC_PLAYER_NAMES);
		KEYS.put("Linux", SkyLyricsScreen.LINUX_PLAYER_KEYS);
		NAMES.put("Linux", SkyLyricsScreen.LINUX_PLAYER_NAMES);
	}

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
		all = TranslationFitTest.languages();
	}

	private static String text(String lang, String key) {
		return TranslationFitTest.text(all, lang, "skylyrics.ui." + key);
	}

	private static Controls.Cycle row(String lang, String system, String saved, int screenW) {
		List<String> choices = SkyLyricsScreen.playerChoices(KEYS.get(system), NAMES.get(system), saved, text(lang, "auto"));
		Controls.Cycle row = new Controls.Cycle(text(lang, "player"), text(lang, "which_app_to_follow"), choices, () -> 0, i -> { });
		row.x = 0;
		row.y = 0;
		row.w = SkyLyricsScreen.rowWidth(screenW);
		row.prepare(FONT);
		return row;
	}

	/** Whether the game's bitmap fonts have every letter of the row in {@code lang}, so it can be measured here. */
	private static boolean measurable(String lang) {
		for (String key : List.of("player", "which_app_to_follow", "auto")) {
			if (TranslationFitTest.width(text(lang, key)) < 0) {
				return false;
			}
		}
		return true;
	}

	@Test
	void eachSystemsListOfPlayersLeavesTheRowsTextsWholeInEveryLanguage() {
		List<String> cut = new ArrayList<>();
		int measured = 0;
		for (String lang : all.keySet()) {
			if (!measurable(lang)) {
				continue;
			}
			for (String system : KEYS.keySet()) {
				for (int screenW : SCREEN_WIDTHS) {
					measured++;
					Controls.Cycle row = row(lang, system, "", screenW);
					if (!row.cutTexts(FONT).isEmpty()) {
						cut.add(lang + " " + system + " " + screenW + " wide: " + row.cutTexts(FONT) + " ("
								+ TranslationFitTest.width(text(lang, "which_app_to_follow")) + " px, room " + row.textRoom(FONT) + ")");
					}
				}
			}
		}
		// 21 languages; the ones written in Hebrew, Chinese, Japanese and Korean letters use the Unicode font and can't be measured
		assertTrue(measured >= 17 * KEYS.size() * SCREEN_WIDTHS.length, "only " + measured + " rows measured");
		assertTrue(cut.isEmpty(), "the Player row cuts these texts with \"…\": " + cut);
	}

	@Test
	void mediaPlayerIsTheWidestNameAndMakesTheWindowsButtonTheWidest() {
		Font font = FONT;
		int windows = Controls.Cycle.width(font, SkyLyricsScreen.WINDOWS_PLAYER_NAMES);
		assertEquals(font.width("Media Player") + 32, windows, "the Windows button is as wide as \"Media Player\"");
		assertTrue(windows > Controls.Cycle.width(font, SkyLyricsScreen.LINUX_PLAYER_NAMES), "Windows' button is wider than Linux's");
		assertTrue(windows > Controls.Cycle.width(font, SkyLyricsScreen.MAC_PLAYER_NAMES), "Windows' button is wider than the Mac's");
	}

	@Test
	void eachListHasAKeyForEveryNameAfterAuto() {
		for (String system : KEYS.keySet()) {
			assertEquals(NAMES.get(system).size() + 1, KEYS.get(system).length, system);
			assertEquals("", KEYS.get(system)[0], system + " starts with Auto");
		}
	}

	@Test
	void aLongSavedPlayerNameStacksInTheSmallestWindowAndNeverCutsTheRowsName() {
		// A hand-edited key from another system's settings file is shown as 23 letters and "…" (SettingsRowsTest): a
		// button that wide (178 px in W's) can't sit beside the texts in the smallest window, so it goes under them. In a
		// wider window it may stay beside them and leave the description its least room (Row.MIN_DESC, 96 px): a longer
		// one is then cut with "…" and shown whole in the tooltip, like any row's.
		String saved = "W".repeat(60);
		for (String lang : all.keySet()) {
			if (!measurable(lang)) {
				continue;
			}
			for (String system : KEYS.keySet()) {
				Controls.Cycle smallest = row(lang, system, saved, 320);
				assertTrue(smallest.stacked(), lang + " " + system + ": the button for a 24-letter name goes under the texts");
				assertTrue(smallest.cutTexts(FONT).isEmpty(), lang + " " + system + " cuts " + smallest.cutTexts(FONT));
				for (int screenW : SCREEN_WIDTHS) {
					Controls.Cycle row = row(lang, system, saved, screenW);
					assertFalse(row.cutTexts(FONT).contains(text(lang, "player")), lang + " " + system + " " + screenW + " wide cuts the name");
					assertTrue(row.textRoom(FONT) >= Math.min(Controls.Row.MIN_DESC, TranslationFitTest.width(text(lang, "which_app_to_follow"))),
							lang + " " + system + " " + screenW + " wide: the description has at least its least room");
				}
			}
		}
	}
}
