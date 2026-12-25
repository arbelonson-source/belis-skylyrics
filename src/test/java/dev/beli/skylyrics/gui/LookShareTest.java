package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.DOWN;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.LEFT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.RIGHT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.minecraft.client.gui.narration.ScreenNarrationCollector;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.InLanguage;
import dev.beli.skylyrics.config.LookCode;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;
import dev.beli.skylyrics.config.Themes.Theme;

/**
 * Copy look and Paste look in the Themes card: a friend's code takes over the look and nothing else, the look from before
 * can be brought back once, and the mouse, the keyboard, a controller and the Narrator all get there.
 */
class LookShareTest {
	private static final Theme KARAOKE = theme("karaoke"), DREAMY = theme("dreamy"), RETRO = theme("retro");
	private static final Path LANG = Path.of("src/main/resources/assets/skylyrics/lang");

	private static Theme theme(String id) {
		return Themes.ALL.stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
	}

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
	}

	@BeforeEach
	@AfterEach
	void aGameJustStarted() {
		LookShare.forget();
	}

	/** The settings with the two rows (the picker over them would push them out of the harness's view), and the computer's clipboard. */
	private static final class Settings implements AutoCloseable {
		final SettingsScreenHarness s = new SettingsScreenHarness();
		final SkyLyricsConfig cfg = s.get("cfg");
		final String[] clipboard = {""};
		final Controls.Row code, undo;

		Settings(Theme look) throws Exception {
			Themes.apply(look, cfg);
			Method tell = SkyLyricsScreen.class.getDeclaredMethod("tell", String.class);
			tell.setAccessible(true);
			Consumer<String> say = what -> {
				try {
					tell.invoke(s.screen, what);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			};
			Controls.Row[] rows = new LookShare(cfg, () -> clipboard[0], text -> clipboard[0] = text, say).rows();
			code = rows[0];
			undo = rows[1];
			s.rows(new Controls.Card("Themes", code, undo),
					new Controls.Card("Colour", new Controls.Toggle("Two-tone", null, () -> cfg.twoTone, v -> cfg.twoTone = v)));
		}

		void press(int key) {
			s.key(key);
			s.release(key);
		}

		/** Clicks button {@code i} of a row, where the row draws it. */
		void click(Controls.Row row, int i) throws Exception {
			s.call("layout");
			int[] at = buttons(row, new ControlsTest.SixPixelFont()).get(i);
			s.click(at[0] + at[1] / 2.0, row.controlCy());
		}

		@Override
		public void close() {
			assertEquals(List.of(), s.errors());
			s.close();
		}
	}

	private static final Map<String, List<String>> LABELS = Map.of("Look code", List.of("Copy look", "Paste look"), "Undo paste", List.of("Undo"));

	/** x and width of each button of a row in English, from the right edge inwards as they are drawn. */
	private static List<int[]> buttons(Controls.Row row, net.minecraft.client.gui.Font font) {
		List<int[]> out = new ArrayList<>();
		int x = row.x + row.w - 10 - row.controlWidth(font);
		for (String label : LABELS.get(row.label)) {
			int w = font.width(label) + 16;
			out.add(new int[] {x, w});
			x += w + 4;
		}
		assertEquals(row.x + row.w - 10, x - 4, "the buttons aren't where this test looks for them");
		return out;
	}

	private static boolean looksLike(SkyLyricsConfig cfg, Theme theme) {
		return LookCode.same(cfg, applied(theme));
	}

	private static SkyLyricsConfig applied(Theme theme) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Themes.apply(theme, cfg);
		return cfg;
	}

	// ---- What the buttons do ------------------------------------------------------------------------------------

	@Test
	void aLookGoesFromOnePlayerToAnother() throws Exception {
		String sent;
		try (Settings mine = new Settings(KARAOKE)) {
			mine.click(mine.code, 0);
			sent = mine.clipboard[0];
			assertTrue(sent.startsWith("SKY1:"), sent);
			assertEquals("Code copied", mine.code.desc.get());
			assertTrue(looksLike(mine.cfg, KARAOKE), "copying changes nothing");
			assertFalse(mine.undo.shown());
		}
		try (Settings friend = new Settings(RETRO)) {
			friend.cfg.hideInCaves = true;
			friend.cfg.preferredPlayer = "spotify";
			friend.clipboard[0] = "look at this: " + sent;
			friend.click(friend.code, 1);
			assertTrue(looksLike(friend.cfg, KARAOKE));
			assertSame(KARAOKE, Themes.active(friend.cfg), "the picker shows the theme it is");
			assertEquals("Look pasted", friend.code.desc.get());
			assertTrue(friend.cfg.hideInCaves);
			assertEquals("spotify", friend.cfg.preferredPlayer);
			assertTrue((boolean) friend.s.get("dirty"), "saved when the settings close");
		}
	}

	@Test
	void aPasteCanBeUndoneOnce() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.cfg.glow = 0.35f; // a look of the player's own, no theme brings it back
			SkyLyricsConfig own = new SkyLyricsConfig();
			LookCode.copy(s.cfg, own);
			assertFalse(s.undo.shown(), "nothing to undo yet");
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.click(s.code, 1);
			assertTrue(looksLike(s.cfg, DREAMY));
			assertTrue(s.undo.shown());
			s.click(s.undo, 0);
			assertTrue(LookCode.same(own, s.cfg), "the player's own look is back");
			assertEquals("Your old look is back", s.code.desc.get());
			assertFalse(s.undo.shown(), "once");
		}
	}

	@Test
	void aDoubleClickOnPasteKeepsTheWayBack() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.click(s.code, 1);
			s.click(s.code, 1);
			assertTrue(looksLike(s.cfg, DREAMY));
			s.click(s.undo, 0);
			assertTrue(looksLike(s.cfg, RETRO), "the second click made the pasted look the one to go back to");
		}
	}

	@Test
	void tryingSeveralFriendsLooksKeepsTheWayBackToYourOwn() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			for (Theme friends : List.of(DREAMY, KARAOKE)) {
				s.clipboard[0] = LookCode.encode(applied(friends));
				s.click(s.code, 1);
				assertTrue(looksLike(s.cfg, friends));
			}
			s.click(s.undo, 0);
			assertTrue(looksLike(s.cfg, RETRO), "back to the first friend's look: the player's own is lost");
		}
	}

	@Test
	void aPastedLookThePlayerWorkedOnIsTheirOwn() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.click(s.code, 1);
			s.cfg.size = 2f;
			s.clipboard[0] = LookCode.encode(applied(KARAOKE));
			s.click(s.code, 1);
			s.click(s.undo, 0);
			assertEquals(2f, s.cfg.size);
			s.cfg.size = applied(DREAMY).size;
			assertTrue(looksLike(s.cfg, DREAMY));
		}
	}

	@Test
	void pastingYourOwnLookLeavesNothingToUndo() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.click(s.code, 0);
			s.click(s.code, 1);
			assertEquals("Look pasted", s.code.desc.get());
			assertFalse(s.undo.shown());
		}
	}

	@Test
	void theWayBackIsStillThereAfterLookingAtTheSky() throws Exception {
		// The settings cover the view: a player closes them to see the look, and opens them again to get rid of it
		String code = LookCode.encode(applied(DREAMY));
		try (Settings s = new Settings(RETRO)) {
			s.clipboard[0] = code;
			s.click(s.code, 1);
		}
		try (Settings again = new Settings(DREAMY)) {
			assertTrue(again.undo.shown());
			assertEquals("Share it with a friend", again.code.desc.get());
			again.click(again.undo, 0);
			assertTrue(looksLike(again.cfg, RETRO));
		}
	}

	@Test
	void whatIsNoCodeChangesNothingAndSaysSo() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			for (String text : new String[] {"", "hello", "0123456789abcdef0123456789abcdef", "SKY1:", null}) {
				s.clipboard[0] = text;
				s.click(s.code, 1);
				assertTrue(looksLike(s.cfg, RETRO), text);
				assertEquals("That isn't a look code", s.code.desc.get(), text);
				assertFalse(s.undo.shown(), text);
			}
		}
	}

	@Test
	void theRowStopsSayingCopiedOnceTheLookIsAnother() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.click(s.code, 0);
			assertEquals("Code copied", s.code.desc.get());
			s.cfg.glow = 0.8f;
			assertEquals("Share it with a friend", s.code.desc.get(), "the look on show isn't the one that was copied");
		}
	}

	// ---- Who gets there -----------------------------------------------------------------------------------------

	@Test
	void theKeyboardCopiesPastesAndUndoes() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.press(TAB);
			assertSame(s.code, s.s.focus());
			s.press(ENTER);
			assertEquals(LookCode.encode(applied(RETRO)), s.clipboard[0]);
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.press(RIGHT);
			s.press(ENTER);
			assertTrue(looksLike(s.cfg, DREAMY));
			s.press(DOWN);
			assertSame(s.undo, s.s.focus());
			s.press(ENTER);
			assertTrue(looksLike(s.cfg, RETRO));
			// The row it was on is gone: the next key goes on from there, not from the top of the screen
			s.s.call("validateFocus");
			assertNotNull(s.s.focus());
			assertTrue(s.s.focus() instanceof Controls.Row row && row.shown());
		}
	}

	/** The Undo row hides itself when it's pressed. The keyboard went on to the Colour card, and a second Enter changed a setting there. */
	@Test
	void aSecondEnterAfterUndoChangesNoOtherSetting() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.press(TAB);
			s.press(RIGHT);
			s.press(ENTER);
			s.press(DOWN);
			assertSame(s.undo, s.s.focus());
			s.press(ENTER);
			assertTrue(looksLike(s.cfg, RETRO));
			s.s.call("validateFocus"); // as the next frame does
			assertSame(s.code, s.s.focus(), "back to the row that says what Undo did");
			s.press(ENTER);
			assertTrue(looksLike(s.cfg, DREAMY), "at most the same look comes back");
			assertTrue(s.undo.shown(), "and it can be undone again");
			s.press(DOWN);
			s.press(ENTER);
			assertTrue(looksLike(s.cfg, RETRO));
		}
	}

	@Test
	void enterHeldDownPastesOnce() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.press(TAB);
			s.press(LEFT); // round to the last button
			s.s.hold(ENTER, 5);
			s.s.release(ENTER);
			assertTrue(looksLike(s.cfg, DREAMY));
			s.press(DOWN);
			s.press(ENTER);
			assertTrue(looksLike(s.cfg, RETRO));
		}
	}

	@Test
	void aControllerCopiesPastesAndUndoes() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			pad(s, ScreenDirection.DOWN);
			assertSame(s.code, s.s.focus());
			pad(s, ScreenDirection.RIGHT);
			s.s.key(ENTER); // a controller's A never lets go
			assertTrue(looksLike(s.cfg, DREAMY));
			pad(s, ScreenDirection.DOWN);
			assertSame(s.undo, s.s.focus());
		}
	}

	private static void pad(Settings s, ScreenDirection direction) {
		s.s.screen.nextFocusPath(new FocusNavigationEvent.ArrowNavigation(direction));
	}

	/** One narration of the settings screen through the game's own collector, which says only the lines that changed. */
	private static String narrate(ScreenNarrationCollector narration, Settings s) {
		//? if >=26.3 {
		/*narration.update(s.s.screen::updateNarrationState, net.minecraft.client.gui.narration.NarrationTrigger.KEYBOARD);
		*///?} else {
		narration.update(s.s.screen::updateNarrationState);
		//?}
		return narration.collectNarrationText(false);
	}

	@Test
	void theNarratorSaysTheButtonsAndWhatEachPressDid() throws Exception {
		try (Settings s = new Settings(RETRO)) {
			ScreenNarrationCollector narration = new ScreenNarrationCollector();
			s.press(TAB);
			String landed = narrate(narration, s);
			assertTrue(landed.contains("Look code, Copy look, button, Share it with a friend, 1 of 2"), landed);
			s.press(ENTER);
			String copied = narrate(narration, s);
			assertTrue(copied.contains("Code copied"), copied);
			assertEquals(copied.indexOf("Code copied"), copied.lastIndexOf("Code copied"), "said twice: " + copied);
			s.press(ENTER);
			assertEquals("Code copied", narrate(narration, s), "a second copy says so too, and nothing else");
			s.clipboard[0] = "hello";
			s.press(RIGHT);
			assertEquals("Look code, Paste look, button, Share it with a friend, 2 of 2", narrate(narration, s));
			s.press(ENTER);
			assertEquals("That isn't a look code", narrate(narration, s));
			s.press(ENTER);
			assertEquals("That isn't a look code", narrate(narration, s), "the same words again are said again");
			s.clipboard[0] = LookCode.encode(applied(DREAMY));
			s.press(ENTER);
			assertEquals("Look pasted", narrate(narration, s));
			s.press(DOWN);
			String undo = narrate(narration, s);
			assertTrue(undo.contains("Undo paste, Undo, button, Back to your old look"), undo);
			s.press(ENTER);
			s.s.call("validateFocus");
			String back = narrate(narration, s);
			assertTrue(back.contains("Your old look is back"), back);
		}
	}

	@Test
	void theRealThemesCardHasThemAndTheSearchFindsThem() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			Method lookTab = SkyLyricsScreen.class.getDeclaredMethod("lookTab");
			lookTab.setAccessible(true);
			@SuppressWarnings("unchecked")
			Controls.Card themes = ((List<Controls.Card>) lookTab.invoke(s.screen)).get(0);
			assertEquals("Themes", themes.title());
			assertEquals(List.of("Pick a look", "Look code", "Undo paste"), themes.rows().stream().map(r -> r.label).toList());
			assertFalse(themes.rows().get(2).shown());
			for (String typed : List.of("copy look", "paste look", "look code", "share", "friend")) {
				assertTrue(SettingsSearch.matches(themes.title() + " " + themes.rows().get(1).searchText(), typed), typed);
			}
			try (InLanguage de = InLanguage.of("de_de")) {
				Controls.Row row = new LookShare(new SkyLyricsConfig(), () -> "", t -> { }, t -> { }).rows()[0];
				assertTrue(SettingsSearch.matches(row.searchText(), "design kopieren"), row.searchText());
				assertTrue(SettingsSearch.matches(row.englishSearchText(), "paste look"), row.englishSearchText());
			}
		}
	}

	// ---- In every language --------------------------------------------------------------------------------------

	/** The game's letters, with the ones only its Unicode font has (Japanese, Chinese, Korean) as wide as that draws them. */
	private static final class AnyFont extends net.minecraft.client.gui.Font {
		AnyFont() {
			//? if >=1.21.9 {
			super(null);
			//?} else {
			/*super(id -> null, false);
			*///?}
		}

		@Override
		public int width(String text) {
			return text.codePoints().map(cp -> {
				int w = TranslationFitTest.width(Character.toString(cp));
				return w < 0 ? 9 : w;
			}).sum();
		}
	}

	@Test
	void bothRowsShowEveryWordInEveryLanguage() throws Exception {
		AnyFont font = new AnyFont();
		List<String> cut = new ArrayList<>();
		List<String> languages;
		try (Stream<Path> l = Files.list(LANG)) {
			languages = l.map(p -> p.getFileName().toString().replace(".json", "")).sorted().toList();
		}
		assertEquals(21, languages.size());
		for (String lang : languages) {
			try (InLanguage in = InLanguage.of(lang)) {
				// 1280x720 at GUI scale 4 and 3, and the widest the panel gets
				for (int screenW : new int[] {320, 427, 480}) {
					LookShare.forget();
					SkyLyricsConfig cfg = applied(RETRO);
					String[] clipboard = {"hello"};
					Controls.Row[] rows = new LookShare(cfg, () -> clipboard[0], t -> clipboard[0] = t, t -> { }).rows();
					String where = lang + " " + screenW + " wide: ";
					fits(rows[0], font, screenW, where, cut);
					for (String step : List.of("bad paste", "copy", "paste", "undo")) {
						if (step.equals("paste")) {
							clipboard[0] = LookCode.encode(applied(DREAMY));
						}
						Controls.Row row = step.equals("undo") ? rows[1] : rows[0];
						if (step.equals("undo")) {
							fits(rows[1], font, screenW, where, cut);
						}
						press(row, font, step.endsWith("paste") ? 1 : 0);
						assertFalse(rows[0].desc.get().isBlank(), where + step);
						fits(rows[0], font, screenW, where + step + ", ", cut);
					}
					assertTrue(looksLike(cfg, RETRO), where);
				}
			}
		}
		assertEquals(List.of(), cut, "texts cut short with \"…\", or buttons wider than their row");
	}

	@Test
	void aPressNeverMovesTheButtonsAwayFromTheMouse() throws Exception {
		AnyFont font = new AnyFont();
		List<String> moved = new ArrayList<>();
		for (String lang : List.of("en_us", "de_de", "fr_fr", "he_il", "ja_jp", "ko_kr", "pt_br", "ru_ru", "uk_ua", "zh_cn")) {
			try (InLanguage in = InLanguage.of(lang)) {
				for (int screenW = 320; screenW <= 456; screenW++) {
					LookShare.forget();
					String[] clipboard = {"hello"};
					Controls.Row row = new LookShare(applied(RETRO), () -> clipboard[0], t -> clipboard[0] = t, t -> { }).rows()[0];
					fits(row, font, screenW, "", new ArrayList<>());
					int height = row.height(), at = row.controlCy();
					for (int button : new int[] {1, 0, 1}) { // no code, copied, pasted
						press(row, font, button);
						fits(row, font, screenW, "", new ArrayList<>());
						if (row.height() != height || row.controlCy() != at) {
							moved.add(lang + " " + screenW + " wide, \"" + row.desc.get() + "\"");
						}
					}
				}
			}
		}
		assertEquals(List.of(), moved, "the buttons went to another line as they were pressed");
	}

	/** Presses the row's button {@code i} with the mouse, wherever this language puts it. */
	private static void press(Controls.Row row, net.minecraft.client.gui.Font font, int i) {
		int right = row.x + row.w - 10;
		double x = i == 1 || row.label.equals(dev.beli.skylyrics.Tr.t("Undo paste")) ? right - 5 : right - row.controlWidth(font) + 5;
		assertTrue(row.click(x, row.controlCy()), row.label + " button " + i);
	}

	private static void fits(Controls.Row row, net.minecraft.client.gui.Font font, int screenW, String where, List<String> cut) {
		row.x = 0;
		row.y = 0;
		row.w = SkyLyricsScreen.rowWidth(screenW);
		row.prepare(font);
		if (row.controlWidth(font) > row.w - 20) {
			cut.add(where + row.label + "'s buttons are " + row.controlWidth(font) + " wide in " + (row.w - 20));
		}
		for (String text : row.cutTexts(font)) {
			cut.add(where + "\"" + text + "\" is " + font.width(text) + " wide in " + row.textRoom(font));
		}
	}
}
