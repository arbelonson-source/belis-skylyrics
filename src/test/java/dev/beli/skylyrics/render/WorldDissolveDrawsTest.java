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
 * The World layout with the Dissolve leave or the Type arrival: while letters fade one by one, the runs of letters a card
 * hands the game are kept from frame to frame instead of built again for every copy every frame (each card is drawn as up
 * to 9 copies: shadow, 4 outlines by day, glow, letters), and it takes no more draws than before.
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

	/**
	 * Two lines sung (made up words), so the first one's cards go while the second one's come, up to {@code until} seconds:
	 * a later update drops the cards that have faded by then.
	 */
	static WorldWords sung(WorldArrival arrival, WorldLeave leave, double until) {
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
		for (int c = 0; c <= second.length() && 4 * NS + c * 50_000_000L <= until * NS; c += 2) {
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
			words.render(pose, out, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 1f, 1f, 1f, 1f, false, t);
			before.clear();
			before.addAll(now);
		}
		return drawsAndBuilt;
	}

	@Test
	void dissolvingCardsAreDrawnInRunsThatAreKept() {
		// The same scene and frames with the Shrink leave: the cards go whole, the cost without per-letter fades
		// The second line has just started: the first one's cards all go at 4 s and are gone by 5.2 s
		int[] whole = count(sung(WorldArrival.POP, WorldLeave.SHRINK, 4.0), 4.0, 5.2);
		int[] melting = count(sung(WorldArrival.POP, WorldLeave.DISSOLVE, 4.0), 4.0, 5.2);
		String seen = "dissolve " + melting[0] + " draws, " + melting[1] + " runs built; shrink " + whole[0] + " draws, " + whole[1] + " built";
		// Before: 8555 draws and 7850 runs built here (a new run for nearly every draw), against 3267 and 764 for the same
		// cards going whole. Neighbouring letters start dissolving at unrelated moments, so they seldom share a fade step
		// and the draws stay about as many (8172 after); what goes is building them again. The letters' colour still
		// pales every frame, so the letters' own copy is built again then, as for a whole card.
		System.out.println(seen);
		assertTrue(melting[0] > whole[0], "the scene dissolves letter by letter: " + seen);
		assertTrue(melting[0] <= 8555, "no more draws than before: " + seen);
		assertTrue(melting[1] < melting[0] / 4, "runs built: " + seen);
	}

	@Test
	void typingCardsAreDrawnInRunsThatAreKept() {
		int[] popped = count(sung(WorldArrival.POP, WorldLeave.SHRINK, 5.6), 4.0, 5.6);
		int[] typed = count(sung(WorldArrival.TYPE, WorldLeave.SHRINK, 5.6), 4.0, 5.6);
		String seen = "type " + typed[0] + " draws, " + typed[1] + " runs built; pop " + popped[0] + " draws, " + popped[1] + " built";
		// Before: 3683 draws and 2338 runs built here, against 2505 and 858 popping in
		System.out.println(seen);
		assertTrue(typed[0] != popped[0], "the scene types in: " + seen);
		assertTrue(typed[0] < popped[0] * 2, "draws: " + seen);
		assertTrue(typed[1] < popped[1] * 3 / 2, "runs built: " + seen);
	}
}
