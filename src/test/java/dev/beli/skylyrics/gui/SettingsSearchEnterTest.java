package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;

/** Enter in the settings search box: the keyboard goes to the setting you typed the name of, not only to the first result. */
class SettingsSearchEnterTest {
	// The Music tab's first two cards in Hebrew: "Now playing" (מתנגן עכשיו) holds the word for Player (נגן) in "playing"
	private static final String NOW_PLAYING = "מתנגן עכשיו";
	private static final String PLAYER = "נגן";

	private static Controls.Row library() {
		return new Controls.Buttons("ספריית שירים", "בחרו שיר לנגן", new Controls.Button("פתיחה", () -> { }));
	}

	private static Controls.Row player() {
		return new Controls.Cycle(PLAYER, "איזו אפליקציה לעקוב", List.of("אוטומטי", "Spotify"), () -> 0, i -> { });
	}

	@Test
	void enterGoesToTheRowNamedWhatWasTyped() throws Exception {
		// Hebrew, "נגן" (Player) and Enter: the keyboard went to the first row of the Now playing card, whose title has the
		// same letters in "playing", and the Player row two cards down stayed where it was
		Controls.Row library = library();
		Controls.Row player = player();
		try (SettingsScreenHarness s = new SettingsScreenHarness(
				new Controls.Card(NOW_PLAYING, library),
				new Controls.Card(PLAYER, player))) {
			s.screen.search(PLAYER);
			assertEquals(5, (int) s.get("tab"), "the search shows its results");
			s.key(InputConstants.KEY_RETURN);
			assertSame(player, s.focus(), "Enter goes to the row called Player");
			assertTrue(s.screen.testState().endsWith("focus='" + PLAYER + "' value='אוטומטי'"), s.screen.testState());
			assertEquals(List.of(), s.errors());
			assertFalse(s.closed());
		}
	}

	@Test
	void theNameMatchesWhateverTheCaseAndSpaces() throws Exception {
		// "player " typed with a small p and a space after it is still the Player row's name
		Controls.Row library = new Controls.Buttons("Song library", "Pick a song to play on your player", new Controls.Button("Open", () -> { }));
		Controls.Row player = new Controls.Cycle("Player", "Which app to follow", List.of("Auto", "Spotify"), () -> 0, i -> { });
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Now playing", library),
				new Controls.Card("Player", player))) {
			s.screen.search("player ");
			s.key(InputConstants.KEY_RETURN);
			assertSame(player, s.focus());
		}
	}

	@Test
	void withNoRowOfThatNameEnterStillGoesToTheFirstResult() throws Exception {
		Controls.Row library = library();
		Controls.Row player = player();
		try (SettingsScreenHarness s = new SettingsScreenHarness(
				new Controls.Card(NOW_PLAYING, library),
				new Controls.Card(PLAYER, player))) {
			s.screen.search("נג");
			s.key(InputConstants.KEY_RETURN);
			assertSame(library, s.focus(), "a part of a word is no name: the first result");
		}
	}

	@Test
	void downAndTabStillGoToTheFirstResult() throws Exception {
		// Only Enter jumps to the named row; the arrows and Tab walk the list from its top, as before
		for (int key : new int[] {InputConstants.KEY_DOWN, InputConstants.KEY_TAB}) {
			Controls.Row library = library();
			Controls.Row player = player();
			try (SettingsScreenHarness s = new SettingsScreenHarness(
					new Controls.Card(NOW_PLAYING, library),
					new Controls.Card(PLAYER, player))) {
				s.screen.search(PLAYER);
				s.key(key);
				assertSame(library, s.focus(), "key " + key);
			}
		}
	}
}
