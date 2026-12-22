package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.CTRL;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.LEFT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.RIGHT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Left and Right that no settings row takes (a switch, Reset all, Done) do nothing. The tab bar kept for a controller mod
 * is the screen's only child, and on 1.21.1 to 1.21.11 the game's own arrow navigation walked it: the first stray arrow
 * put its inner focus on the tab shown, the next one on another tab, and that switched the settings to that tab.
 */
class SettingsArrowTabTest {
	private boolean on;

	private Controls.Toggle pulse() {
		return new Controls.Toggle("Pulse", "What it does", () -> on, v -> on = v);
	}

	@Test
	void leftAndRightOnASwitchKeepTheTab() throws Exception {
		Controls.Toggle pulse = pulse();
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", pulse))) {
			s.key(TAB);
			assertSame(pulse, s.focus());
			for (int i = 0; i < 3; i++) {
				s.key(RIGHT);
				s.release(RIGHT);
				assertEquals(0, (int) s.get("tab"), "Right on a switch row stays on the tab (press " + (i + 1) + ")");
			}
			for (int i = 0; i < 3; i++) {
				s.key(LEFT);
				s.release(LEFT);
				assertEquals(0, (int) s.get("tab"), "Left on a switch row stays on the tab (press " + (i + 1) + ")");
			}
			assertSame(pulse, s.focus(), "the keys stay on the switch");
			assertFalse(on, "Left and Right don't flip a switch");
			s.key(TAB, CTRL);
			assertEquals(1, (int) s.get("tab"), "Ctrl+Tab still turns the tab");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void leftAndRightOnDoneKeepTheTab() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", pulse()))) {
			Class<?> chrome = Class.forName(SkyLyricsScreen.class.getName() + "$Chrome");
			s.set("focus", chrome.getMethod("valueOf", String.class).invoke(null, "DONE"));
			for (int i = 0; i < 3; i++) {
				s.key(RIGHT);
				s.release(RIGHT);
				s.key(LEFT);
				s.release(LEFT);
				assertEquals(0, (int) s.get("tab"), "Left and Right on Done stay on the tab (press " + (i + 1) + ")");
			}
			assertFalse(s.closed(), "nor do they press Done");
		}
	}
}
