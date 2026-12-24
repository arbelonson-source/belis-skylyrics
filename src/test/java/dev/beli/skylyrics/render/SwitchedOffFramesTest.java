package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.renderer.GameRenderer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrclibClient;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;

/**
 * With Lyrics (or the bar, the night sky, the title screen's lyrics) switched off and faded out, a frame does next to
 * nothing: the bar measures no line and asks the window nothing, the sky looks at neither the camera nor the world, and the
 * title screen neither walks its buttons nor counts the frame rate. What a later fade-in needs keeps up all the same (the
 * frame time, the loading screen, the song, the colour), so switching on again after a long while off starts as if it had
 * never been off: one frame's step, from nothing.
 *
 * <p>The game here is made without its constructor: only what the test puts in it is there, so an off frame that reached
 * for anything else would fail. Such a failure is kept and reported after the test's own checks, so a frame that does
 * work it shouldn't is caught by what it counted or changed, not only by what the bare game lacks.
 */
class SwitchedOffFramesTest {
	private static final long TEN_SECONDS = 10_000_000_000L;
	private static final long ONE_SECOND = 1_000_000_000L;
	/** One frame at 60 frames a second. */
	private static final long FRAME = 16_666_667L;

	/** The game, with a window that counts how often it is asked for. */
	static final class Game extends Minecraft {
		int windowAsks;
		Window window;

		private Game() {
			super(null);
		}

		@Override
		public Window getWindow() {
			windowAsks++;
			return window;
		}
	}

	/**
	 * The options, counting how often the frame rate's first question (VSync) is asked. The glyph options the font check
	 * reads every frame are off.
	 */
	static final class CountingOptions extends Options {
		int vsyncAsks;
		OptionInstance<Boolean> no;

		private CountingOptions() {
			super((Minecraft) null, (java.io.File) null);
		}

		@Override
		public OptionInstance<Boolean> enableVsync() {
			vsyncAsks++;
			return null;
		}

		@Override
		public OptionInstance<Boolean> forceUnicodeFont() {
			return no;
		}

		@Override
		public OptionInstance<Boolean> japaneseGlyphVariants() {
			return no;
		}
	}

	/** Every letter 7 wide: a font switch, for a game whose font was {@link RendererRig#FONT}. */
	static final class SevenFont extends Font {
		SevenFont() {
			//? if >=1.21.9 {
			super(null);
			//?} else {
			/*super(id -> null, false);
			*///?}
		}

		final StringSplitter seven = new StringSplitter((cp, style) -> 7);

		@Override
		public StringSplitter getSplitter() {
			return seven;
		}
	}

	@TempDir
	Path cache;

	private Game game;
	private CountingOptions options;
	/** The first frame that failed, reported once the test's own checks have run. */
	private Throwable crash;
	private Object gameBefore;
	private Field instance;
	private SkyLyricsConfig cfg;
	private MediaTracker tracker;
	private LyricsService service;

