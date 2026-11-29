package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.Font;
import org.junit.jupiter.api.Test;

/**
 * A settings row the keyboard moves to ends up wholly in view whenever it fits: the room kept around it gives way first.
 * Before, the 14 px kept above it stayed even when the row and that room didn't both fit, and the scroll was worked out
 * from 2 px above where the rows are drawn: in a window 240 tall (1280x720 at GUI scale 3) the look picker's focus ring
 * lost its bottom edge, and a row almost as tall as a shorter view lost up to 16 px of its bottom.
 */
class SettingsKeyScrollTest {
	/** A row this tall, as a long paragraph or the Now playing card is. */
	private static Controls.Row tall(String name, int height) {
		return new Controls.Row(name, null) {
			@Override
			int height() {
				return height;
			}

			@Override
			int controlWidth(Font font) {
				return 0;
			}

			@Override
			void renderControl(Controls.Frame f) {
			}
		};
	}

	private static Controls.Row toggle(String name) {
		boolean[] on = {false};
		return new Controls.Toggle(name, "What it does", () -> on[0], v -> on[0] = v);
	}

	/** Lets the scroll get where the keyboard sent it, as it does over a few frames, and lays the rows out there. */
	private static void settle(SettingsScreenHarness s) throws Exception {
		int tab = s.get("tab");
		float[] target = s.get("scrollTarget");
		float[] scroll = s.get("scroll");
		scroll[tab] = target[tab];
		s.call("layout");
	}

	/** Twelve settings on the first tab, the last one {@code last}; one on the second. */
	private static List<Controls.Row> twoTabs(SettingsScreenHarness s, Controls.Row last) throws Exception {
		List<Controls.Row> rows = new ArrayList<>();
		for (int i = 0; i < 11; i++) {
			rows.add(toggle("Setting " + i));
		}
		rows.add(last);
		s.rows(new Controls.Card("Look", rows.toArray(Controls.Row[]::new)));
		List<List<Controls.Card>> tabs = s.get("tabs");
		tabs.set(1, List.of(new Controls.Card("Music", toggle("Volume"))));
		return rows;
	}

	/** How many pixels of {@code row} the view cuts off at its top and bottom, 0 when it shows whole. */
	private static int cut(SettingsScreenHarness s, Controls.Row row) throws Exception {
		int viewY = s.get("viewY");
		int viewH = s.get("viewH");
		return Math.max(0, viewY - row.y) + Math.max(0, row.y + row.height() - (viewY + viewH));
	}

	@Test
	void theLookPickerShowsWholeInAWindow240Tall() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			ThemePicker picker = new ThemePicker(s.get("cfg"));
			s.rows(new Controls.Card("Themes", picker), new Controls.Card("Colour", toggle("Album colour"), toggle("Two tones")));
			// 427x240, 1280x720 at GUI scale 3 (the harness's window): a view 152 tall for a picker 140 tall
			assertEquals(152, (int) s.get("viewH"));
			assertEquals(140, picker.height());
			s.key(SettingsScreenHarness.TAB);
			assertSame(picker, s.focus());
			settle(s);
			assertEquals(0, cut(s, picker), "the picker and its focus ring show whole, scroll " + ((float[]) s.get("scroll"))[0]);
		}
	}

	@Test
	void ctrlTabBackShowsTheRowTheKeyboardLandsOnWhenItsOwnRowWasHiddenMeanwhile() throws Exception {
		// The keyboard on the last setting of a tab, scrolled to the bottom. On the next tab something hides that setting
		// (Reset all, say): back with Ctrl+Shift+Tab, the keyboard goes round to the first setting, at the top of the tab
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			boolean[] lastShows = {true};
			List<Controls.Row> rows = twoTabs(s, toggle("Flash with the lyrics").when(() -> lastShows[0]));
			for (int i = 0; i < rows.size(); i++) {
				s.key(SettingsScreenHarness.TAB);
			}
			assertSame(rows.get(11), s.focus());
			settle(s);
			s.key(SettingsScreenHarness.TAB, SettingsScreenHarness.CTRL);
			assertEquals(1, (int) s.get("tab"));
			lastShows[0] = false;
			s.key(SettingsScreenHarness.TAB, SettingsScreenHarness.CTRL | SettingsScreenHarness.SHIFT);
			assertEquals(0, (int) s.get("tab"));
			assertSame(rows.get(0), s.focus(), "the next setting that shows, round to the first");
			settle(s);
			assertEquals(0, cut(s, rows.get(0)), "the setting the keyboard is on shows, scroll " + ((float[]) s.get("scroll"))[0]);
		}
	}

	@Test
	void ctrlTabBackAfterTheWindowShrankOnAnotherTabShowsTheRowTheKeyboardIsOn() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			List<Controls.Row> rows = twoTabs(s, toggle("Last"));
			for (int i = 0; i <= 6; i++) {
				s.key(SettingsScreenHarness.TAB);
			}
			assertSame(rows.get(6), s.focus());
			settle(s);
			assertEquals(0, cut(s, rows.get(6)));
			s.key(SettingsScreenHarness.TAB, SettingsScreenHarness.CTRL);
			// 1280x720 with Force Unicode Font: GUI scale 4, a view 92 tall instead of 152
			s.size(320, 180);
			s.key(SettingsScreenHarness.TAB, SettingsScreenHarness.CTRL | SettingsScreenHarness.SHIFT);
			assertSame(rows.get(6), s.focus(), "back on the setting it was on");
			settle(s);
			assertEquals(0, cut(s, rows.get(6)), "the setting the keyboard is on shows, scroll " + ((float[]) s.get("scroll"))[0]);
		}
	}

	@Test
	void everyRowThatFitsShowsWholeAtEveryWindowHeight() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			List<Controls.Row> rows = List.of(new ThemePicker(s.get("cfg")), toggle("Glow"), tall("Now playing", 54),
					toggle("Shadow"), tall("About", 72), tall("Where lyrics come from", 102), toggle("Rain"), tall("Help", 132),
					toggle("Snow"));
			s.rows(new Controls.Card("Themes", rows.get(0)), new Controls.Card("Style", rows.get(1), rows.get(2), rows.get(3)),
					new Controls.Card("About", rows.get(4), rows.get(5)), new Controls.Card("Weather", rows.get(6), rows.get(7), rows.get(8)));
			List<String> cut = new ArrayList<>();
			for (int width : new int[] {320, 427}) {
				for (int height = 120; height <= 300; height++) {
					s.size(width, height);
					s.set("focus", null);
					((float[]) s.get("scroll"))[0] = 0;
					((float[]) s.get("scrollTarget"))[0] = 0;
					int viewH = s.get("viewH");
					// Down the rows with Tab, then back up with Shift+Tab
					for (int i = 0; i < 2 * rows.size() - 1; i++) {
						if (i < rows.size()) {
							s.key(SettingsScreenHarness.TAB);
						} else {
							s.key(SettingsScreenHarness.TAB, SettingsScreenHarness.SHIFT);
						}
						Controls.Row row = rows.get(i < rows.size() ? i : 2 * rows.size() - 2 - i);
						assertSame(row, s.focus(), width + "x" + height + ", key " + i);
						settle(s);
						int off = cut(s, row);
						if (row.height() <= viewH && off > 0) {
							cut.add(width + "x" + height + " (view " + viewH + "): " + row.label + " (" + row.height() + " tall) "
									+ (i < rows.size() ? "going down" : "going up") + ", " + off + " px cut");
						}
					}
				}
			}
			assertTrue(cut.isEmpty(), cut.size() + " cut rows, the first: " + cut.subList(0, Math.min(12, cut.size())));
		}
	}
}
