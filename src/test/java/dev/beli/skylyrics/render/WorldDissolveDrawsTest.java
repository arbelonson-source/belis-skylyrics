package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldArrival;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The World layout with the Dissolve leave or the Type arrival: while letters fade one by one, a card still goes to the
 * game in a few runs per copy, not one draw per letter, and the runs it hands over are kept from frame to frame instead of
 * built again every frame (each card is drawn as up to 9 copies: shadow, 4 outlines by day, glow, letters).
 */
class WorldDissolveDrawsTest {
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
	}

	private static final long NS = 1_000_000_000L;
	private static final Camera CAMERA = new Camera();

	/** Two lines sung (made up words), so the first one's cards go while the second one's come. */
	static WorldWords sung(WorldArrival arrival, WorldLeave leave) {
		WorldWords words = new WorldWords();
		words.seed(12345);
		words.tune(7, 1.2f, 1, 1, 1, false, true, false, 1);
		words.players(false, false);
		words.arrival(arrival);
		words.leave(leave);
		Camera camera = new Camera();
		String first = "Neon skyline keep it spinning through the night", second = "Paper lanterns over silver water";
		for (int c = 0; c <= first.length(); c += 2) {
			words.update(0, first, c, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, NS + c * 50_000_000L);
		}
		for (int c = 0; c <= second.length(); c += 2) {
			words.update(1, second, c, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, 4 * NS + c * 50_000_000L);
		}
		return words;
	}

	/** {draws, runs built} over frames 16 ms apart from {@code from} to {@code to} seconds, by day with the glow on. */
	static int[] count(WorldWords words, double from, double to) {
		int[] drawsAndBuilt = new int[2];
		Set<FormattedCharSequence> before = Collections.newSetFromMap(new IdentityHashMap<>());
		Set<FormattedCharSequence> now = Collections.newSetFromMap(new IdentityHashMap<>());
		WorldWords.Out out = (p, x, y, seq, argb, mode) -> {
			drawsAndBuilt[0]++;
			if (!before.contains(seq) && now.add(seq)) {
				drawsAndBuilt[1]++;
			}
		};
		PoseStack pose = new PoseStack();
		for (long t = (long) (from * NS); t <= (long) (to * NS); t += 16_000_000L) {
			now.clear();
			words.render(pose, out, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 1f, 1f, 1f, false, t);
			before.clear();
			before.addAll(now);
		}
		return drawsAndBuilt;
	}

	@Test
	void dissolvingCardsAreDrawnInRunsThatAreKept() {
		// The same scene and frames with the Shrink leave: the cards go whole, the cost without per-letter fades
		int[] whole = count(sung(WorldArrival.POP, WorldLeave.SHRINK), 5.6, 7.4);
		int[] melting = count(sung(WorldArrival.POP, WorldLeave.DISSOLVE), 5.6, 7.4);
		String seen = "dissolve " + melting[0] + " draws, " + melting[1] + " runs built; shrink " + whole[0] + " draws, " + whole[1] + " built";
		assertTrue(melting[0] > whole[0], "the scene dissolves letter by letter: " + seen);
		assertTrue(melting[0] < whole[0] * 2, "draws: " + seen);
		assertTrue(melting[1] < melting[0] / 8, "runs built: " + seen);
	}

	@Test
	void typingCardsAreDrawnInRunsThatAreKept() {
		int[] popped = count(sung(WorldArrival.POP, WorldLeave.SHRINK), 4.0, 5.6);
		int[] typed = count(sung(WorldArrival.TYPE, WorldLeave.SHRINK), 4.0, 5.6);
		String seen = "type " + typed[0] + " draws, " + typed[1] + " runs built; pop " + popped[0] + " draws, " + popped[1] + " built";
		assertTrue(typed[0] > popped[0] / 2, "the scene types in: " + seen);
		assertTrue(typed[0] < popped[0] * 2, "draws: " + seen);
		assertTrue(typed[1] < typed[0] / 8, "runs built: " + seen);
	}
}
