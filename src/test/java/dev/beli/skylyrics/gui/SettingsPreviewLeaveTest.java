package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ESC;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.RIGHT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SettingsPreviewLeaveTest {
	@Test
	void theKeyThatLeavesThePreviewChangesNothingAndNeitherDoesAResizeDuringIt() throws Exception {
		// The keyboard is on a slider when the preview shows (the test game's own preview does that): the key that goes back
		// must only go back, not also slide the slider or flip the switch under it; the settings stay as they were
		double[] glow = {0.5};
		boolean[] lazy = {false};
		Controls.Slider slider = new Controls.Slider("Glow", "Soft light", 0, 1, 0.05, () -> glow[0], v -> glow[0] = v, v -> Math.round(v * 100) + "%");
		Controls.Toggle toggle = new Controls.Toggle("Lazy follow", "What it does", () -> lazy[0], v -> lazy[0] = v);
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", slider, toggle))) {
			s.key(TAB);
			assertSame(slider, s.focus());
			s.screen.setPreview(true);
			s.size(300, 170); // the window changes size while the preview shows
			assertTrue((boolean) s.get("preview"), "a resize leaves the preview showing");
			s.key(RIGHT);
			assertFalse((boolean) s.get("preview"), "a key goes back");
			assertEquals(0.5, glow[0], 1e-9, "and only goes back: the slider did not move");
			s.release(RIGHT);

			s.key(TAB); // on the switch now
			assertSame(toggle, s.focus());
			s.screen.setPreview(true);
			s.key(ENTER);
			assertFalse(lazy[0], "Enter that goes back does not flip the switch");
			assertFalse((boolean) s.get("preview"));
			s.release(ENTER);

			s.screen.setPreview(true);
			s.key(ESC);
			assertFalse(s.closed(), "Esc from the preview only goes back to the settings");
			assertFalse((boolean) s.get("dirty"), "nothing was changed, so nothing is to be saved");
			assertEquals(List.of(), s.errors());
		}
	}

	private static void assertSame(Object expected, Object actual) {
		org.junit.jupiter.api.Assertions.assertSame(expected, actual);
	}
}
