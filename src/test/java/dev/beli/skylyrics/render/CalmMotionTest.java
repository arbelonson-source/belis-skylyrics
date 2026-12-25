package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.SkyLyricsConfig.SkySpeed;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldArrival;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * The Calm motion switch: with it on, whatever is picked in the mod's settings, every word drawn stays where it stands, at
 * one size, nothing flashes and the sky holds still. Each test draws the real layout for a while, with the switch off too:
 * there the same scene does move, so a test that sees nothing would show.
 */
class CalmMotionTest {
	private static final long NS = 1_000_000_000L;
	private static final Camera CAMERA = new Camera();

	@TempDir
	Path dir;

	@BeforeEach
	void measureByLength() throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		Field captured = ScreenLayer.class.getDeclaredField("captured");
		captured.setAccessible(true);
		captured.setBoolean(null, false);
	}

	@AfterEach
	void defaults() throws Exception {
		WorldWords.measureHook = null;
		RendererRig.forgetConfig();
	}

	private static SkyLyricsConfig use(SkyLyricsConfig cfg) throws Exception {
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, cfg);
		return cfg;
	}

	private static String text(FormattedCharSequence seq) {
		StringBuilder text = new StringBuilder();
		seq.accept((i, style, cp) -> {
			text.appendCodePoint(cp);
			return true;
		});
		return text.toString();
	}

	/** Where each letter sat and how big it was over all frames, by the text it was drawn in: smallest and largest of {x, y, size}. */
	private static final class Seen {
		final Map<String, float[]> range = new TreeMap<>();

		void add(String what, float x, float y, float size) {
			float[] r = range.computeIfAbsent(what, k -> new float[] {x, x, y, y, size, size});
			r[0] = Math.min(r[0], x);
			r[1] = Math.max(r[1], x);
			r[2] = Math.min(r[2], y);
			r[3] = Math.max(r[3], y);
			r[4] = Math.min(r[4], size);
			r[5] = Math.max(r[5], size);
		}

		/** The furthest anything moved, and the most anything grew, as a share of its size. */
		float moved() {
			float most = 0;
			for (float[] r : range.values()) {
				most = Math.max(most, Math.max(r[1] - r[0], r[3] - r[2]));
			}
			return most;
		}

		@Override
		public String toString() {
			StringBuilder out = new StringBuilder();
			range.forEach((what, r) -> out.append('"').append(what).append("\" ").append(java.util.Arrays.toString(r)).append(' '));
			return out.toString();
		}

		float grew() {
			float most = 0;
			for (float[] r : range.values()) {
				most = Math.max(most, r[5] / r[4] - 1);
			}
			return most;
		}
	}

	/** Notes where the letters themselves (no glow or depth copies) land. */
	private static final class Notes implements LyricsRenderer.Canvas {
		final Seen seen = new Seen();
		/** Every glow copy's alpha: a flash is the glow flaring up. */
		int glow;
		private final float[] tx = new float[64], ty = new float[64], ts = new float[64], ta = new float[64];
		private int depth;

		Notes() {
			ts[0] = 1;
		}

		@Override
		public void push(float x, float y, float scale, float angle) {
			double a = Math.toRadians(ta[depth]);
			tx[depth + 1] = tx[depth] + (float) (x * Math.cos(a) - y * Math.sin(a)) * ts[depth];
			ty[depth + 1] = ty[depth] + (float) (x * Math.sin(a) + y * Math.cos(a)) * ts[depth];
			ts[depth + 1] = ts[depth] * scale;
			ta[depth + 1] = ta[depth] + angle;
			depth++;
		}

		@Override
		public void pop() {
			depth--;
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			if (behind != 0) {
				glow = Math.max(glow, argb >>> 24);
				return;
			}
			push(x, y, 1, 0);
			// A line drawn in pieces (words fading in one by one, the word being sung in another shade): piece by piece
			seen.add(text(seq), tx[depth], ty[depth], ts[depth]);
			pop();
		}
	}

	private static Lyrics song() {
		return new Lyrics(List.of(new LyricLine(1000, "neon skyline over water"), new LyricLine(3000, "paper lanterns drifting home"),
				new LyricLine(5000, "silver rivers in the dark"), new LyricLine(7000, "every star is out tonight")), true, false);
	}

	/** The song's lines, 60 frames a second across two changes of line. */
	private Notes lines(SkyLyricsConfig cfg) throws Exception {
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			rig.show(song());
			Notes notes = new Notes();
			rig.canvas = notes;
			for (long time = 1500; time < 6500; time += 16) {
				rig.frame(time);
			}
			return notes;
		}
	}

	private static SkyLyricsConfig flat(Layout layout, boolean calm) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.calmMotion = calm;
		// One line at a time: the lines round it have places of their own, and a line goes from one to the next with every animation
		cfg.showPrevious = cfg.showNext = false;
		cfg.karaoke = false;
		cfg.pulse = false;
		return cfg;
	}

	@Test
	void linesComeInWithoutMovingWhateverTheAnimation() throws Exception {
		List<String> still = new ArrayList<>();
		for (Animation animation : Animation.values()) {
			SkyLyricsConfig cfg = flat(Layout.LINES, true);
			cfg.animation = animation;
			Seen calm = lines(cfg).seen;
			assertFalse(calm.range.isEmpty(), animation + " drew nothing");
			assertEquals(0f, calm.moved(), 1e-4f, animation + " moved: " + calm);
			assertEquals(0f, calm.grew(), 1e-5f, animation + " grew");
			cfg = flat(Layout.LINES, false);
			cfg.animation = animation;
			Seen usual = lines(cfg).seen;
			if (usual.moved() < 1 && usual.grew() < 0.01f) {
				still.add(animation.name());
			}
		}
		// Without the switch every animation but the ones that only fade or type moves here, so the scene can show it
		assertEquals(List.of("FADE", "TYPEWRITER"), still);
	}

	@Test
	void typedLettersComeAsAWholeLineInstead() throws Exception {
		SkyLyricsConfig cfg = flat(Layout.LINES, false);
		cfg.animation = Animation.TYPEWRITER;
		assertTrue(lines(cfg).seen.range.containsKey("pap"), "typed letter by letter without the switch");
		cfg.calmMotion = true;
		assertEquals(java.util.Set.of("neon skyline over water", "paper lanterns drifting home", "silver rivers in the dark"),
				lines(cfg).seen.range.keySet());
	}

	@Test
	void theWordBeingSungDoesNotGrow() throws Exception {
		SkyLyricsConfig cfg = flat(Layout.LINES, false);
		cfg.animation = Animation.FADE;
		cfg.karaoke = cfg.growWord = true;
		assertTrue(lines(cfg).seen.grew() > 0.03f, "without the switch a word grows");
		cfg.calmMotion = true;
		assertEquals(0f, lines(cfg).seen.grew(), 1e-5f);
	}

	@Test
	void arcWordsAppearAndLeaveWhereTheyStand() throws Exception {
		for (boolean karaoke : new boolean[] {true, false}) {
			SkyLyricsConfig cfg = flat(Layout.ARC, false);
			cfg.karaoke = karaoke;
			Seen usual = lines(cfg).seen;
			assertTrue(usual.moved() > 2, "without the switch words rise: " + usual.moved());
			assertEquals(karaoke, usual.grew() > 0.2f, "and a waiting one grows as it is sung: " + usual.grew());
			cfg.calmMotion = true;
			Seen calm = lines(cfg).seen;
			assertTrue(calm.range.size() >= 12, "words drawn: " + calm.range.keySet());
			assertEquals(0f, calm.moved(), 1e-4f, "moved");
			assertEquals(0f, calm.grew(), 1e-5f, "grew");
		}
	}

	@Test
	void theGlowDoesNotFlareAsALineStarts() throws Exception {
		SkyLyricsConfig cfg = flat(Layout.LINES, false);
		cfg.animation = Animation.FADE;
		cfg.glow = 0.4f;
		int steady = lines(cfg).glow;
		cfg.pulse = true;
		int flaring = lines(cfg).glow;
		assertTrue(flaring > steady, "without the switch it flares: " + flaring + " against " + steady);
		cfg.calmMotion = true;
		assertEquals(steady, lines(cfg).glow);
	}

	/** The crosshair, the hat and the sky pulse all ask the renderer when a line started. */
	@Test
	void nothingElseFlashesWithTheLines() throws Exception {
		SkyLyricsConfig cfg = flat(Layout.LINES, false);
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			assertFalse(Float.isNaN(rig.lyrics.secondsSinceLineChange()));
			cfg.calmMotion = true;
			float since = rig.lyrics.secondsSinceLineChange();
			assertTrue(Float.isNaN(since));
			assertEquals(0xFF88CC, CrosshairShape.flash(0xFF88CC, since), "the crosshair keeps its colour");
			assertEquals(1f, SkyEffects.beat(since, true), 0f, "the sky stays at full strength");
			assertEquals(1f, HatLayer.swell(since, HatLayer.NOTE_POP), 0f, "the hat's parts keep their size");
			assertEquals(HatLayer.brightness(Float.NaN), HatLayer.brightness(since), 0f);
		}
	}

	/** Two lines sung in the World layout with the settings of {@code cfg}, 60 frames a second until the first has gone. */
	private static Seen world(SkyLyricsConfig cfg) throws Exception {
		use(cfg);
		WorldWords words = new WorldWords();
		words.seed(12345);
		words.players(false, false);
		words.nudge(false);
		words.soft(true); // the letters only: the shadow is the same letters a little lower
		LyricsRenderer.tuneWorld(words, cfg);
		String first = "Neon skyline keep it spinning through the night", second = "Paper lanterns over silver water";
		Seen seen = new Seen();
		PoseStack pose = new PoseStack();
		for (long t = NS; t < 7 * NS; t += 16_000_000L) {
			boolean later = t >= 4 * NS;
			String line = later ? second : first;
			int sung = (int) Math.min(line.length(), (t - (later ? 4 * NS : NS)) / 50_000_000L);
			words.update(later ? 1 : 0, line, sung, false, Float.NaN, Float.NaN, CAMERA, null, null, Style.EMPTY, t);
			words.render(pose, (p, x, y, seq, argb, mode) -> {
				// Where the text's own zero point lands, so a word drawn letter by letter still counts as one place
				Vector3f at = p.last().pose().transformPosition(new Vector3f(0, y, 0)), up = p.last().pose().transformPosition(new Vector3f(0, y + 1, 0));
				String text = text(seq);
				if (text.length() > 2) {
					seen.add(text, at.x, at.y, at.distance(up));
				}
			}, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 0f, 0f, 0f, 1f, true, t);
		}
		return seen;
	}

	@Test
	void worldWordsFadeInAndOutWhereTheyStand() throws Exception {
		for (boolean flow : new boolean[] {false, true}) {
			for (WorldArrival arrival : WorldArrival.values()) {
				for (WorldLeave leave : WorldLeave.values()) {
					SkyLyricsConfig cfg = new SkyLyricsConfig();
					cfg.worldArrival = arrival;
					cfg.worldLeave = leave;
					cfg.worldFlow = flow;
					String what = arrival + ", " + leave + (flow ? ", flowing" : "");
					Seen usual = world(cfg);
					assertTrue(usual.moved() > 0.1f, what + " moves without the switch: " + usual.moved());
					cfg.calmMotion = true;
					Seen calm = world(cfg);
					assertTrue(calm.range.size() >= 6, what + " drew only " + calm.range.keySet());
					assertEquals(0f, calm.moved(), 1e-3f, what + " moved");
					assertEquals(0f, calm.grew(), 1e-3f, what + " grew");
				}
			}
		}
	}

	@Test
	void theNightSkyHoldsStill() throws Exception {
		SkyLyricsConfig cfg = use(new SkyLyricsConfig());
		for (SkySpeed speed : SkySpeed.values()) {
			assertEquals(0.016f * speed.factor, SkyEffects.skyStep(0.016f, speed), 0f, "the usual speed without the switch");
		}
		cfg.calmMotion = true;
		for (SkySpeed speed : SkySpeed.values()) {
			assertEquals(0f, SkyEffects.skyStep(0.016f, speed), 0f);
		}
	}

	private static int meteors(SkyLyricsConfig cfg, int frames) throws Exception {
		use(cfg);
		SkyEffects sky = new SkyEffects(null, null, null, null);
		Field age = SkyEffects.class.getDeclaredField("meteorsAlive");
		age.setAccessible(true);
		Method update = SkyEffects.class.getDeclaredMethod("updateMeteors", SkyLyricsConfig.class, float.class);
		update.setAccessible(true);
		int most = 0;
		for (int i = 0; i < frames; i++) {
			try {
				update.invoke(sky, cfg, 1 / 60f);
			} catch (java.lang.reflect.InvocationTargetException e) {
				return 1; // it looks at the lyrics (none here) to see whether to start one: one was due
			}
			most = Math.max(most, (int) age.get(sky));
		}
		return most;
	}

	@Test
	void noShootingStarStarts() throws Exception {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.shootingStars = true;
		assertEquals(1, meteors(cfg, 60_000), "without the switch one comes in a quarter of an hour");
		cfg.calmMotion = true;
		assertEquals(0, meteors(cfg, 60_000));
	}

	@Test
	void recordsAndHatsStopTurningAndTheBarOnlyFades() throws Exception {
		SkyLyricsConfig cfg = use(new SkyLyricsConfig());
		assertEquals(1f, Calm.motion(), 0f);
		assertTrue(TopBarLayout.spinStep(1, 1, 0.5f, 0.016f, Calm.motion()) > 1);
		assertTrue(HatLayer.spinTurn(1, 0.016f, HatLayer.NOTE_ORBIT, Calm.motion()) > 1);
		assertEquals(7.5f, TopBarLayout.arriveUp(0.25f, Calm.drift()), 0f);
		cfg.calmMotion = true;
		assertEquals(1f, TopBarLayout.spinStep(1, 1, 0.5f, 0.016f, Calm.motion()), 0f);
		assertEquals(1f, HatLayer.spinTurn(1, 0.016f, HatLayer.NOTE_ORBIT, Calm.motion()), 0f);
		assertEquals(0f, TopBarLayout.arriveUp(0.25f, Calm.drift()), 0f);
	}

	/** Asked before the settings are read (a test, or a frame drawn very early), it is off, and asking doesn't read them. */
	@Test
	void offWhileNoSettingsAreRead() throws Exception {
		RendererRig.forgetConfig();
		assertFalse(Calm.on() || Calm.hideFlashes());
		assertEquals(1f, Calm.motion(), 0f);
		assertEquals(1f, Calm.drift(), 0f);
	}

	@Test
	void offLeavesEveryChoiceAsPicked() throws Exception {
		use(new SkyLyricsConfig());
		assertFalse(Calm.on() || Calm.hideFlashes());
		assertEquals(1f, Calm.drift(), 0f);
		for (Animation a : Animation.values()) {
			assertEquals(a, Calm.animation(false, a));
		}
		for (WorldArrival a : WorldArrival.values()) {
			assertEquals(a, Calm.arrival(false, a));
		}
		for (WorldLeave l : WorldLeave.values()) {
			assertEquals(l, Calm.leave(false, l));
		}
	}
}
