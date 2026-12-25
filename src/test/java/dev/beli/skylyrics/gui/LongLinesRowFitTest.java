package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The Lyrics tab's "Long lines: two arcs" switch in every language the game's bitmap fonts can measure: its name is whole in the
 * smallest window (320 wide), and its description too once the settings panel is at its full width.
 */
class LongLinesRowFitTest {
	private static final Font FONT = new CutRowTooltipTest.GameFont();

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
	}

	private static Controls.Toggle row(String name, String desc, int screenW) {
		Controls.Toggle row = new Controls.Toggle(name, desc, () -> false, v -> { });
		row.w = SkyLyricsScreen.rowWidth(screenW);
		row.prepare(FONT);
		return row;
	}

	@Test
	void theNameIsNeverCutAndTheDescriptionOnlyInSmallWindows() throws IOException {
		Map<String, Map<String, String>> all = TranslationFitTest.languages();
		List<String> cut = new ArrayList<>();
		int measured = 0;
		for (Map.Entry<String, Map<String, String>> lang : all.entrySet()) {
			String name = lang.getValue().get("skylyrics.ui.long_lines_two_arcs");
			String desc = lang.getValue().get("skylyrics.ui.a_very_long_line_bends_as_two_even_arcs");
			assertFalse(name == null || desc == null, lang.getKey() + " lacks the switch's texts");
			if (!lang.getKey().startsWith("en_")) {
				assertFalse(name.equals("Long lines: two arcs") || desc.equals("A very long line bends as two even arcs"), lang.getKey() + " is still in English");
			}
			if (FONT.width(name) < 0 || FONT.width(desc) < 0) {
				continue;
			}
			measured++;
			Controls.Toggle small = row(name, desc, 320), full = row(name, desc, 456);
			assertFalse(small.stacked() || full.stacked(), lang.getKey() + ": the switch stays beside its name");
			if (small.cutTexts(FONT).contains(name)) {
				cut.add(lang.getKey() + " \"" + name + "\" " + FONT.width(name) + " px");
			}
			if (!full.cutTexts(FONT).isEmpty()) {
				cut.add(lang.getKey() + " " + full.cutTexts(FONT) + " " + FONT.width(desc) + " px");
			}
		}
		assertTrue(measured >= 15, "only " + measured + " languages measured");
		assertEquals(List.of(), cut);
	}
}
