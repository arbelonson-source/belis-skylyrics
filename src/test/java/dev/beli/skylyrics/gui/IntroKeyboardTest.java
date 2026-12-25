package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.ScreenNarrationCollector;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;

/**
 * The tour with the keyboard alone, its buttons pressed the way Enter presses them and the window resized under it the
 * way the game does (a resize builds the page again), and what the Narrator hears meanwhile.
 */
class IntroKeyboardTest {
	private final List<String> left = new ArrayList<>();
	private final LogCapture log = new LogCapture();
	private Consumer<SkyLyricsConfig> oldSave;
	private IntroScreen tour;

	/** A tour made without its constructor (that needs a running game), on settings of its own that are never written. */
	@BeforeEach
	void tour() throws Exception {
		oldSave = IntroScreen.save;
		IntroScreen.save = cfg -> { };
		tour = SettingsScreenHarness.make(IntroScreen.class);
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		set(IntroScreen.class, "cfg", cfg);
		set(IntroScreen.class, "theme", IntroScreen.startLook(cfg));
		set(IntroScreen.class, "fault", new ScreenFault("the tour", () -> left.add("left after an error")));
		set(IntroScreen.class, "buttons", new java.util.HashMap<String, Button>());
		set(Screen.class, "title", Component.literal("Beli's SkyLyrics"));
		// The lists a screen keeps its widgets in, which its field initialisers would have made
		for (Field f : Screen.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && f.getType() == List.class) {
				set(Screen.class, f.getName(), new ArrayList<>());
			}
		}
		// A game whose last input was the keyboard's, so a page that shows puts the keyboard on its first button
		Minecraft game = SettingsScreenHarness.make(Minecraft.class);
		for (Field f : Minecraft.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && f.getType() == InputType.class) {
				f.setAccessible(true);
				f.set(game, InputType.KEYBOARD_TAB);
			}
		}
		set(Screen.class, "minecraft", game);
		size(427, 240);
	}

	@AfterEach
	void putBack() {
		IntroScreen.save = oldSave;
		log.close();
	}

	private void set(Class<?> owner, String field, Object value) throws ReflectiveOperationException {
		Field f = owner.getDeclaredField(field);
		f.setAccessible(true);
		f.set(tour, value);
	}

	private void size(int width, int height) throws ReflectiveOperationException {
		set(Screen.class, "width", width);
		set(Screen.class, "height", height);
	}

	/** The tour showing page {@code page}, as it is built when it opens. */
	private void show(int page) throws ReflectiveOperationException {
		set(IntroScreen.class, "page", page);
		tour.rebuildWidgets();
	}

	/** The window made {@code width} x {@code height}: the game builds the screen again for the new size. */
	private void resize(int width, int height) throws ReflectiveOperationException {
		size(width, height);
		tour.rebuildWidgets();
	}

	@SuppressWarnings("unchecked")
	private Button button(String tag) throws ReflectiveOperationException {
		Field f = IntroScreen.class.getDeclaredField("buttons");
		f.setAccessible(true);
		Button b = ((Map<String, Button>) f.get(tour)).get(tag);
		assertNotNull(b, "no " + tag + " button on this page");
		return b;
	}

	/** Tab until the keyboard is on that button. */
	private void tabTo(String tag) throws ReflectiveOperationException {
		tour.setFocused(button(tag));
	}

	/** Enter on the button the keyboard is on. */
	private void enter() {
		Button b = (Button) tour.getFocused();
		assertNotNull(b, "the keyboard is on nothing");
		//? if >=1.21.9 {
		b.onPress(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
		//?} else {
		/*b.onPress();
		*///?}
	}

	private String focused() {
		return tour.getFocused() instanceof Button b ? b.getMessage().getString() : String.valueOf(tour.getFocused());
	}

	private void noErrors() {
		assertEquals(List.of(), left, "the tour hit an error: " + log.lines());
	}

	@Test
	void afterPickingALookTheKeyboardStaysWhereItWentWhenTheWindowIsResized() throws Exception {
		show(1);
		tabTo("look+");
		enter(); // the next look
		tabTo("next");
		resize(320, 240); // F11, or the window dragged smaller
		noErrors();
		assertSame(button("next"), tour.getFocused(), "the keyboard jumped back to \"" + focused() + "\"; Enter would pick a look, not go on");
		resize(427, 240);
		assertSame(button("next"), tour.getFocused(), "and back to the first size: on \"" + focused() + "\"");
		enter();
		noErrors();
		Field page = IntroScreen.class.getDeclaredField("page");
		page.setAccessible(true);
		assertEquals(2, page.getInt(tour), "Enter after the resize goes on to the layouts");
	}

	@Test
	void aResizeKeepsTheKeyboardOnTheButtonItIsOn() throws Exception {
		show(1);
		tabTo("back");
		resize(320, 240);
		noErrors();
		assertSame(button("back"), tour.getFocused(), "on \"" + focused() + "\"");
		show(2);
		tabTo("layout2");
		enter(); // Lines: the page is built again with Lines selected
		noErrors();
		assertSame(button("layout2"), tour.getFocused(), "on \"" + focused() + "\"");
		tabTo("next");
		resize(427, 240);
		assertSame(button("next"), tour.getFocused(), "on \"" + focused() + "\"");
	}

	/** One narration as the game runs it once a key was pressed: only what changed since the last one is said. */
	private String narrate(ScreenNarrationCollector narration) {
		//? if >=26.3 {
		/*narration.update(tour::updateNarrationState, net.minecraft.client.gui.narration.NarrationTrigger.KEYBOARD);
		*///?} else {
		narration.update(tour::updateNarrationState);
		//?}
		return narration.collectNarrationText(false);
	}

	@Test
	void eachPageIsSaidOnceWithWhereItIsInTheTour() throws Exception {
		ScreenNarrationCollector narration = new ScreenNarrationCollector();
		show(0);
		String first = narrate(narration);
		assertTrue(first.startsWith("Beli's SkyLyrics, Page 1 of 5, The lyrics of the song"), first);
		for (int page = 1; page < IntroScreen.PAGES; page++) {
			tabTo("next");
			enter();
			noErrors();
			String said = narrate(narration);
			assertTrue(said.contains("Page " + (page + 1) + " of 5"), "page " + (page + 1) + " says: " + said);
			assertEquals(said.indexOf("Page "), said.lastIndexOf("Page "), "said twice: " + said);
			// Nothing pressed since: the page is not read again
			String again = narrate(narration);
			assertFalse(again.contains("Page "), "page " + (page + 1) + " read again: " + again);
		}
		// Back from the last page: the page before is said again, with its place
		tabTo("back");
		enter();
		String back = narrate(narration);
		assertTrue(back.contains("Where the songs come from") && back.contains("Page 4 of 5"), back);
	}

	/** Calm motion on the looks page: Enter turns it on and off again, the keyboard stays on it, and the look stays as it is. */
	@Test
	void calmMotionCanBeTurnedOnOnTheLooksPage() throws Exception {
		SkyLyricsConfig cfg = (SkyLyricsConfig) get("cfg");
		Object look = get("theme");
		show(1);
		tabTo("calm");
		assertEquals("Calm motion: off", focused());
		enter();
		noErrors();
		assertTrue(cfg.calmMotion);
		assertEquals(true, get("unsaved"), "kept when the tour is done");
		assertSame(button("calm"), tour.getFocused(), "on \"" + focused() + "\"");
		assertEquals("Calm motion: on", focused());
		assertEquals(look, get("theme"));
		assertEquals(look, IntroScreen.startLook(cfg), "still the same look");
		enter();
		assertFalse(cfg.calmMotion);
		// A window too short for it goes without: 854x480 at GUI scale 4
		resize(213, 120);
		noErrors();
		assertFalse(((Map<?, ?>) get("buttons")).containsKey("calm"));
	}

	private Object get(String field) throws ReflectiveOperationException {
		Field f = IntroScreen.class.getDeclaredField(field);
		f.setAccessible(true);
		return f.get(tour);
	}

	@Test
	void pickingALookSaysOnlyTheLook() throws Exception {
		ScreenNarrationCollector narration = new ScreenNarrationCollector();
		show(1);
		tabTo("look+");
		narrate(narration);
		enter();
		noErrors();
		String said = narrate(narration);
		assertFalse(said.contains("Pick a look") || said.contains("Page "), "the page is read again: " + said);
		Field theme = IntroScreen.class.getDeclaredField("theme");
		theme.setAccessible(true);
		assertTrue(said.contains(Themes.ALL.get(theme.getInt(tour)).name().get()), said);
	}
}
