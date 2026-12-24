package dev.beli.skylyrics.gui;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.media.MediaTracker;

/**
 * The settings screen with no game running, for tests that hand it keys and clicks the way the game does. It is made
 * without its constructor (which needs the game, as in {@link ScreenErrorsTest}) and given what its keys and clicks use:
 * the rows of its first tab, a 427x240 window (1280x720 at GUI scale 3), a font with every letter 6 px wide, a mod with
 * no keys bound and a game whose mouse is nowhere. Its errors are written down instead of taking it back to a screen.
 */
final class SettingsScreenHarness implements AutoCloseable {
	static final int WIDTH = 427;
	static final int HEIGHT = 240;

	final SkyLyricsScreen screen;
	/** The Lyrics switch at the bottom of the sidebar. */
	final boolean[] lyricsOn = {true};
	private final LogCapture log = new LogCapture();
	private final SkyLyricsClient mod;
	/** Nothing plays on it (the preview's words and Reset all ask it). */
	private final MediaTracker idle = new MediaTracker(new dev.beli.skylyrics.media.MediaSource() {
		@Override
		public dev.beli.skylyrics.media.Snapshot poll() {
			return dev.beli.skylyrics.media.Snapshot.NOTHING;
		}

		@Override
		public void playPause() {
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public String displayName() {
			return "Nothing";
		}
	}, () -> false);

	SettingsScreenHarness(Controls.Card... cards) throws Exception {
		screen = make(SkyLyricsScreen.class);
		mod = make(SkyLyricsClient.class);
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Field blocked = SkyLyricsConfig.class.getDeclaredField("saveBlocked");
		blocked.setAccessible(true);
		blocked.setBoolean(cfg, true);
		List<List<Controls.Card>> tabs = new ArrayList<>();
		tabs.add(List.of(cards));
		for (int i = 0; i < 5; i++) {
			tabs.add(List.of());
		}
		set("fault", new ScreenFault("the settings", () -> { }));
		set("mod", mod);
		tracker(idle);
		set("cfg", cfg);
		set("tabs", tabs);
		set("masterToggle", new Controls.Toggle("Lyrics", null, () -> lyricsOn[0], v -> lyricsOn[0] = v));
		set("scroll", new float[6]);
		set("scrollTarget", new float[6]);
		set("tabFocus", new Controls.Row[6]);
		set("query", "");
		set("searchSaid", "");
		setIfThere("refused", "");
		setIfThere("refusal", new MessageNarration());
		set("rescue", new ClickRescue());
		set("heldKey", new HeldKey());
		set("picks", new PickInView());
		set("openAnim", 1f);
		set("tabAnim", 1f);
		set("indicatorY", Float.NaN);
		set("mouseFromX", Double.NaN);
		set("shownAtNs", Long.MIN_VALUE / 2);
		setIfThere("previewClickedAt", Long.MIN_VALUE / 2);
		game = game();
		setOnScreen("minecraft", game);
		// The lists a screen keeps its widgets in, which its field initialisers would have made
		for (Field f : Screen.class.getDeclaredFields()) {
			if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == List.class) {
				f.setAccessible(true);
				if (f.get(screen) == null) {
					f.set(screen, new ArrayList<>());
				}
			}
		}
		// The screen's name, which its constructor would have set; the game's narration starts with it
		setOnScreen("title", net.minecraft.network.chat.Component.literal("Beli's SkyLyrics"));
		setOnScreen("font", new ControlsTest.SixPixelFont());
		setOnScreen("width", WIDTH);
		setOnScreen("height", HEIGHT);
		call("layout");
		// The game measures the Lyrics switch with its own font as it is drawn; there is no game here to ask
		Controls.Row lyrics = get("masterToggle");
		lyrics.prepare(new ControlsTest.SixPixelFont());
		// Where the header and the footer put their buttons as they are drawn
		int px = get("px");
		int py = get("py");
		int pw = get("pw");
		int previewW = 6 * "Preview".length() + 16;
		set("previewX", px + pw - 12 - previewW);
		set("previewW", previewW);
		set("resetW", SkyLyricsScreen.footerButtons(pw, 6 * "Reset all".length(), Controls.buttonW(6 * "Done".length(), 56))[1]);
		assertPlaced(py);
	}

	private static void assertPlaced(int py) {
		if (py <= 0) {
			throw new AssertionError("the panel wasn't laid out");
		}
	}

	/** Puts these cards on the first tab instead, laid out at once. */
	void rows(Controls.Card... cards) throws Exception {
		List<List<Controls.Card>> tabs = get("tabs");
		tabs.set(0, List.of(cards));
		call("layout");
	}

	/** The window this big (in GUI units) instead, laid out again. */
	void size(int width, int height) throws Exception {
		setOnScreen("width", width);
		setOnScreen("height", height);
		call("layout");
	}

	/** Gives the mod a music tracker, for the Now playing row. */
	/** A lyrics service that finds nothing, for the Music tab's rows that ask it. */
	void withLyricsService() throws Exception {
		Field f = SkyLyricsClient.class.getDeclaredField("lyrics");
		f.setAccessible(true);
		service = new dev.beli.skylyrics.lyrics.LyricsService(t -> dev.beli.skylyrics.lyrics.LrclibClient.Result.NOT_FOUND,
				java.nio.file.Files.createTempDirectory("skylyrics-reach"));
		f.set(mod, service);
	}

	private dev.beli.skylyrics.lyrics.LyricsService service;

	void tracker(MediaTracker tracker) throws Exception {
		Field f = SkyLyricsClient.class.getDeclaredField("tracker");
		f.setAccessible(true);
		f.set(mod, tracker);
	}

