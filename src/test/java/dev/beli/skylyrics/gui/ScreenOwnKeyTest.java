package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.CTRL;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ESC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.media.DemoLibrary;

/**
 * The settings' and the song library's own keys (Open settings, Open song library) bound to a mouse button, and the two
 * search boxes' Ctrl+C and Ctrl+X. The settings footer says "Button 4 or Esc to close", but Button 4 did nothing on
 * either screen: they only asked the keyboard for their key.
 */
class ScreenOwnKeyTest {
	/** The mouse's fourth button (the thumb's back button): 3 for GLFW, 4 for SDL on 26.3 (MOUSE_BUTTON_4 only from 1.21.11). */
	//? if >=26.3 {
	/*private static final int BUTTON_4 = 4;
	*///?} else {
	private static final int BUTTON_4 = 3;
	//?}
	private static final int RIGHT_BUTTON = InputConstants.MOUSE_BUTTON_RIGHT;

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

	// ---- Settings --------------------------------------------------------------------------------------------------

	@Test
	void theSettingsKeyOnAMouseButtonClosesTheSettings() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			SkyLyricsClient mod = s.get("mod");
			bind(mod, "openSettings", mouseKey(BUTTON_4));
			press(s.screen, lazy.row.x + 20, lazy.row.y + 5, BUTTON_4);
			assertTrue(s.closed(), "Button 4, the settings key, closes them as the footer says");
			assertEquals(0, lazy.flips, "and presses nothing under the mouse");
			assertFalse(opensNextTick(mod, "settingsClosed"), "the press that closed them must not open them again");
		}
	}

	@Test
	void leftAndRightClicksAreNotTheSettingsKeyOnButton4() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			SkyLyricsClient mod = s.get("mod");
			bind(mod, "openSettings", mouseKey(BUTTON_4));
			s.click(lazy.row.x + 20, lazy.row.y + 5);
			assertEquals(1, lazy.flips, "a left click still flips the switch");
			press(s.screen, lazy.row.x + 20, lazy.row.y + 5, RIGHT_BUTTON);
			assertFalse(s.closed(), "neither click closes the settings");
			assertEquals(1, lazy.flips);
			assertTrue(opensNextTick(mod, "settingsClosed"), "nor holds the key back");
		}
	}

	@Test
	void theSettingsKeyOnTheLeftButtonLeavesClicksAsClicks() throws Exception {
		// Odd (the left button also attacks), but possible: every click on the settings is a left click, so it stays one,
		// and the footer then offers only Esc rather than a "Left Button" that would not close them
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			SkyLyricsClient mod = s.get("mod");
			bind(mod, "openSettings", mouseKey(ClickRescue.left()));
			s.click(lazy.row.x + 20, lazy.row.y + 5);
			assertEquals(1, lazy.flips, "the click flips the switch");
			assertFalse(s.closed(), "and leaves the settings open");
			// (On Button 4 the footer names the button; its name comes from the game's key list, which a test can't reach)
			assertEquals("Esc to close", s.call("closeHint"));
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theSettingsKeyOnAMouseButtonClosesThemFromTheSearchBoxToo() throws Exception {
		// A mouse button types nothing, so unlike a letter key it is the settings key in the search box as well
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			SkyLyricsClient mod = s.get("mod");
			bind(mod, "openSettings", mouseKey(BUTTON_4));
			s.screen.search("lazy");
			press(s.screen, 10, 10, BUTTON_4);
			assertTrue(s.closed());
		}
	}

	@Test
	void theSettingsKeyOnAMouseButtonGoesBackFromThePreview() throws Exception {
		// As the keyboard's settings key does there: "Click or press any key to go back"
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", new Switch("Lazy follow").row))) {
			SkyLyricsClient mod = s.get("mod");
			bind(mod, "openSettings", mouseKey(BUTTON_4));
			s.set("preview", true);
			press(s.screen, 10, 10, BUTTON_4);
			assertFalse((boolean) s.get("preview"), "the press goes back to the settings");
			assertFalse(s.closed(), "and leaves them open");
		}
	}

	@Test
	void ctrlCAndCtrlXCopyAndCutTheSettingsSearch() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", new Switch("Lazy follow").row))) {
			Clipboard clip = clipboard(s.screen);
			s.screen.search("lazy");
			s.screen.keyPressed(ctrl(InputConstants.KEY_C, ScreenKeys.LETTER_C));
			assertEquals("lazy", clip.text, "Ctrl+C copies the search");
			assertEquals("lazy", s.get("query"), "and leaves it in the box");
			clip.text = "";
			s.screen.keyPressed(ctrl(InputConstants.KEY_X, ScreenKeys.LETTER_X));
			assertEquals("lazy", clip.text, "Ctrl+X copies it too");
			assertEquals("", s.get("query"), "and empties the box");
			assertTrue((boolean) s.get("typing"), "which still has the keyboard");
			s.screen.keyPressed(ctrl(InputConstants.KEY_C, ScreenKeys.LETTER_C));
			assertEquals("lazy", clip.text, "an empty box copies nothing over what is there");
			assertEquals(List.of(), s.errors());
		}
	}

	// ---- The sidebar's tab highlight -------------------------------------------------------------------------------

	@Test
	void afterASearchTheTabHighlightIsBackAtItsTab() throws Exception {
		// The highlight slid to under About while the search showed (where its tab, the results, would be), then up from
		// there when the search was left
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", new Switch("Lazy follow").row))) {
			s.screen.selectTab(2);
			float music = settle(s);
			s.screen.search("lazy");
			settle(s);
			s.key(ESC);
			assertEquals(2, (int) s.get("tab"));
			assertEquals(music, highlight(s, 0f), 0.5f, "the highlight is on the Music tab at once");
			assertEquals(List.of(), s.errors());
		}
	}

	/** Moves the highlight on for 3 s of frames; where it ends up. */
	private static float settle(SettingsScreenHarness s) throws Exception {
		float y = 0;
		for (int i = 0; i < 60; i++) {
			y = highlight(s, 0.05f);
		}
		return y;
	}

	private static float highlight(SettingsScreenHarness s, float dt) throws Exception {
		Method m = SkyLyricsScreen.class.getDeclaredMethod("indicatorAt", float.class);
		m.setAccessible(true);
		return (int) m.invoke(s.screen, dt);
	}

	// ---- Song library ----------------------------------------------------------------------------------------------

	@Test
	void theLibraryKeyOnAMouseButtonClosesTheLibrary() throws Exception {
		try (Library lib = new Library(mouseKey(BUTTON_4))) {
			press(lib.screen, 200, 120, BUTTON_4);
			assertTrue(lib.closed(), "Button 4, the library key, closes the library");
			assertFalse(opensNextTick(lib.mod, "libraryClosed"), "the press that closed it must not open it again");
		}
	}

	@Test
	void aRightClickIsNotTheLibraryKeyOnButton4() throws Exception {
		try (Library lib = new Library(mouseKey(BUTTON_4))) {
			press(lib.screen, 200, 120, RIGHT_BUTTON);
			assertFalse(lib.closed());
			assertTrue(opensNextTick(lib.mod, "libraryClosed"));
		}
	}

	@Test
	void ctrlCAndCtrlXCopyAndCutTheLibrarySearch() throws Exception {
		try (Library lib = new Library(null)) {
			Clipboard clip = clipboard(lib.screen);
			lib.set("typing", true);
			lib.set("query", "lofi");
			lib.screen.keyPressed(ctrl(InputConstants.KEY_C, ScreenKeys.LETTER_C));
			assertEquals("lofi", clip.text);
			assertEquals("lofi", lib.get("query"));
			clip.text = "";
			lib.screen.keyPressed(ctrl(InputConstants.KEY_X, ScreenKeys.LETTER_X));
			assertEquals("lofi", clip.text);
			assertEquals("", lib.get("query"));
			assertEquals(List.of(), lib.errors());
		}
	}

	/** The song library with no game running, made as {@link SettingsScreenHarness} makes the settings. */
	private static final class Library implements AutoCloseable {
		final LibraryScreen screen;
		final SkyLyricsClient mod;
		private final LogCapture log = new LogCapture();

		Library(KeyMapping key) throws Exception {
			screen = SettingsScreenHarness.make(LibraryScreen.class);
			mod = SettingsScreenHarness.make(SkyLyricsClient.class);
			bind(mod, "openLibrary", key);
			set("mod", mod);
			set("fault", new ScreenFault("the song library", () -> { }));
			set("picks", new PickInView());
			set("rescue", new ClickRescue());
			set("library", new DemoLibrary());
			set("query", "");
			for (Field f : Screen.class.getDeclaredFields()) {
				if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == List.class) {
					f.setAccessible(true);
					f.set(screen, new ArrayList<>());
				}
			}
			Minecraft game = SettingsScreenHarness.make(SettingsScreenHarness.Game.class);
			Field shown = SettingsScreenHarness.Game.class.getDeclaredField("screensSet");
			shown.setAccessible(true);
			shown.set(game, new java.util.concurrent.CopyOnWriteArrayList<String>());
			Field mc = Screen.class.getDeclaredField("minecraft");
			mc.setAccessible(true);
			mc.set(screen, game);
		}

		/** Whether onClose() ran (it then asks the game, which isn't there, for the screen it came from). */
		boolean closed() throws Exception {
			return get("closed");
		}

		List<String> errors() {
			return log.lines().stream().filter(l -> l.startsWith("ERROR") || l.startsWith("WARN Another error")).toList();
		}

		@SuppressWarnings("unchecked")
		<T> T get(String field) throws Exception {
			Field f = LibraryScreen.class.getDeclaredField(field);
			f.setAccessible(true);
			return (T) f.get(screen);
		}

		void set(String field, Object value) throws Exception {
			Field f = LibraryScreen.class.getDeclaredField(field);
			f.setAccessible(true);
			f.set(screen, value);
		}

		@Override
		public void close() {
			log.close();
		}
	}

	// ---- Helpers ---------------------------------------------------------------------------------------------------

	/** A key mapping bound to mouse button {@code button}, made without its constructor (which files it in the game's list). */
	private static KeyMapping mouseKey(int button) throws Exception {
		KeyMapping key = SettingsScreenHarness.make(KeyMapping.class);
		Field f = KeyMapping.class.getDeclaredField("key");
		f.setAccessible(true);
		f.set(key, InputConstants.Type.MOUSE.getOrCreate(button));
		return key;
	}

	/** Gives the mod this key under {@code field} (openSettings, openLibrary), and the record of a close by its key. */
	private static void bind(SkyLyricsClient mod, String field, KeyMapping key) throws Exception {
		Field f = SkyLyricsClient.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(mod, key);
		for (String closed : List.of("settingsClosed", "libraryClosed")) {
			Field c = SkyLyricsClient.class.getDeclaredField(closed);
			c.setAccessible(true);
			if (c.get(mod) == null) {
				var make = c.getType().getDeclaredConstructor();
				make.setAccessible(true);
				c.set(mod, make.newInstance());
			}
		}
	}

	/** Whether the key would open its screen at the next tick that sees one click of it and the key not held. */
	private static boolean opensNextTick(SkyLyricsClient mod, String field) throws Exception {
		Field f = SkyLyricsClient.class.getDeclaredField(field);
		f.setAccessible(true);
		Object closed = f.get(mod);
		Method opens = closed.getClass().getDeclaredMethod("opens", int.class, boolean.class);
		opens.setAccessible(true);
		return (boolean) opens.invoke(closed, 1, false);
	}

	/** A press and release of mouse button {@code button} at x, y. (Before 1.21.9 the game's Screen has no event methods.) */
	private static void press(SkyLyricsScreen screen, double x, double y, int button) {
		screen.mouseClicked(mouse(x, y, button), false);
		screen.mouseReleased(mouse(x, y, button));
	}

	/** A press of mouse button {@code button} at x, y (the library does nothing on a release but end a drag). */
	private static void press(LibraryScreen screen, double x, double y, int button) {
		screen.mouseClicked(mouse(x, y, button), false);
	}

	private static MouseButtonEvent mouse(double x, double y, int button) {
		//? if >=1.21.9 {
		return new MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0));
		//?} else {
		/*return new MouseButtonEvent(x, y, button);
		*///?}
	}

	/**
	 * The edit-shortcut key and a letter: Ctrl, or Cmd on a Mac, whichever the game's own text boxes take for copy and cut
	 * here. {@code key} is where it is on the keyboard, {@code letter} the letter it types there (26.3 tells both).
	 */
	private static KeyEvent ctrl(int key, int letter) {
		KeyEvent event = withModifiers(key, letter, CTRL);
		return event.hasControlDownWithQuirk() ? event : withModifiers(key, letter, CMD);
	}

	/** The Cmd key's modifier bits: GLFW's Super bit before 26.3, SDL's two GUI keys from 26.3 on (InputConstants.MOD_SUPER). */
	//? if >=26.3 {
	/*private static final int CMD = InputConstants.MOD_SUPER;
	*///?} else {
	private static final int CMD = 8;
	//?}

	private static KeyEvent withModifiers(int key, int letter, int modifiers) {
		//? if >=26.3 {
		/*return new KeyEvent(key, letter, modifiers);
		*///?} else {
		return new KeyEvent(letter, 0, modifiers);
		//?}
	}

	/** The game's clipboard, kept here. */
	static final class Clipboard extends KeyboardHandler {
		String text = "";

		private Clipboard() {
			super(null);
		}

		@Override
		public String getClipboard() {
			return text;
		}

		@Override
		public void setClipboard(String text) {
			this.text = text;
		}
	}

	/** Gives the screen's game a clipboard of its own. */
	private static Clipboard clipboard(Screen screen) throws Exception {
		Field mc = Screen.class.getDeclaredField("minecraft");
		mc.setAccessible(true);
		Minecraft game = (Minecraft) mc.get(screen);
		Clipboard clip = SettingsScreenHarness.make(Clipboard.class);
		clip.text = "";
		Field f = Minecraft.class.getDeclaredField("keyboardHandler");
		f.setAccessible(true);
		f.set(game, clip);
		return clip;
	}
}