	@BeforeEach
	void aGameWithNothingInIt() throws Exception {
		game = make(Game.class);
		game.window = make(Window.class);
		// The loading screen is read through the GUI on 26.2 and later; there is none up
		set(Minecraft.class, game, "gui", make(Gui.class));
		set(Minecraft.class, game, "font", RendererRig.FONT);
		options = make(CountingOptions.class);
		options.no = make(OptionInstance.class);
		set(OptionInstance.class, options.no, "value", false);
		set(Minecraft.class, game, "options", options);
		instance = Minecraft.class.getDeclaredField("instance");
		instance.setAccessible(true);
		gameBefore = instance.get(null);
		instance.set(null, game);
		cfg = new SkyLyricsConfig();
		Field config = SkyLyricsConfig.class.getDeclaredField("instance");
		config.setAccessible(true);
		config.set(null, cfg);
		tracker = new MediaTracker(new MediaSource() {
			@Override
			public Snapshot poll() {
				return Snapshot.NOTHING;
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
		service = new LyricsService(track -> LrclibClient.Result.NOT_FOUND, cache);
	}

	@AfterEach
	void putTheGameBack() throws Exception {
		instance.set(null, gameBefore);
		RendererRig.forgetConfig();
		service.shutdown();
		if (crash != null) {
			throw new AssertionError("a frame reached for something the test's game doesn't have", crash);
		}
	}

	// ---- The bar --------------------------------------------------------------------------------------------------

	@Test
	void anOffBarAsksTheWindowNothing() throws Exception {
		NowPlayingHud bar = new NowPlayingHud(tracker, service, null);
		cfg.enabled = false;
		for (int i = 0; i < 120; i++) {
			barFrame(bar);
		}
		assertEquals(0, game.windowAsks, "120 frames with Lyrics off: no line laid out, nothing asked of the window");

		cfg.enabled = true;
		cfg.nowPlayingHud = false;
		for (int i = 0; i < 120; i++) {
			barFrame(bar);
		}
		assertEquals(0, game.windowAsks, "the same with only the bar off");
	}

	@Test
	void theBarComesBackAfterTenSecondsOffAsIfItHadNeverGone() throws Exception {
		NowPlayingHud bar = new NowPlayingHud(tracker, service, null);
		// The bar was fading out when Lyrics went off: almost gone, with what it showed still kept
		cfg.enabled = false;
		field(bar, "alpha").set(bar, 0.005f);
		field(bar, "width").set(bar, 180f);
		field(bar, "top").set(bar, 4f);
		// ... ten seconds ago
		field(bar, "lastFrame").set(bar, System.nanoTime() - TEN_SECONDS);
		long before = System.nanoTime();
		barFrame(bar);
		for (int i = 0; i < 30; i++) {
			barFrame(bar);
		}
		assertTrue((long) field(bar, "lastFrame").get(bar) >= before,
				"the frame time keeps up while off: switched on, the first frame steps by one frame, not ten seconds");
		// What a bar that faded out on its own holds: switched on again it fades in from nothing, at its new width and height
		assertEquals(0f, (float) field(bar, "alpha").get(bar), "faded all the way out");
		assertEquals(-1f, (float) field(bar, "width").get(bar));
		assertEquals(-1f, (float) field(bar, "top").get(bar));
		assertNull(field(bar, "content").get(bar), "no stale line");
		assertNull(field(bar, "old").get(bar));
		assertNull(NowPlayingHud.class.getDeclaredMethod("bottomBox").invoke(null), "nothing left for the record card to dodge");
	}

	@Test
	void aShowingBarSwitchedOffFadesOutInsteadOfVanishing() {
		// What the bar's frames do once Lyrics goes off while it shows: not off until faded, fading a third of a second
		cfg.enabled = false;
		assertEquals(20, barFramesToFadeOut(1), "Lyrics off: 20 frames at 60 a second, not 1");
		cfg.enabled = true;
		cfg.nowPlayingHud = false;
		assertEquals(20, barFramesToFadeOut(1), "only the bar off: the same");
		assertTrue(barFramesToFadeOut(0.5f) > 1, "a bar half faded in fades the rest of the way too");
		cfg.nowPlayingHud = true;
		assertFalse(NowPlayingHud.off(cfg, 0), "switched on, a bar that hasn't faded in yet isn't off");
	}

	/** How many frames a bar at {@code alpha} takes before an off frame may drop it, at 60 frames a second. */
	private int barFramesToFadeOut(float alpha) {
		int frames = 0;
		while (!NowPlayingHud.off(cfg, alpha)) {
			alpha = TopBarLayout.fade(alpha, false, FRAME, FRAME);
			assertTrue(++frames < 1000, "the bar never goes off");
		}
		return frames;
	}

	@Test
	void anOffBarStillNoticesAFontSwitchForTheWorldWords() throws Exception {
		// With the bar and the Record card off, the bar's frame is the only one that checks the fonts (the World words
		// don't): a font switch must still drop the remembered widths, or the World words keep the old font's widths
		NowPlayingHud bar = new NowPlayingHud(tracker, service, null);
		cfg.nowPlayingHud = false;
		cfg.recordCard = false;
		LyricsFont.resetProbeGate();
		barFrame(bar);
		long before = LyricsFont.reloadCount();
		set(Minecraft.class, game, "font", new SevenFont());
		LyricsFont.resetProbeGate(); // the next probe is due (a quarter second later)
		barFrame(bar);
		assertTrue(LyricsFont.reloadCount() > before, "a font switch while the bar is off drops the remembered widths");
	}

	@Test
	void anOffBarStillNoticesAResourceReload() throws Exception {
		NowPlayingHud bar = new NowPlayingHud(tracker, service, null);
		cfg.enabled = false;
		barFrame(bar);
		long before = LyricsFont.reloadCount();
		loadingScreen(make(LoadingOverlay.class));
		barFrame(bar);
		assertTrue(LyricsFont.reloadCount() > before, "the loading screen seen while the bar is off drops the remembered widths");
	}

	private void barFrame(NowPlayingHud bar) throws Exception {
		Method draw = NowPlayingHud.class.getDeclaredMethod("draw", GuiGraphics.class, DeltaTracker.class);
		draw.setAccessible(true);
		call(draw, bar, null, null);
	}

	// ---- The sky --------------------------------------------------------------------------------------------------

	@Test
	void anOffSkyLooksAtNeitherTheCameraNorTheWorld() throws Exception {
		SkyEffects sky = new SkyEffects(new LyricsRenderer(tracker, service, null), service, null, tracker);
		// No camera and no world at all: an off frame that looked for either would fail
		set(Minecraft.class, game, "gameRenderer", null);
		cfg.enabled = false;
		for (int i = 0; i < 120; i++) {
			skyFrame(sky);
		}
		cfg.enabled = true;
		cfg.sky = SkyLyricsConfig.SkyEffect.OFF;
		cfg.constellations = false;
		cfg.shootingStars = false;
		cfg.twinkle = false;
		for (int i = 0; i < 120; i++) {
			skyFrame(sky);
		}
		assertEquals(0f, (float) field(sky, "presence").get(sky), "still faded out");
	}

	@Test
	void theSkyComesBackAfterTenSecondsOffAsASkyThatWasNeverOff() throws Exception {
		set(Minecraft.class, game, "gameRenderer", make(GameRenderer.class));
		LyricsRenderer lyrics = new LyricsRenderer(tracker, service, null);
		SkyEffects off = new SkyEffects(lyrics, service, null, tracker);
		SkyEffects never = new SkyEffects(lyrics, service, null, tracker);
		cfg.sky = SkyLyricsConfig.SkyEffect.NEBULA;
		skyFrame(off);
		skyFrame(never);
		// One goes off with its sky out of sight (no world here, so neither shows), and stays off ten seconds
		cfg.enabled = false;
		skyFrame(off);
		field(off, "last").set(off, System.nanoTime() - TEN_SECONDS);
		field(never, "last").set(never, System.nanoTime() - TEN_SECONDS);
		cfg.enabled = true;
		skyFrame(never); // the other keeps drawing frames all along
		cfg.enabled = false;
		long before = System.nanoTime();
		for (int i = 0; i < 30; i++) {
			skyFrame(off);
		}
		assertTrue((long) field(off, "last").get(off) >= before, "the frame time keeps up while off: no ten-second step when it comes back");
		// Back on, with another night sky picked while it was off
		cfg.enabled = true;
		cfg.sky = SkyLyricsConfig.SkyEffect.AURORA;
		skyFrame(off);
		skyFrame(never);
		sameState(SkyEffects.class, off, never, "last");
		assertSame(SkyLyricsConfig.SkyEffect.AURORA, field(off, "effect").get(off), "the sky picked while off is the one that shows");
	}

	@Test
	void aShowingSkySwitchedOffFadesOutInsteadOfVanishing() {
		// What the sky's frames do once its last setting (or Lyrics) goes off while it shows: not off until faded
		int frames = 0;
		float presence = 1;
		while (!SkyEffects.off(false, presence)) {
			presence = SkyEffects.step(presence, false, FRAME / 1e9f);
			assertTrue(++frames < 1000, "the sky never goes off");
		}
		assertEquals(90, frames, 1, "its fade time, a second and a half: 90 frames at 60 a second, not 1");
		assertFalse(SkyEffects.off(false, 0.01f), "a sky with a trace left isn't off");
		assertFalse(SkyEffects.off(true, 0), "switched on, a sky that hasn't faded in yet isn't off");
	}

	private void skyFrame(SkyEffects sky) throws Exception {
		Method draw = null;
		for (Method m : SkyEffects.class.getDeclaredMethods()) {
			if (m.getName().equals("draw") && m.getParameterCount() == 1) {
				draw = m;
			}
		}
		draw.setAccessible(true);
		call(draw, sky, (Object) null);
	}

	// ---- The title screen -----------------------------------------------------------------------------------------

	@Test
	void offTitleScreenLyricsWalkNoButtonsAndCountNoFrameRate() throws Exception {
		LyricsRenderer lyrics = new LyricsRenderer(tracker, service, null);
		int[] asks = {0};
		Supplier<LyricsRenderer.MenuSpace> space = () -> {
			asks[0]++;
			return new LyricsRenderer.MenuSpace(140, 228, 400);
		};
		service.swapLyricsForTest(RendererRig.song(1, 8));
		cfg.titleScreenLyrics = false;
		for (int i = 0; i < 120; i++) {
			menuFrame(lyrics, space);
		}
		assertEquals(0, asks[0], "120 frames with the title screen's lyrics off: the buttons are never walked");
		cfg.titleScreenLyrics = true;
		cfg.enabled = false;
		for (int i = 0; i < 120; i++) {
			menuFrame(lyrics, space);
		}
		assertEquals(0, asks[0], "nor with Lyrics off");
		assertEquals(0, options.vsyncAsks, "the frame rate isn't counted: its first question (VSync) is never asked");
		FrameBudget budget = (FrameBudget) field(lyrics, "budget").get(lyrics);
		assertEquals(0f, budget.fps(), "no frame rate counted for lyrics that aren't drawn");
		assertEquals(8, ((dev.beli.skylyrics.lyrics.Lyrics) field(lyrics, "shown").get(lyrics)).lines().size(), "the song is kept up with");
	}

	@Test
	void titleScreenLyricsComeBackAfterTenSecondsOffAsIfNeverOff() throws Exception {
		LyricsRenderer lyrics = new LyricsRenderer(tracker, service, null);
		Supplier<LyricsRenderer.MenuSpace> space = () -> new LyricsRenderer.MenuSpace(140, 228, 400);
		cfg.titleScreenLyrics = false;
		cfg.color = 0x2040FF;
		menuFrame(lyrics, space);
		int first = lyrics.color();
		assertEquals(0x2040FF, first, "the colour as set");
		// Ten seconds on the title screen with its lyrics off, and the colour changed meanwhile
		field(lyrics, "lastFrame").set(lyrics, System.nanoTime() - TEN_SECONDS);
		field(lyrics, "menuFrameAt").set(lyrics, System.nanoTime() - TEN_SECONDS);
		cfg.color = 0xFF4020;
		long before = System.nanoTime();
		menuFrame(lyrics, space);
		for (int i = 0; i < 30; i++) {
			field(lyrics, "lastFrame").set(lyrics, (long) field(lyrics, "lastFrame").get(lyrics) - ONE_SECOND / 10);
			menuFrame(lyrics, space);
		}
		assertNotEquals(first, lyrics.color(), "the colour keeps moving toward the new one while off, as it did");
		assertTrue((long) field(lyrics, "lastFrame").get(lyrics) >= before, "the frame time keeps up while off");
		assertTrue((long) field(lyrics, "menuFrameAt").get(lyrics) >= before,
				"and the title screen's own: switched on, the lines fade in from nothing at one frame's step, as a visit's lines do");
		assertEquals(0f, (float) field(lyrics, "visibility").get(lyrics));
	}

	@Test
	void showingTitleScreenLinesSwitchedOffFadeOutInsteadOfVanishing() {
		cfg.titleScreenLyrics = false;
		int frames = 0;
		float visibility = 1;
		while (!LyricsRenderer.menuOff(cfg, visibility)) {
			visibility = LyricsRenderer.menuFade(visibility, false, FRAME / 1e9f, FRAME);
			assertTrue(++frames < 1000, "the lines never go off");
		}
		assertEquals(20, frames, 1, "a third of a second: 20 frames at 60 a second, not 1");
		cfg.titleScreenLyrics = true;
		assertFalse(LyricsRenderer.menuOff(cfg, 0), "switched on, lines that haven't faded in yet aren't off");
	}

	@Test
	void offTitleScreenLyricsStillNoticeAResourceReload() throws Exception {
		LyricsRenderer lyrics = new LyricsRenderer(tracker, service, null);
		Supplier<LyricsRenderer.MenuSpace> space = () -> new LyricsRenderer.MenuSpace(140, 228, 400);
		cfg.titleScreenLyrics = false;
		menuFrame(lyrics, space);
		long before = LyricsFont.reloadCount();
		loadingScreen(make(LoadingOverlay.class));
		menuFrame(lyrics, space);
		assertTrue(LyricsFont.reloadCount() > before,
				"the loading screen seen with the title screen's lyrics off drops the remembered widths");
	}

	@Test
	void offTitleScreenLyricsShowNoFrameRateFromTheLastWorld() throws Exception {
		// Settings' "Right now" line, opened from the title screen, reads this count: a world played at 30 frames a
		// second, with the effects gone light, then the title screen with its lyrics off
		LyricsRenderer lyrics = new LyricsRenderer(tracker, service, null);
		Supplier<LyricsRenderer.MenuSpace> space = () -> new LyricsRenderer.MenuSpace(140, 228, 400);
		cfg.effects = SkyLyricsConfig.Effects.AUTO;
		FrameBudget budget = (FrameBudget) field(lyrics, "budget").get(lyrics);
		for (int i = 0; i < 300; i++) {
			budget.update(1 / 30f, 60);
		}
		field(lyrics, "light").set(lyrics, true);
		assertEquals(30, Math.round(lyrics.fps()), "the world's count");
		cfg.titleScreenLyrics = false;
		menuFrame(lyrics, space);
		assertEquals(0f, lyrics.fps(), "no number from the last world on the title screen");
		assertFalse(lyrics.lightEffects(), "nor its light effects: the next world counts afresh");
		cfg.effects = SkyLyricsConfig.Effects.LIGHT;
		menuFrame(lyrics, space);
		assertTrue(lyrics.lightEffects(), "Light stays light");
	}

	private void menuFrame(LyricsRenderer lyrics, Supplier<LyricsRenderer.MenuSpace> space) throws Exception {
		Method draw = LyricsRenderer.class.getDeclaredMethod("drawMenu", GuiGraphics.class, Supplier.class);
		draw.setAccessible(true);
		call(draw, lyrics, null, space);
	}

	// ---- Helpers --------------------------------------------------------------------------------------------------

	/** Every number, switch and choice the two hold is the same, but for the fields named. */
	private static <T> void sameState(Class<T> type, T a, T b, String... skip) throws Exception {
		java.util.Set<String> skipped = java.util.Set.of(skip);
		for (Field f : type.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers()) || skipped.contains(f.getName())) {
				continue;
			}
			Class<?> t = f.getType();
			if (!t.isPrimitive() && !t.isEnum()) {
				continue;
			}
			f.setAccessible(true);
			assertEquals(f.get(b), f.get(a), f.getName() + " as in a run that never went off");
		}
	}

	/** Draws one frame; a frame that fails is kept for {@link #putTheGameBack}, so the test's own checks run first. */
	private void call(Method m, Object on, Object... args) throws Exception {
		try {
			m.invoke(on, args);
		} catch (InvocationTargetException e) {
			if (crash == null) {
				crash = e.getCause();
			}
		}
	}

	private static Field field(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	/** Puts up {@code overlay} as the game's loading screen. */
	private void loadingScreen(Overlay overlay) throws Exception {
		//? if >=26.2 {
		/*set(Gui.class, game.gui, "overlay", overlay);
		*///?} else {
		set(Minecraft.class, game, "overlay", overlay);
		//?}
	}

	private static void set(Class<?> type, Object o, String name, Object value) throws Exception {
		Field f = type.getDeclaredField(name);
		f.setAccessible(true);
		f.set(o, value);
	}

	static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}
}