	/**
	 * The game the screen talks to, made without its constructor: it has just a mouse (that reads as nowhere) and a window,
	 * and setting a screen only writes it down, so Done and Esc are seen closing the settings.
	 */
	static final class Game extends Minecraft {
		final List<String> screensSet = new java.util.concurrent.CopyOnWriteArrayList<>();

		private Game() {
			super(null);
		}

		//? if <26.2 {
		@Override
		public void setScreen(Screen screen) {
			screensSet.add(String.valueOf(screen));
		}
		//?}
	}

	private Game game;

	private static Game game() throws Exception {
		Game game = make(Game.class);
		Field set = Game.class.getDeclaredField("screensSet");
		set.setAccessible(true);
		set.set(game, new java.util.concurrent.CopyOnWriteArrayList<String>());
		Class<?> windowType = Minecraft.class.getMethod("getWindow").getReturnType();
		for (Field f : Minecraft.class.getDeclaredFields()) {
			if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			if (f.getType() == MouseHandler.class) {
				f.setAccessible(true);
				f.set(game, make(MouseHandler.class));
			} else if (f.getType() == windowType) {
				f.setAccessible(true);
				f.set(game, make(windowType));
			}
		}
		return game;
	}

	static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}

	// ---- What the game hands the screen --------------------------------------------------------------------------

	/** A press of {@code key}, as the game hands it on: the first press, and each repeat while it is held. */
	void key(int key) {
		key(key, 0);
	}

	void key(int key, int modifiers) {
		screen.keyPressed(new KeyEvent(key, 0, modifiers));
	}

	/** {@code key} pressed, then held for {@code repeats} of the computer's repeats. */
	void hold(int key, int repeats) {
		key(key);
		for (int i = 0; i < repeats; i++) {
			key(key);
		}
	}

	void release(int key) {
		screen.keyReleased(new KeyEvent(key, 0, 0));
	}

	/** A left click (press and release) at x, y. */
	void click(double x, double y) {
		screen.mouseClicked(event(x, y), false);
		screen.mouseReleased(event(x, y));
	}

	private static MouseButtonEvent event(double x, double y) {
		//? if >=1.21.9 {
		return new MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(ClickRescue.left(), 0));
		//?} else {
		/*return new MouseButtonEvent(x, y, 0);
		*///?}
	}

	static final int TAB = InputConstants.KEY_TAB;
	static final int ENTER = InputConstants.KEY_RETURN;
	static final int SPACE = InputConstants.KEY_SPACE;
	static final int ESC = InputConstants.KEY_ESCAPE;
	static final int LEFT = InputConstants.KEY_LEFT;
	static final int RIGHT = InputConstants.KEY_RIGHT;
	static final int DOWN = InputConstants.KEY_DOWN;
	static final int CTRL = InputConstants.MOD_CONTROL;
	/** The Shift bit of the key events: SDL's from 26.3 on, GLFW's before (1.21.4 to 1.21.8 have no MOD_SHIFT to read it from). */
	//? if >=26.3 {
	/*static final int SHIFT = InputConstants.MOD_SHIFT;
	*///?} else {
	static final int SHIFT = org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
	//?}

	// ---- What the screen did -------------------------------------------------------------------------------------

	/** The screen's errors so far (closing it reaches for the game, which isn't there, so it counts as one: "closing"). */
	List<String> errors() {
		return log.lines().stream().filter(l -> l.startsWith("ERROR") || l.startsWith("WARN Another error")).toList();
	}

	/** Whether something closed the settings (Done, Esc): onClose() asked the game for another screen. */
	boolean closed() {
		// From 26.2 on the screen is set through the game's gui, which this game hasn't got: that error is the closing
		return !game.screensSet.isEmpty() || errors().stream().anyMatch(l -> l.contains("(closing)"));
	}

	/** What the keyboard is on: a row, the name of a button outside the list ("RESET"), or null. */
	Object focus() throws Exception {
		Object focus = get("focus");
		return focus instanceof Enum<?> e ? e.name() : focus;
	}

	/** Where a button outside the list is: "PREVIEW", "RESET" or "DONE"; {x, y, width, height}. */
	int[] button(String name) throws Exception {
		Class<?> chrome = Class.forName(SkyLyricsScreen.class.getName() + "$Chrome");
		Object which = chrome.getMethod("valueOf", String.class).invoke(null, name);
		Method m = SkyLyricsScreen.class.getDeclaredMethod("chromeRect", chrome);
		m.setAccessible(true);
		return (int[]) m.invoke(screen, which);
	}

	/** What the Narrator would say for the keyboard now. */
	String narration() throws Exception {
		return call("focusNarration");
	}

	@SuppressWarnings("unchecked")
	<T> T get(String field) throws Exception {
		Field f = SkyLyricsScreen.class.getDeclaredField(field);
		f.setAccessible(true);
		return (T) f.get(screen);
	}

	void set(String field, Object value) throws Exception {
		Field f = SkyLyricsScreen.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(screen, value);
	}

	void setIfThere(String field, Object value) throws Exception {
		try {
			set(field, value);
		} catch (NoSuchFieldException e) {
			// the code before this field
		}
	}

	private void setOnScreen(String field, Object value) throws Exception {
		Field f = Screen.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(screen, value);
	}

	@SuppressWarnings("unchecked")
	<T> T call(String method) throws Exception {
		Method m = SkyLyricsScreen.class.getDeclaredMethod(method);
		m.setAccessible(true);
		try {
			return (T) m.invoke(screen);
		} catch (InvocationTargetException e) {
			throw new AssertionError(method + " threw", e.getCause());
		}
	}

	@Override
	public void close() {
		idle.shutdown();
		if (service != null) {
			service.shutdown();
		}
		log.close();
	}
}
