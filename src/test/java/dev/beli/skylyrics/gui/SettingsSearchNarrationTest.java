package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ESC;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** What the Narrator says when a settings search finds nothing and the keyboard leaves the search box. */
class SettingsSearchNarrationTest {
	private static final String NOTHING = "Nothing matches, try another word";

	private final Controls.Toggle lazy = new Controls.Toggle("Lazy follow", "What it does", () -> false, v -> { });

	private SettingsScreenHarness screen() throws Exception {
		return new SettingsScreenHarness(new Controls.Card("Sky", lazy));
	}

	/**
	 * Types {@code text} in the search box. In the game Ctrl+F and each letter are key presses, and a key press ends what
	 * the Narrator said once for the last key (the row the keyboard landed on); the test hook types without one.
	 */
	private static void type(SettingsScreenHarness s, String text) throws Exception {
		s.screen.search(text);
		s.set("announcement", null);
	}

	@Test
	void enterAfterASearchThatFoundNothingSaysSoNotTheRowFromBeforeTheSearch() throws Exception {
		// The keyboard was on Lazy follow when the search began. Enter with nothing found left the box, and the Narrator then
		// named Lazy follow, a row of another tab that isn't on the Search page at all
		try (SettingsScreenHarness s = screen()) {
			s.key(TAB);
			assertSame(lazy, s.focus());
			type(s, "zzz");
			assertTrue(s.narration().endsWith(NOTHING), s.narration());
			s.key(ENTER);
			assertFalse((boolean) s.get("typing"));
			assertEquals(NOTHING, s.narration());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void enterAfterASearchThatFoundNothingWithNoRowPickedSaysSoInsteadOfNothing() throws Exception {
		// With no row picked before the search, Enter left the box and the Narrator had nothing to say at all
		try (SettingsScreenHarness s = screen()) {
			type(s, "zzz");
			s.key(ENTER);
			assertEquals(NOTHING, s.narration());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void escapeStillGoesBackToTheRowFromBeforeTheSearch() throws Exception {
		try (SettingsScreenHarness s = screen()) {
			s.key(TAB);
			type(s, "zzz");
			s.key(ENTER);
			s.key(ESC);
			assertEquals(0, (int) s.get("tab"));
			assertSame(lazy, s.focus());
			assertTrue(s.narration().startsWith("Search cleared, Lazy follow"), s.narration());
			assertFalse(s.closed());
		}
	}

	@Test
	void aSearchThatFindsARowStillLandsOnIt() throws Exception {
		try (SettingsScreenHarness s = screen()) {
			type(s, "lazy");
			s.key(ENTER);
			assertSame(lazy, s.focus());
			assertTrue(s.narration().startsWith("Lazy follow"), s.narration());
		}
	}
}
