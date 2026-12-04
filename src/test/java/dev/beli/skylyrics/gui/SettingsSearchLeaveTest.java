package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.CTRL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;

class SettingsSearchLeaveTest {
	private static SettingsScreenHarness screen() throws Exception {
		Controls.Toggle lazy = new Controls.Toggle("Lazy follow", "What it does", () -> false, v -> { });
		return new SettingsScreenHarness(new Controls.Card("Sky", lazy));
	}

	@Test
	void takingEveryLetterOffTheSearchGoesBackToTheTabYouWereOn() throws Exception {
		// Backspacing the search empty left a blank "Search" page with the sidebar's highlight on no tab, and Enter then
		// left the box with nothing chosen on it; only Esc went back to the tab the search started on
		try (SettingsScreenHarness s = screen()) {
			s.set("tab", 2);
			s.screen.search("la");
			assertEquals(5, (int) s.get("tab"), "a search shows its results on the Search page");
			s.key(InputConstants.KEY_BACKSPACE);
			assertEquals(5, (int) s.get("tab"), "one letter is still a search");
			s.key(InputConstants.KEY_BACKSPACE);
			assertEquals("", s.get("query"));
			assertEquals(2, (int) s.get("tab"), "an empty search is the tab it started from again");
			assertTrue((boolean) s.get("typing"), "and the box still takes letters");
			s.screen.search("l");
			assertEquals(5, (int) s.get("tab"));
			s.key(InputConstants.KEY_BACKSPACE, CTRL);
			assertEquals(2, (int) s.get("tab"), "Ctrl+Backspace too");
			assertEquals(List.of(), s.errors());
			assertFalse(s.closed());
		}
	}
}
