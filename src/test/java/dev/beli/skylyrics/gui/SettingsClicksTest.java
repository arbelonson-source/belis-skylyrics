package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.SPACE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Clicks on the settings' own buttons and the Lyrics switch, made the way the game hands them on. */
class SettingsClicksTest {
	private static final long SECOND = 1_000_000_000L;

	private static final class Switch {
		boolean on;
		int flips;
		final Controls.Toggle row;

		Switch(String name) {
			row = new Controls.Toggle(name, "What it does", () -> on, v -> {
				on = v;
				flips++;
			});
		}
	}

	private static void clickOn(SettingsScreenHarness s, int[] r) {
		s.click(r[0] + r[2] / 2.0, r[1] + r[3] / 2.0);
	}

	@Test
	void aDoubleClickOnPreviewShowsThePreview() throws Exception {
		// The second click of a double-click on Preview landed on the preview itself, and a click there goes back: the
		// panel was gone for a blink and came back, as if Preview did nothing
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", new Switch("Lazy follow").row))) {
			int[] preview = s.button("PREVIEW");
			clickOn(s, preview);
			assertTrue((boolean) s.get("preview"), "a click shows the preview");
			clickOn(s, preview);
			assertTrue((boolean) s.get("preview"), "the double-click's second click leaves it showing");

			// A click a moment later is a click of its own: it goes back, as the hint says
			s.set("previewClickedAt", System.nanoTime() - SECOND);
			s.click(10, 10);
			assertFalse((boolean) s.get("preview"), "a later click goes back to the settings");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void enterAfterAClickOnResetAllPressesResetAll() throws Exception {
		// "Click again to reset": a player who presses Enter for the second press had Enter flip the switch they had
		// clicked before, out of sight, and nothing was reset
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			s.click(lazy.row.x + 20, lazy.row.y + 5);
			assertEquals(1, lazy.flips, "a click on the row flips it");
			assertSame(lazy.row, s.focus(), "and puts the keyboard on it");

			clickOn(s, s.button("RESET"));
			assertEquals("Click again to reset, button", s.narration());
			s.key(ENTER);
			assertEquals(1, lazy.flips, "Enter flipped the switch clicked before");
			assertEquals("RESET", s.focus(), "the click on Reset all puts the keyboard on it");
			assertEquals("Click again to reset, button", s.narration(), "and Enter this soon after the click asks again, as a double-click does");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void spaceAfterAClickOnTheLyricsSwitchFlipsThatSwitch() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			s.click(lazy.row.x + 20, lazy.row.y + 5);
			Controls.Row lyrics = s.get("masterToggle");
			s.click(lyrics.x + lyrics.w - 15, lyrics.y + lyrics.height() / 2.0);
			assertFalse(s.lyricsOn[0], "the click turns the lyrics off");
			s.key(SPACE);
			assertEquals(1, lazy.flips, "Space flipped the switch clicked before");
			assertTrue(s.lyricsOn[0], "Space turns the lyrics back on");
			assertSame(lyrics, s.focus(), "the click put the keyboard on the Lyrics switch");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void aClickOnPreviewPutsTheKeyboardOnIt() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", new Switch("Lazy follow").row))) {
			clickOn(s, s.button("PREVIEW"));
			assertEquals("PREVIEW", s.focus());
		}
	}

	@Test
	void aClickOnATabHasTheNarratorSayWhichTab() throws Exception {
		// Ctrl+Tab says the tab it opens; a click on one said nothing at all, as the keyboard was on nothing there
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", new Switch("Lazy follow").row))) {
			int px = s.get("px");
			int py = s.get("py");
			s.click(px + 30, py + 56 + 22 + 10); // the second tab, Look
			assertEquals(1, (int) s.get("tab"));
			assertEquals("Look, tab, 2 of 5", s.narration());
			assertEquals(List.of(), s.errors());
		}
	}
}
