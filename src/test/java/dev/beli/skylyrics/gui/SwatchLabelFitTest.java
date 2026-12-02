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
 * The colour rows of the Look tab (a name, then a row of 11 swatches 184 wide) in every language, in a 1280x720 window.
 * The game caps the GUI scale there at 3 (it keeps the screen at least 320x240), so "GUI scale 4" gives 427x240 and the
 * rows 291 wide: 79 px for the name beside the swatches. German "Wähle eine Farbe" is 88 wide and showed as "Wähle eine Fa…"
 * (firstrun283 test game), which looked cut for no reason. A name this short is shown whole or the row stacks; it is not cut.
 */
class SwatchLabelFitTest {
	private static final Font FONT = new CutRowTooltipTest.GameFont();
	/** 1280x720 at GUI scale 4, which the game lowers to 3. */
	private static final int SCREEN_W = 427;
	private static Map<String, Map<String, String>> all;

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
		all = TranslationFitTest.languages();
	}

	private static Controls.Swatches row(String label, int rowW) {
		Controls.Swatches row = new Controls.Swatches(label, null, new int[11], java.util.Collections.nCopies(11, "c"), () -> 0, c -> { });
		row.x = 0;
		row.y = 0;
		row.w = rowW;
		row.prepare(FONT);
		return row;
	}

	@Test
	void theColourRowsNamesAreNotCutInA1280By720WindowAtGuiScale4() {
		assertEquals(291, SkyLyricsScreen.rowWidth(SCREEN_W));
		List<String> cut = new ArrayList<>();
		int measured = 0;
		for (String key : List.of("pick_a_colour", "second_colour")) {
			for (String lang : all.keySet()) {
				String name = TranslationFitTest.text(all, lang, "skylyrics.ui." + key);
				if (TranslationFitTest.width(name) < 0) {
					continue;
				}
				measured++;
				Controls.Swatches row = row(name, SkyLyricsScreen.rowWidth(SCREEN_W));
				if (!row.cutTexts(FONT).isEmpty()) {
					cut.add(lang + " \"" + name + "\" " + TranslationFitTest.width(name) + " px");
				}
			}
		}
		assertTrue(measured >= 20, "only " + measured + " names measured");
		assertTrue(cut.isEmpty(), "these colour row names end in \"…\" beside the swatches: " + cut);
	}

	@Test
	void aNameThatFitsBesideTheSwatchesStaysThereAndALongOneDropsThemUnderIt() {
		int rowW = SkyLyricsScreen.rowWidth(SCREEN_W);
		assertFalse(row("Pick a colour", rowW).stacked(), "English fits beside the swatches (79 px of room, the name 63)");
		assertTrue(row("Wähle eine Farbe", rowW).stacked(), "85 px do not fit in 79, so the swatches go on a line of their own");
		// a name always gets the whole row when the swatches are under it
		assertEquals(rowW - 20, row("Wähle eine Farbe", rowW).textRoom(FONT));
		// the other rows keep cutting a long name beside a wide control (RowStackTest: 52 px left for a 70 px label)
		Controls.Segmented other = new Controls.Segmented("Wähle eine Farbe", null, new String[] {"Album", "Pick", "Rainbow"}, () -> 0, i -> { });
		other.w = rowW;
		assertEquals(Controls.Row.MIN_LABEL, other.minLabel());
	}
}
