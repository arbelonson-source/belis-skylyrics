package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.DOWN;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.RIGHT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

class SettingsResizeKeepsKeysTest {
	/** What the game does to a screen when the window changes size: it builds its widgets again (init runs). */
	private static void rebuild(SettingsScreenHarness s) throws Exception {
		// clearWidgets() then init(): the steps of the game's rebuildWidgets() that are the screen's own (the rest asks the
		// game what was typed last, and there is no game here)
		for (String step : new String[] {"clearWidgets", "init"}) {
			Method m = Screen.class.getDeclaredMethod(step);
			m.setAccessible(true);
			m.invoke(s.screen);
		}
		s.size(320, 180);
	}

	@Test
	void aWindowResizeKeepsTheKeyboardOnItsControlAndTheSearchOpen() throws Exception {
		// The game builds a screen's widgets again when the window changes size; the settings have none of their own, so
		// where the keyboard is, what is typed in the search and the page it shows must all still be there
		double[] glow = {0.5};
		Controls.Slider slider = new Controls.Slider("Glow", "Soft light", 0, 1, 0.05, () -> glow[0], v -> glow[0] = v, v -> Math.round(v * 100) + "%");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", slider))) {
			s.key(TAB);
			assertSame(slider, s.focus());
			rebuild(s);
			assertSame(slider, s.focus(), "the keyboard is on the same slider");
			s.key(RIGHT);
			assertEquals(0.55, glow[0], 1e-9, "and its arrows still move it");

			s.screen.search("glo");
			assertEquals(5, (int) s.get("tab"));
			rebuild(s);
			assertTrue((boolean) s.get("typing"), "the search box is still taking letters");
			assertEquals("glo", s.get("query"));
			assertEquals(5, (int) s.get("tab"), "on the Search page");
			s.key(DOWN); // leaves the box for the result
			assertSame(slider, s.focus());
			rebuild(s);
			assertSame(slider, s.focus(), "the result the keyboard is on is still the one");
			assertEquals(List.of(), s.errors());
		}
	}
}
