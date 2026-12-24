package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ESC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.IntPredicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.dev.DevPad;
import dev.beli.skylyrics.media.DemoLibrary;
import dev.beli.skylyrics.media.HeardLibrary;

/**
 * The settings and the song library worked the way a controller mod (Controlify) works a screen: the D-pad asks the
 * screen where the focus goes next, A presses Enter and never lets go of it, B calls onClose, and LB and RB turn the
 * tab of the tab bar among the screen's children.
 */
class ControllerNavigationTest {
	@TempDir
	Path dir;

	private static void pad(Screen screen, ScreenDirection direction) {
		screen.nextFocusPath(new FocusNavigationEvent.ArrowNavigation(direction));
	}

	/** A controller's A: Enter pressed, no release ever. */
	private static void pressA(Screen screen) {
		press(screen, ENTER);
	}

	/** A key press handed to the screen the way the game does (before 1.21.9 the game hands three numbers, not an event). */
	private static void press(Screen screen, int key) {
		//? if >=1.21.9 {
		screen.keyPressed(new KeyEvent(key, 0, 0));
		//?} else {
		/*screen.keyPressed(key, 0, 0);
		*///?}
	}

	/** RB ({@code dir} 1) or LB (-1), as Controlify turns a screen's tabs. */
	private static void bumper(Screen screen, int dir) throws Exception {
		TabNavigationBar bar = screen.children().stream().filter(TabNavigationBar.class::isInstance)
				.map(TabNavigationBar.class::cast).findFirst().orElse(null);
		assertNotNull(bar, "a controller has no tabs to turn here");
		Field manager = TabNavigationBar.class.getDeclaredField("tabManager");
		manager.setAccessible(true);
		Field tabs = TabNavigationBar.class.getDeclaredField("tabs");
		tabs.setAccessible(true);
		List<?> all = (List<?>) tabs.get(bar);
		int at = all.indexOf(((TabManager) manager.get(bar)).getCurrentTab());
		bar.selectTab(Math.floorMod(at + dir, all.size()), true);
	}

	private static final class Switch {
		boolean on;
		final Controls.Toggle row;

		Switch(String name) {
			row = new Controls.Toggle(name, "What it does", () -> on, v -> on = v);
		}
	}

	/** The settings with a controller: no key is ever down on the keyboard. */
	private static SettingsScreenHarness settings(Controls.Row... rows) throws Exception {
		SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", rows));
		s.setIfThere("keyDown", (IntPredicate) key -> false);
		return s;
	}

