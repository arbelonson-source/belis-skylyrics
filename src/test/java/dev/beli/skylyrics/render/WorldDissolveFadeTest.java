package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldArrival;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Dissolving and typing letters fade in {@link WorldWords#FADE_STEPS} steps so neighbours merge into one draw: every
 * letter of every copy is still drawn within one step of its exact fade, frame by frame, so it looks the same.
 */
class WorldDissolveFadeTest {
	@BeforeEach
	void measureByLength() throws ReflectiveOperationException {
		WorldWords.measureHook = t -> t.length() * 4.0;
		var captured = ScreenLayer.class.getDeclaredField("captured");
		captured.setAccessible(true);
		captured.setBoolean(null, false);
	}

	@AfterEach
	void done() {
		WorldWords.measureHook = null;
		WorldWords.exactFades = false;
	}

	private static final long NS = 1_000_000_000L;
	private static final Camera CAMERA = new Camera();

	/** Each glyph drawn (where, which copy, which glyph) and how opaque, 0-255, in the order drawn. */
	private static Map<String, List<Integer>> frame(WorldWords words, long now, boolean exact) {
		WorldWords.exactFades = exact;
		Map<String, List<Integer>> alphas = new HashMap<>();
		WorldWords.Out out = (p, x, y, seq, argb, mode) -> {
			String where = p.last().pose().toString() + " y " + y;
			seq.accept((v, style, cp) -> {
				TextColor colour = style.getColor();
				alphas.computeIfAbsent(where + " " + (colour == null ? "-" : colour.getValue()) + " glyph " + v, k -> new ArrayList<>())
						.add(argb >>> 24);
				return true;
			});
		};
		words.render(new PoseStack(), out, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 1f, 1f, 1f, 1f, false, now);
		WorldWords.exactFades = false;
		return alphas;
	}

	/** The largest difference between each glyph's drawn alpha in steps and exactly; {@code stepped[0]} counts those that differ. */
	private static int worst(WorldArrival arrival, WorldLeave leave, double until, double from, double to, int[] stepped) {
		WorldWords steps = WorldDissolveDrawsTest.sung(arrival, leave, until), exact = WorldDissolveDrawsTest.sung(arrival, leave, until);
		int worst = 0;
		for (long t = (long) (from * NS); t <= (long) (to * NS); t += 16_000_000L) {
			Map<String, List<Integer>> a = frame(steps, t, false), b = frame(exact, t, true);
			for (String key : union(a, b)) {
				List<Integer> x = a.getOrDefault(key, List.of()), y = b.getOrDefault(key, List.of());
				for (int i = 0; i < Math.max(x.size(), y.size()); i++) {
					int ax = i < x.size() ? x.get(i) : 0, by = i < y.size() ? y.get(i) : 0;
					if (ax != by) {
						stepped[0]++;
					}
					worst = Math.max(worst, Math.abs(ax - by));
				}
			}
		}
		return worst;
	}

	private static List<String> union(Map<String, ?> a, Map<String, ?> b) {
		List<String> keys = new ArrayList<>(a.keySet());
		for (String k : b.keySet()) {
			if (!a.containsKey(k)) {
				keys.add(k);
			}
		}
		return keys;
	}

	/** One step of the fade at full opacity, in alpha (0-255). */
	private static final int STEP = Math.round(255f / WorldWords.FADE_STEPS);

	@Test
	void dissolvingLettersStayWithinOneStepOfTheirExactFade() {
		int[] stepped = new int[1];
		int worst = worst(WorldArrival.POP, WorldLeave.DISSOLVE, 4.0, 4.0, 5.2, stepped);
		assertTrue(stepped[0] > 0, "the letters fade in steps");
		assertTrue(worst <= STEP, "a letter drawn " + worst + " off its exact alpha (" + stepped[0] + " differ)");
	}

	@Test
	void typingLettersStayWithinOneStepOfTheirExactFade() {
		int[] stepped = new int[1];
		int worst = worst(WorldArrival.TYPE, WorldLeave.SHRINK, 5.6, 4.0, 5.6, stepped);
		assertTrue(stepped[0] > 0, "the letters fade in steps");
		assertTrue(worst <= STEP, "a letter drawn " + worst + " off its exact alpha (" + stepped[0] + " differ)");
	}

	@Test
	void wholeCardsAreDrawnTheSameAsBefore() {
		int[] stepped = new int[1];
		assertEquals(0, worst(WorldArrival.POP, WorldLeave.SHRINK, 4.0, 4.0, 5.2, stepped));
		assertEquals(0, stepped[0]);
	}
}
