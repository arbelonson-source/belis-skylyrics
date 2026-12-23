package dev.beli.skylyrics.render;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Camera;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrclibClient;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;

/**
 * The lyrics renderer with no window, driven the way the game drives it: a song handed over through {@code takeLyrics}
 * (which is what drops the last song's caches), then a Draw built and drawn each frame, the lines through
 * {@code drawContent} and the Arc layout through {@code arcShots} and {@code arcLine}. Every letter is 6 wide and
 * nothing is drawn anywhere. Used by the tests that look at what the renderer keeps.
 */
final class RendererRig implements AutoCloseable {
	/** Every letter 6 wide. */
	static final class SixFont extends Font {
		SixFont() {
			//? if >=1.21.9 {
			super(null);
			//?} else {
			/*super(id -> null, false);
			*///?}
		}

		final StringSplitter six = new StringSplitter((cp, style) -> 6);

		@Override
		public StringSplitter getSplitter() {
			return six;
		}
	}

	private static final class Nowhere implements LyricsRenderer.Canvas {
		@Override
		public void push(float x, float y, float scale, float angle) {
		}

		@Override
		public void pop() {
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
		}
	}

	static final Font FONT = new SixFont();
	private static final Nowhere SCREEN = new Nowhere();
	private static final Camera CAMERA = new Camera();
	private static final long NOW = 50_000_000_000L;
	private static final long FRAME_NS = 16_000_000L;

	final LyricsRenderer lyrics;
	final LyricsService service;
	final SkyLyricsConfig cfg;
	private final Constructor<?> draw;
	private final Method content, shots, arcLine;
	long now = NOW;
	/** The colour the lyrics are drawn in; change it between frames to drive the colour styles. */
	int rgb = 0xFF88CC;
	/** Where the frames are drawn: nowhere, unless a test wants to look. */
	LyricsRenderer.Canvas canvas = SCREEN;

	RendererRig(SkyLyricsConfig cfg, Path cacheDir) throws Exception {
		this.cfg = cfg;
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, cfg);
		MediaTracker tracker = new MediaTracker(new MediaSource() {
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
		service = new LyricsService(track -> LrclibClient.Result.NOT_FOUND, cacheDir);
		lyrics = new LyricsRenderer(tracker, service, null);
		field("visibility").set(lyrics, 1f);
		Class<?> drawClass = Class.forName("dev.beli.skylyrics.render.LyricsRenderer$Draw");
		draw = drawClass.getDeclaredConstructor(LyricsRenderer.class, LyricsRenderer.Canvas.class, Font.class, SkyLyricsConfig.class,
				int.class, float.class, float.class);
		draw.setAccessible(true);
		content = LyricsRenderer.class.getDeclaredMethod("drawContent", drawClass, SkyLyricsConfig.class, long.class, long.class);
		content.setAccessible(true);
		shots = LyricsRenderer.class.getDeclaredMethod("arcShots", SkyLyricsConfig.class, Camera.class, long.class, long.class);
		shots.setAccessible(true);
		Class<?> shotClass = Class.forName("dev.beli.skylyrics.render.LyricsRenderer$ArcShot");
		arcLine = drawClass.getDeclaredMethod("arcLine", shotClass, long.class, long.class);
		arcLine.setAccessible(true);
	}

	static void forgetConfig() throws Exception {
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, null);
	}

	private static Field field(String name) throws Exception {
		Field f = LyricsRenderer.class.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	/** The next song, taken up as the game takes it up each frame; its caches are what the renderer then keeps. */
	void show(Lyrics song) throws Exception {
		service.swapLyricsForTest(song);
		lyrics.takeLyrics(cfg);
	}

	/** One frame of the layout at a song time, built the way a frame is: a new Draw, then the lines or the Arc lines drawn. */
	@SuppressWarnings("unchecked")
	void frame(long time) throws Exception {
		now += FRAME_NS;
		Object d = draw.newInstance(lyrics, canvas, FONT, cfg, rgb, 190f, 200f);
		if (cfg.layout == SkyLyricsConfig.Layout.ARC) {
			for (Object shot : (List<Object>) shots.invoke(lyrics, cfg, CAMERA, time, now)) {
				arcLine.invoke(d, shot, time, now);
			}
		} else {
			content.invoke(lyrics, d, cfg, time, now);
		}
	}

	/** How much daylight the lyrics are drawn in (the game eases this toward the sky's). */
	void daylight(float day) throws Exception {
		field("daylight").set(lyrics, day);
	}

	/** How much of the open sky the camera sees, 0 to 1 (the game eases this toward the sky light at the camera). */
	void skyView(float view) throws Exception {
		field("skyView").set(lyrics, view);
	}

	/** A field of the renderer, by name. */
	Object get(String name) throws Exception {
		return field(name).get(lyrics);
	}

	/** Sets a field of the renderer, by name. */
	void set(String name, Object value) throws Exception {
		field(name).set(lyrics, value);
	}

	Map<?, ?> map(String name) throws Exception {
		return (Map<?, ?>) get(name);
	}

	/** A static field of a class in the render package, by name. */
	static Object staticField(Class<?> of, String name) throws Exception {
		Field f = of.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	/** A made-up song of {@code n} lines, four seconds apart, each its own text. */
	static Lyrics song(int number, int n) {
		List<LyricLine> lines = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			lines.add(new LyricLine(1000L + i * 4000L, "Line " + i + " of song " + number + " drifts over silver water"));
		}
		return new Lyrics(lines, true, false);
	}

	/** Plays a song through: a few frames in each line, the first just as it starts; {@code after} runs after each frame. */
	void playThrough(int lines, Checked after) throws Exception {
		for (int i = 0; i < lines; i++) {
			long start = 1000L + i * 4000L;
			for (long into : new long[] {50, 400, 1800}) {
				frame(start + into);
				after.run();
			}
		}
	}

	@FunctionalInterface
	interface Checked {
		void run() throws Exception;
	}

	@Override
	public void close() {
		service.shutdown();
	}
}