	@Test
	void theDpadMovesOverTheSettingsRows() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		Switch lock = new Switch("View lock");
		try (SettingsScreenHarness s = settings(lazy.row, lock.row)) {
			pad(s.screen, ScreenDirection.DOWN);
			assertSame(lazy.row, s.focus());
			pad(s.screen, ScreenDirection.DOWN);
			assertSame(lock.row, s.focus());
			pad(s.screen, ScreenDirection.UP);
			assertSame(lazy.row, s.focus());
			pad(s.screen, ScreenDirection.UP);
			assertEquals("PREVIEW", s.focus(), "the header button is reached too");
			assertNull(s.screen.getFocused(), "the tab bar never takes the focus");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void aTabEventGoesToTheNextControlAndBack() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		Switch lock = new Switch("View lock");
		try (SettingsScreenHarness s = settings(lazy.row, lock.row)) {
			s.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(true));
			s.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(true));
			assertSame(lock.row, s.focus());
			s.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(false));
			assertSame(lazy.row, s.focus());
		}
	}

	@Test
	void aFlipsASwitchEveryTimeThoughItIsNeverLetGo() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = settings(lazy.row)) {
			pad(s.screen, ScreenDirection.DOWN);
			pressA(s.screen);
			assertTrue(lazy.on);
			pressA(s.screen);
			assertFalse(lazy.on, "a second A did nothing: the first counted as still held");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theDpadSidewaysChangesASliderAndWalksTheFooter() throws Exception {
		double[] glow = {0.5};
		Controls.Slider row = new Controls.Slider("Glow", "Soft light", 0, 1, 0.05, () -> glow[0], v -> glow[0] = v,
				v -> Math.round(v * 100) + "%");
		try (SettingsScreenHarness s = settings(row)) {
			pad(s.screen, ScreenDirection.DOWN);
			pad(s.screen, ScreenDirection.RIGHT);
			pad(s.screen, ScreenDirection.RIGHT);
			assertEquals(0.6, glow[0], 1e-9);
			pad(s.screen, ScreenDirection.DOWN);
			assertEquals("RESET", s.focus());
			pad(s.screen, ScreenDirection.RIGHT);
			assertEquals("DONE", s.focus());
			pad(s.screen, ScreenDirection.LEFT);
			assertEquals("RESET", s.focus());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theDpadUpFromTheFooterGoesBackToTheRows() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = settings(lazy.row)) {
			pad(s.screen, ScreenDirection.DOWN);
			pad(s.screen, ScreenDirection.DOWN);
			assertEquals("RESET", s.focus());
			pad(s.screen, ScreenDirection.UP);
			assertSame(lazy.row, s.focus());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theBumpersTurnTheSettingsTabs() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			int first = s.get("tab");
			bumper(s.screen, 1);
			assertEquals((first + 1) % 5, (int) s.get("tab"));
			bumper(s.screen, -1);
			bumper(s.screen, -1);
			assertEquals(Math.floorMod(first - 1, 5), (int) s.get("tab"));
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void bLeavesThePreviewAndTheSearchBeforeTheSettings() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			s.screen.setPreview(true);
			s.screen.onClose();
			assertFalse((boolean) s.get("preview"));
			assertFalse(s.closed());
			s.screen.search("lazy");
			s.screen.onClose();
			assertEquals("", s.get("query"));
			assertFalse(s.closed());
			s.screen.onClose();
			assertTrue(s.closed());
		}
	}

	/** The song library on its playlists, with the made-up songs. */
	static final class Shelves implements AutoCloseable {
		final LibraryScreen screen = SettingsScreenHarness.make(LibraryScreen.class);
		private final LogCapture log = new LogCapture();

		Shelves() throws Exception {
			set("mod", SettingsScreenHarness.make(SkyLyricsClient.class));
			set("fault", new ScreenFault("the song library", () -> { }));
			set("picks", new PickInView());
			set("rescue", new ClickRescue());
			set("library", new DemoLibrary());
			set("shelves", new EnumMap<>(LibraryScreen.Section.class));
			set("section", LibraryScreen.Section.PLAYLISTS);
			set("query", "");
			set("openedName", "");
			set("selected", -1);
			set("stop", -1);
			set("openedFrom", -1);
			set("clock", 10f);
			set("cols", 3);
			set("shelfRows", 2);
			set("cellH", 60);
			set("viewH", 150);
			set("viewW", 300);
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

		List<String> errors() {
			return log.lines().stream().filter(l -> l.startsWith("ERROR") || l.startsWith("WARN Another error")).toList();
		}

		@Override
		public void close() {
			log.close();
		}
	}

	/** Puts made-up settings, covers in a grid, in place of the player's file for a test; returns what was there. */
	private static Object settingsInstead() throws Exception {
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		Object before = instance.get(null);
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Field blocked = SkyLyricsConfig.class.getDeclaredField("saveBlocked");
		blocked.setAccessible(true);
		blocked.setBoolean(cfg, true);
		cfg.libraryView = SkyLyricsConfig.LibraryView.GRID;
		instance.set(null, cfg);
		return before;
	}

	private static void settingsBack(Object before) throws Exception {
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, before);
	}

	@Test
	void theDpadMovesOverTheCoversAOpensAndBGoesBackBeforeClosing() throws Exception {
		Object before = settingsInstead();
		try (Shelves lib = new Shelves()) {
			pad(lib.screen, ScreenDirection.RIGHT);
			int first = lib.get("selected");
			assertTrue(first >= 0, "the D-pad chose no cover");
			// The covers have popped in: one that isn't on screen yet can't be pressed
			lib.set("clock", 20f);
			pad(lib.screen, ScreenDirection.RIGHT);
			assertEquals(first + 1, (int) lib.get("selected"));
			pad(lib.screen, ScreenDirection.DOWN);
			assertEquals(first + 4, (int) lib.get("selected"), "down a row of three");
			pad(lib.screen, ScreenDirection.UP);
			pad(lib.screen, ScreenDirection.LEFT);
			assertEquals(first, (int) lib.get("selected"));
			assertNull(lib.get("opened"));
			pressA(lib.screen);
			assertNotNull(lib.get("opened"), "A opens the playlist");
			lib.screen.onClose();
			assertNull(lib.get("opened"), "B goes back to the playlists");
			assertFalse((boolean) lib.get("closed"));
			assertEquals(first, (int) lib.get("selected"), "on the playlist it came from");
			lib.screen.onClose();
			assertTrue((boolean) lib.get("closed"), "a second B closes the library");
			assertEquals(List.of(), lib.errors().stream().filter(l -> !l.contains("(closing)")).toList());
		} finally {
			settingsBack(before);
		}
	}

	/** What the Narrator is prompted to say. */
	private interface Press {
		void run() throws Exception;
	}

	/**
	 * What the Narrator says after {@code press}: nothing unless the screen asks for narration itself. For a keyboard's keys
	 * the game asks before the screen sees them; a controller mod calls the screen directly, so nobody else does.
	 */
	private static String heard(Screen screen, Press press) throws Exception {
		Field due = Screen.class.getDeclaredField("nextNarrationTime");
		due.setAccessible(true);
		due.setLong(screen, Long.MAX_VALUE);
		press.run();
		if (due.getLong(screen) == Long.MAX_VALUE) {
			return "(nothing)";
		}
		Method words = screen.getClass().getDeclaredMethod("focusNarration");
		words.setAccessible(true);
		return (String) words.invoke(screen);
	}

	private static void assertSays(String said, String... parts) {
		for (String part : parts) {
			assertTrue(said.contains(part), "the Narrator said '" + said + "', not '" + part + "'");
		}
	}

	@Test
	void theNarratorReadsEachRowTheDpadLandsOnAndWhatAChangesItTo() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		int[] picked = {0};
		Controls.Segmented direction = new Controls.Segmented("Direction", "Where", new String[] {"Follow", "N", "E"},
				() -> picked[0], i -> picked[0] = i);
		double[] glow = {0.5};
		Controls.Slider light = new Controls.Slider("Glow", "Soft light", 0, 1, 0.05, () -> glow[0], v -> glow[0] = v,
				v -> Math.round(v * 100) + "%");
		try (SettingsScreenHarness s = settings(lazy.row, direction, light)) {
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.DOWN)), "Lazy follow", "toggle", "Off");
			assertSays(heard(s.screen, () -> pressA(s.screen)), "Lazy follow", "toggle", "On");
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.DOWN)), "Direction", "choice", "Follow", "1 of 3");
			assertSays(heard(s.screen, () -> pressA(s.screen)), "Direction", "N", "2 of 3");
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.DOWN)), "Glow", "slider", "50 percent");
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.RIGHT)), "Glow", "55 percent");
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.DOWN)), "Reset all", "button");
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.RIGHT)), "Done", "button");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theNarratorNamesTheSettingsTabTheBumpersTurnTo() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			pad(s.screen, ScreenDirection.DOWN);
			assertSays(heard(s.screen, () -> bumper(s.screen, 1)), "Look", "tab", "2 of 5");
			assertSays(heard(s.screen, () -> bumper(s.screen, -1)), "Lyrics", "tab", "1 of 5", "Lazy follow");
			assertEquals(List.of(), s.errors());
		}
	}

	/** The settings with the preview showing, opened by A on its button. */
	private static SettingsScreenHarness previewing() throws Exception {
		SettingsScreenHarness s = settings(new Switch("Lazy follow").row);
		pad(s.screen, ScreenDirection.DOWN);
		pad(s.screen, ScreenDirection.UP);
		assertEquals("PREVIEW", s.focus());
		assertSays(heard(s.screen, () -> pressA(s.screen)), "Nothing is playing");
		return s;
	}

	@Test
	void theNarratorSaysWhereTheControllerIsAfterBLeavesThePreview() throws Exception {
		try (SettingsScreenHarness s = previewing()) {
			assertSays(heard(s.screen, s.screen::onClose), "Preview", "button");
			assertFalse(s.closed());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theNarratorSaysWhereTheControllerIsAfterALeavesThePreview() throws Exception {
		try (SettingsScreenHarness s = previewing()) {
			assertSays(heard(s.screen, () -> pressA(s.screen)), "Preview", "button");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theNarratorSaysWhereTheControllerIsAfterTheDpadLeavesThePreview() throws Exception {
		try (SettingsScreenHarness s = previewing()) {
			assertSays(heard(s.screen, () -> pad(s.screen, ScreenDirection.DOWN)), "Preview", "button");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theNarratorSaysTheSearchWasClearedByB() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			s.screen.search("lazy");
			assertSays(heard(s.screen, s.screen::onClose), "Search cleared");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theNarratorReadsTheCoversAPlaylistTheSectionsAndWhereBGoesBack() throws Exception {
		Object before = settingsInstead();
		try (Shelves lib = new Shelves()) {
			assertSays(heard(lib.screen, () -> pad(lib.screen, ScreenDirection.RIGHT)), "Late-night building", "1 of ");
			lib.set("clock", 20f);
			assertSays(heard(lib.screen, () -> pad(lib.screen, ScreenDirection.RIGHT)), "2 of ");
			assertSays(heard(lib.screen, () -> pad(lib.screen, ScreenDirection.UP)), "button");
			assertSays(heard(lib.screen, () -> pad(lib.screen, ScreenDirection.DOWN)), "2 of ");
			pad(lib.screen, ScreenDirection.LEFT);
			assertSays(heard(lib.screen, () -> pressA(lib.screen)), "Late-night building");
			assertSays(heard(lib.screen, lib.screen::onClose), "Playlists", "Late-night building", "1 of ");
			assertSays(heard(lib.screen, () -> bumper(lib.screen, 1)), "Search", "1 of 3");
			assertSays(heard(lib.screen, () -> bumper(lib.screen, 1)), "Liked", "2 of 3");
			assertSays(heard(lib.screen, () -> bumper(lib.screen, -1)), "Search", "1 of 3");
			assertEquals(List.of(), lib.errors());
		} finally {
			settingsBack(before);
		}
	}

	@Test
	void thePadLogSaysWhatTheSettingsAreOnAndWhatItIsSetTo() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		int[] picked = {0};
		Controls.Segmented direction = new Controls.Segmented("Direction", "Where", new String[] {"Follow", "N", "E"},
				() -> picked[0], i -> picked[0] = i);
		try (SettingsScreenHarness s = settings(lazy.row, direction)) {
			assertEquals("pad pressed rs; screen=SkyLyricsScreen tab='Lyrics' focus='' mode=x",
					DevPad.line("pressed rs", s.screen, "mode=x"));
			pad(s.screen, ScreenDirection.DOWN);
			assertEquals("pad pressed down; screen=SkyLyricsScreen tab='Lyrics' focus='Lazy follow' value='Off' mode=x",
					DevPad.line("pressed down", s.screen, "mode=x"));
			pad(s.screen, ScreenDirection.DOWN);
			assertEquals("tab='Lyrics' focus='Direction' value='Follow'", s.screen.testState());
			pressA(s.screen);
			assertEquals("tab='Lyrics' focus='Direction' value='N'", s.screen.testState());
			pad(s.screen, ScreenDirection.DOWN);
			assertEquals("tab='Lyrics' focus='RESET'", s.screen.testState());
			bumper(s.screen, 1);
			assertTrue(s.screen.testState().startsWith("tab='Look' "), s.screen.testState());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void thePadLogSaysTheSectionCoverAndOpenedPlaylist() throws Exception {
		Object before = settingsInstead();
		try (Shelves lib = new Shelves()) {
			assertEquals("pad pressed ls; screen=LibraryScreen section='PLAYLISTS' focus='' opened='' mode=x",
					DevPad.line("pressed ls", lib.screen, "mode=x"));
			pad(lib.screen, ScreenDirection.RIGHT);
			assertEquals("section='PLAYLISTS' focus='cover 1 Late-night building' opened=''", lib.screen.testState());
			lib.set("clock", 20f);
			pad(lib.screen, ScreenDirection.UP);
			assertEquals("section='PLAYLISTS' focus='view 1' opened=''", lib.screen.testState());
			pad(lib.screen, ScreenDirection.DOWN);
			pressA(lib.screen);
			assertEquals("section='PLAYLISTS' focus='' opened='Late-night building'", lib.screen.testState());
			lib.screen.onClose();
			assertEquals("section='PLAYLISTS' focus='cover 1 Late-night building' opened=''", lib.screen.testState());
			bumper(lib.screen, 1);
			assertEquals("section='SEARCH' focus='' opened=''", lib.screen.testState());
		} finally {
			settingsBack(before);
		}
	}

	@Test
	void escStillGoesBackOneStepFromTheKeyboard() throws Exception {
		Object before = settingsInstead();
		try (Shelves lib = new Shelves()) {
			pad(lib.screen, ScreenDirection.RIGHT);
			lib.set("clock", 20f);
			pressA(lib.screen);
			assertNotNull(lib.get("opened"));
			press(lib.screen, ESC);
			assertNull(lib.get("opened"));
			assertFalse((boolean) lib.get("closed"));
		} finally {
			settingsBack(before);
		}
	}

	@Test
	void theBumpersTurnTheLibrarySectionsWithoutLandingInTheSearchBox() throws Exception {
		try (Shelves lib = new Shelves()) {
			bumper(lib.screen, 1);
			assertEquals(LibraryScreen.Section.SEARCH, lib.get("section"));
			assertFalse((boolean) lib.get("typing"), "a controller can't type there");
			bumper(lib.screen, 1);
			assertEquals(LibraryScreen.Section.LIKED, lib.get("section"));
			bumper(lib.screen, -1);
			bumper(lib.screen, -1);
			assertEquals(LibraryScreen.Section.PLAYLISTS, lib.get("section"));
			assertEquals(List.of(), lib.errors());
		}
	}

	private static TabNavigationBar bar(Screen screen) {
		return (TabNavigationBar) screen.children().get(0);
	}

	@Test
	void oneDpadPressCountsAsOneMoveAndTurningToTheTabAlreadyOnDoesNothing() throws Exception {
		int before = ControllerNav.moves();
		assertNotNull(ControllerNav.arrow(new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN)));
		assertEquals(before + 1, ControllerNav.moves());
		assertNull(ControllerNav.arrow(new FocusNavigationEvent.TabNavigation(true)));
		assertEquals(before + 1, ControllerNav.moves());
		List<Integer> turned = new ArrayList<>();
		TabNavigationBar bar = ControllerNav.tabBar(3, () -> 1, turned::add);
		bar.selectTab(1, false);
		assertEquals(List.of(), turned);
		bar.selectTab(2, false);
		assertEquals(List.of(2), turned);
	}

	@Test
	void theBumpersLeaveThePreviewAndTheSearchBox() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			int first = s.get("tab");
			s.screen.setPreview(true);
			s.set("typing", true);
			bumper(s.screen, 1);
			assertFalse((boolean) s.get("preview"));
			assertFalse((boolean) s.get("typing"));
			assertEquals(first + 1, (int) s.get("tab"));
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theBumpersCountFromTheTabTheSearchStartedOn() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			bumper(s.screen, 1);
			int from = s.get("tab");
			s.screen.search("lazy");
			bumper(s.screen, 1);
			assertEquals(from + 1, (int) s.get("tab"));
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void aControllerModFocusingTheTabBarFocusesNothing() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			s.screen.setFocused(bar(s.screen));
			assertNull(s.screen.getFocused());
		}
	}

	@Test
	void theDpadSidewaysDoesNotWalkTheHiddenFooterInThePreview() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			pad(s.screen, ScreenDirection.DOWN);
			pad(s.screen, ScreenDirection.DOWN);
			assertEquals("RESET", s.focus());
			s.screen.setPreview(true);
			pad(s.screen, ScreenDirection.RIGHT);
			assertEquals("RESET", s.focus());
		}
	}

	@Test
	void bLeavesAnEmptySearchBoxAndAFinishedSearchBeforeTheSettings() throws Exception {
		try (SettingsScreenHarness s = settings(new Switch("Lazy follow").row)) {
			s.set("typing", true); // the box was clicked, nothing typed yet
			s.screen.onClose();
			assertFalse((boolean) s.get("typing"));
			assertFalse(s.closed());
			s.screen.search("lazy");
			s.set("typing", false); // the D-pad left the box for the results
			s.screen.onClose();
			assertEquals("", s.get("query"));
			assertFalse(s.closed());
		}
	}

	@Test
	void theLibraryHasNoTabsBeforeItIsOpenAndAsManyAsItsSections() throws Exception {
		try (Shelves lib = new Shelves()) {
			lib.set("library", null);
			assertEquals(List.of(), lib.screen.children());
			lib.set("library", new DemoLibrary());
			TabNavigationBar all = bar(lib.screen);
			assertTrue(all == bar(lib.screen), "the same bar while the sections stay");
			lib.set("library", new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER));
			assertFalse(all == bar(lib.screen), "a new bar for the two sections of the songs heard");
			lib.screen.setFocused(bar(lib.screen));
			assertNull(lib.screen.getFocused());
		}
	}

	/** The time the Narrator is next due to speak, which a key press sets. */
	private static Field narrationTime() throws Exception {
		Field f = Screen.class.getDeclaredField("nextNarrationTime");
		f.setAccessible(true);
		return f;
	}

	@Test
	void theBumpersAreAKeyPressToTheLibrary() throws Exception {
		try (Shelves lib = new Shelves()) {
			lib.set("keyboardLast", false);
			lib.set("wheelPick", true);
			lib.set("sayResults", true);
			narrationTime().setLong(lib.screen, 0);
			bumper(lib.screen, 1);
			assertTrue((boolean) lib.get("keyboardLast"));
			assertFalse((boolean) lib.get("wheelPick"));
			assertFalse((boolean) lib.get("sayResults"));
			assertTrue(narrationTime().getLong(lib.screen) > 0, "the new section is read out");
			assertEquals(List.of(), lib.errors());
		}
	}

	@Test
	void bIsAKeyPressToTheLibraryAndTheTabEventsGoBothWays() throws Exception {
		Object before = settingsInstead();
		try (Shelves lib = new Shelves()) {
			lib.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(true));
			int first = lib.get("selected");
			lib.set("clock", 20f);
			lib.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(true));
			assertEquals(first + 1, (int) lib.get("selected"));
			lib.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(false));
			assertEquals(first, (int) lib.get("selected"));
			pressA(lib.screen);
			assertNotNull(lib.get("opened"));
			lib.set("keyboardLast", false);
			lib.set("sayResults", true);
			narrationTime().setLong(lib.screen, 0);
			lib.screen.onClose();
			assertNull(lib.get("opened"));
			assertTrue((boolean) lib.get("keyboardLast"));
			assertFalse((boolean) lib.get("sayResults"));
			assertTrue(narrationTime().getLong(lib.screen) > 0, "the step back is read out");
		} finally {
			settingsBack(before);
		}
	}

	/**
	 * Controlify (3.x, for 1.21.x) counts a D-pad press as a move, and waits its repeat delay before the next one of a held
	 * D-pad, only when the screen hands back a path, which it then applies. With none, a held D-pad ran over the rows,
	 * covers and slider steps once every game tick, three times as fast as on Minecraft's own screens.
	 */
	private static ComponentPath moved(Screen screen, FocusNavigationEvent event) {
		ComponentPath path = screen.nextFocusPath(event);
		assertNotNull(path, "no path handed back: a held D-pad moves every game tick");
		path.applyFocus(true); // as the controller mod changes the focus to it
		assertNull(screen.getFocused(), "the path took the focus");
		return path;
	}

	@Test
	void aDpadPressInTheSettingsHandsBackAPathThatMovesNothingMore() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		Switch lock = new Switch("View lock");
		double[] glow = {0.5};
		Controls.Slider light = new Controls.Slider("Glow", "Soft light", 0, 1, 0.05, () -> glow[0], v -> glow[0] = v,
				v -> Math.round(v * 100) + "%");
		try (SettingsScreenHarness s = settings(lazy.row, lock.row, light)) {
			int tab = s.get("tab");
			moved(s.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN));
			assertSame(lazy.row, s.focus());
			moved(s.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN));
			assertSame(lock.row, s.focus());
			moved(s.screen, new FocusNavigationEvent.TabNavigation(true));
			assertSame(light, s.focus());
			moved(s.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.RIGHT));
			assertEquals(0.55, glow[0], 1e-9, "one step for one press");
			assertSame(light, s.focus());
			moved(s.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN));
			moved(s.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.RIGHT));
			assertEquals("DONE", s.focus());
			assertEquals(tab, (int) s.get("tab"), "the path turned the tab");
			assertFalse(lazy.on);
			assertFalse(lock.on);
			assertFalse(s.closed());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void aDpadPressInTheLibraryHandsBackAPathThatMovesNothingMore() throws Exception {
		Object before = settingsInstead();
		try (Shelves lib = new Shelves()) {
			moved(lib.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.RIGHT));
			int first = lib.get("selected");
			assertTrue(first >= 0, "the D-pad chose no cover");
			lib.set("clock", 20f);
			moved(lib.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.RIGHT));
			assertEquals(first + 1, (int) lib.get("selected"));
			moved(lib.screen, new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN));
			assertEquals(first + 4, (int) lib.get("selected"));
			assertEquals(LibraryScreen.Section.PLAYLISTS, lib.get("section"), "the path turned the section");
			assertNull(lib.get("opened"));
			assertFalse((boolean) lib.get("closed"));
			assertEquals(List.of(), lib.errors());
		} finally {
			settingsBack(before);
		}
	}
}
