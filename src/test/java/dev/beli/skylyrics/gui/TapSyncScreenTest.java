package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.ScreenNarrationCollector;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.TapSession.Page;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.media.Track;

/** The Tap to sync screen with the keyboard, the mouse and a controller mod's calls, and what the Narrator hears. */
class TapSyncScreenTest {
	private static final long MS = 1_000_000L;
	private static final Track SONG = new Track("Paper Moon", "Nova Lane", "", 180_000, "", "spotify");
	private final List<String> left = new ArrayList<>();
	private final LogCapture log = new LogCapture();
	private final SkyLyricsConfig cfg = new SkyLyricsConfig();
	private Lyrics lyrics;
	private long position;
	private long clock = 50_000 * MS;
	private TapSession session;
	private TapSyncScreen screen;

	/** The screen made without its constructor (that needs a running game), on a song that only moves when the test says so. */
	@BeforeEach
	void open() throws Exception {
		List<LyricLine> lines = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			lines.add(new LyricLine(5_000 + i * 4_000L, "made-up line " + i));
		}
		lyrics = new Lyrics(lines, true, false);
		session = new TapSession(() -> new TapSession.Song(SONG, lyrics, "No lyrics", position, true, true), cfg, () -> { }, () -> clock);
		screen = SettingsScreenHarness.make(TapSyncScreen.class);
		set(TapSyncScreen.class, "session", session);
		set(TapSyncScreen.class, "keys", new TapKeys(System.nanoTime() - 5_000 * MS));
		set(TapSyncScreen.class, "message", new MessageNarration());
		set(TapSyncScreen.class, "fault", new ScreenFault("tap to sync", () -> left.add("left after an error")));
		set(TapSyncScreen.class, "buttons", new LinkedHashMap<String, Button>());
		set(TapSyncScreen.class, "said", "");
		set(TapSyncScreen.class, "byKeyboard", true);
		set(Screen.class, "title", Component.literal("Tap to sync"));
		for (Field f : Screen.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && f.getType() == List.class) {
				set(Screen.class, f.getName(), new ArrayList<>());
			}
		}
		Minecraft game = SettingsScreenHarness.make(Minecraft.class);
		for (Field f : Minecraft.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && f.getType() == InputType.class) {
				f.setAccessible(true);
				f.set(game, InputType.KEYBOARD_TAB);
			}
		}
		set(Screen.class, "minecraft", game);
		set(Screen.class, "width", 427);
		set(Screen.class, "height", 240);
		screen.rebuildWidgets();
		noErrors();
	}

	@AfterEach
	void close() {
		log.close();
	}

	private void set(Class<?> owner, String field, Object value) throws ReflectiveOperationException {
		Field f = owner.getDeclaredField(field);
		f.setAccessible(true);
		f.set(screen, value);
	}

	private void noErrors() {
		assertEquals(List.of(), left, "the screen hit an error: " + log.lines());
	}

	@SuppressWarnings("unchecked")
	private Map<String, Button> buttons() throws ReflectiveOperationException {
		Field f = TapSyncScreen.class.getDeclaredField("buttons");
		f.setAccessible(true);
		return (Map<String, Button>) f.get(screen);
	}

	private void playTo(long ms) {
		while (position < ms) {
			long step = Math.min(50, ms - position);
			position += step;
			clock += step * MS;
			screen.tick();
		}
	}

	private void key(int key) {
		screen.keyPressed(new KeyEvent(key, 0, 0));
		screen.keyReleased(new KeyEvent(key, 0, 0));
		noErrors();
	}

	private void click(double x, double y) {
		//? if >=1.21.9 {
		screen.mouseClicked(new MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(ClickRescue.left(), 0)), false);
		//?} else {
		/*screen.mouseClicked(new MouseButtonEvent(x, y, 0), false);
		*///?}
		noErrors();
	}

	/** Enter on a button, without the click sound that needs a running game. */
	private void press(String tag) throws ReflectiveOperationException {
		Button b = buttons().get(tag);
		//? if >=1.21.9 {
		b.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
		//?} else {
		/*b.onPress();
		*///?}
		noErrors();
	}

	private long stamp() {
		return lyrics.lines().stream().filter(l -> l.text().equals(session.line())).findFirst().orElseThrow().timeMs();
	}

	/** Runs the song on to where the shown line is sung, 1.2 s before its stamp, and does {@code tap}. */
	private void onTheLine(Runnable tap) {
		playTo(stamp() - 1_200);
		tap.run();
	}

	private void finish() {
		for (int i = 0; i < 3; i++) {
			onTheLine(() -> key(InputConstants.KEY_SPACE));
		}
		assertEquals(Page.DONE, session.page());
	}

	@Test
	void spaceEnterLettersAndClicksAllTap() {
		onTheLine(() -> key(InputConstants.KEY_SPACE));
		assertEquals(1, session.agreed());
		onTheLine(() -> click(213, 100));
		assertEquals(2, session.agreed());
		onTheLine(() -> key(InputConstants.KEY_RETURN));
		assertEquals(Page.DONE, session.page());
		assertEquals(1_200, cfg.songOffset(SONG));
	}

	@Test
	void aLetterTapsAndAKeyThatTypesNothingDoesNot() {
		playTo(stamp() - 1_200);
		key(InputConstants.KEY_F2);
		key(InputConstants.KEY_LSHIFT);
		assertEquals(0, session.agreed(), "a screenshot is no tap");
		key(InputConstants.KEY_J);
		assertEquals(1, session.agreed());
	}

	@Test
	void aHeldSpaceIsOneTap() {
		playTo(stamp() - 1_200);
		for (int i = 0; i < 30; i++) {
			screen.keyPressed(new KeyEvent(InputConstants.KEY_SPACE, 0, 0));
			playTo(position + 50);
		}
		noErrors();
		assertEquals(1, session.agreed());
		assertEquals("", session.note(), "no complaint about more taps");
	}

	@Test
	void theArrowsAndAControllersPadShowTheNextLine() {
		String first = session.line();
		key(InputConstants.KEY_RIGHT);
		String second = session.line();
		assertNotEquals(first, second);
		assertNotNull(screen.nextFocusPath(new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN)), "Controlify counts it as one move");
		noErrors();
		assertNotEquals(second, session.line());
		assertEquals(0, session.agreed());
		assertNull(screen.getFocused(), "no button takes the taps");
	}

	@Test
	void skippingALineIsNoTapAndTheNextSpaceStillTaps() throws Exception {
		String first = session.line();
		assertEquals("Skip this line", buttons().get("left").getMessage().getString());
		press("left");
		assertNotEquals(first, session.line());
		assertEquals(0, session.agreed());
		assertNull(screen.getFocused());
		onTheLine(() -> key(InputConstants.KEY_SPACE));
		assertEquals(1, session.agreed());
	}

	@Test
	void theKeyboardIsOnDoneAfterwardsAndUndoIsOneStepAway() throws Exception {
		finish();
		assertSame(buttons().get("right"), screen.getFocused(), "Done has the keyboard");
		assertEquals("Undo", buttons().get("left").getMessage().getString());
		press("left");
		assertEquals(Page.UNDONE, session.page());
		assertEquals(0, cfg.songOffset(SONG));
		assertEquals("Try again", buttons().get("left").getMessage().getString(), "there is no second Undo");
	}

	@Test
	void oneMoreTapRightAfterTheLastDoesNotPressDone() throws Exception {
		finish();
		key(InputConstants.KEY_SPACE);
		Button undo = buttons().get("left");
		click(undo.getX() + 5, undo.getY() + 5);
		assertEquals(Page.DONE, session.page());
		assertEquals(1_200, cfg.songOffset(SONG));
	}

	@Test
	void aResizeKeepsTheKeyboardOnItsButton() throws Exception {
		finish();
		screen.setFocused(buttons().get("left"));
		set(Screen.class, "width", 320);
		screen.rebuildWidgets();
		noErrors();
		assertSame(buttons().get("left"), screen.getFocused());
		for (Button b : buttons().values()) {
			assertTrue(b.getX() >= 0 && b.getX() + b.getWidth() <= 320, "inside the window");
		}
	}

	private String narrate(ScreenNarrationCollector narration) {
		//? if >=26.3 {
		/*narration.update(screen::updateNarrationState, net.minecraft.client.gui.narration.NarrationTrigger.KEYBOARD);
		*///?} else {
		narration.update(screen::updateNarrationState);
		//?}
		noErrors();
		return narration.collectNarrationText(false);
	}

	@Test
	void theNarratorSaysWhatToDoThenOnlyEachNewLineAndHowItWent() {
		ScreenNarrationCollector narration = new ScreenNarrationCollector();
		String opened = narrate(narration);
		assertTrue(opened.contains("Tap to sync") && opened.contains("Paper Moon") && opened.contains("Tap when you hear this line")
				&& opened.contains("Press Space") && opened.contains("made-up line 0"), opened);
		assertEquals("", narrate(narration), "nothing new, nothing said");
		onTheLine(() -> key(InputConstants.KEY_SPACE));
		String next = narrate(narration);
		assertTrue(next.contains("1 of 3") && next.contains(session.line()), next);
		assertFalse(next.contains("Press Space") || next.contains("Paper Moon"), "said again: " + next);
		onTheLine(() -> key(InputConstants.KEY_SPACE));
		onTheLine(() -> key(InputConstants.KEY_SPACE));
		String done = narrate(narration);
		assertTrue(done.contains("In time now") && done.contains("+1.20 seconds") && done.contains("Done"), done);
	}
}
