package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Words keeping out of another player's way (and out of each other's): a word that has to move looks for blocks in its
 * way at most once a game tick (50 ms), not every frame while someone walks through the words, and it still dodges to
 * the same place as before.
 */
class WorldSeparateTest {
	/** A tick-aligned moment well after the card was placed. */
	private static final long T0 = 10_000_000_000L, TICK = 50_000_000L;

	@AfterEach
	void done() {
		WorldWords.measureHook = null;
		WorldWords.buriedHook = null;
		WorldWords.playersHook = null;
	}

	/** One sung word, placed with nobody about (there is no game to look for players in), then keeping clear of them. */
	private static WorldWords oneWord() {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords words = new WorldWords();
		words.seed(12345);
		words.tune(7, 6, 1, 1, 1, false, true, false, 1);
		words.players(false, false);
		Camera camera = new Camera();
		String line = "glowing";
		for (int c = 0; c <= line.length(); c++) {
			words.update(0, line, c, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, 1_000_000_000L + c * 50_000_000L);
		}
		assertFalse(cards(words).isEmpty(), "the word was placed");
		words.players(true, false);
		return words;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> cards(WorldWords words) {
		return (List<Object>) get(words, "cards");
	}

	private static Object get(Object target, String name) {
		try {
			var f = target.getClass().getDeclaredField(name);
			f.setAccessible(true);
			return f.get(target);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Where the card stands now, with its slide out of the way so far. */
	private static Vec3 at(Object card) {
		return ((Vec3) get(card, "pos")).add((Vec3) get(card, "slide"));
	}

	private static void separate(WorldWords words, long now) {
		try {
			Method m = WorldWords.class.getDeclaredMethod("separate", Vec3.class, long.class);
			m.setAccessible(true);
			m.invoke(words, Vec3.ZERO, now);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** A player's box (yaw, pitch, half width, half height in degrees) centred on where the card stands now. */
	private static float[] over(Object card, float halfW, float halfH) {
		Vec3 to = at(card);
		return new float[] {(float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) -Math.toDegrees(Math.asin(to.y / to.length())), halfW, halfH};
	}

	/**
	 * Someone walks through the words: each frame they stand right where the word is, so each frame it has to move.
	 * Looking for blocks costs 65 to 175 lookups each time, so it happens at most one frame a tick, not 20 frames out
	 * of 20 (red before: every frame looked, once or twice).
	 */
	@Test
	void aWordAPlayerWalksThroughLooksForBlocksOnceATick() {
		WorldWords words = oneWord();
		Object card = cards(words).get(0);
		AtomicInteger lookups = new AtomicInteger();
		WorldWords.buriedHook = p -> {
			lookups.incrementAndGet();
			return false;
		};
		WorldWords.playersHook = eye -> List.of(over(card, 1, 2));
		Vec3 start = at(card);
		for (int i = 0; i < 20; i++) {
			separate(words, T0 + i * 2_000_000L); // 20 frames inside one tick
		}
		assertTrue(lookups.get() >= 1 && lookups.get() <= 2, "looked for blocks in " + lookups.get() + " of 20 frames");
		assertFalse(start.equals(at(card)), "it dodged at once, in the first frame");
		// The next tick it dodges again, as the player is still on it
		Vec3 first = at(card);
		int before = lookups.get();
		for (int i = 0; i < 20; i++) {
			separate(words, T0 + TICK + i * 2_000_000L);
		}
		assertTrue(lookups.get() > before && lookups.get() <= before + 2, "looked again " + (lookups.get() - before) + " times the next tick");
		assertFalse(first.equals(at(card)), "and dodged again");
	}

	/** Where the word ends up after a second of a player standing on it, drawn at one frame a tick or at 20. */
	private static Vec3 dodged(int framesPerTick, float halfW, float halfH, java.util.function.Predicate<Vec3> buried) {
		WorldWords words = oneWord();
		Object card = cards(words).get(0);
		float[] box = over(card, halfW, halfH);
		Vec3 start = at(card);
		WorldWords.buriedHook = p -> buried.test(p.subtract(start));
		WorldWords.playersHook = eye -> List.of(box);
		for (int t = 0; t < 20; t++) {
			for (int f = 0; f < framesPerTick; f++) {
				separate(words, T0 + t * TICK + f * (TICK / framesPerTick));
			}
		}
		return at(card).subtract(start);
	}

	/**
	 * A player standing still on a word: it dodges to the same place whatever the frame rate, and as far as before
	 * (one push of the shorter way, up past a wide box). Numbers are what the old every-frame code gave.
	 */
	@Test
	void aWordStillDodgesAPlayerTheSameWay() {
		Vec3 slow = dodged(1, 6, 1, p -> false), fast = dodged(20, 6, 1, p -> false);
		assertEquals(slow, fast, "the same place at 20 and 400 frames a second");
		assertTrue(Math.abs(slow.y) > 0.1, "it moved up or down past a wide, short box: " + slow);
		assertEquals(0, Math.hypot(slow.x, slow.z), 1e-9, "and not sideways: " + slow);
	}

	/**
	 * Sideways is into a wall, so the word goes over the top instead, as before. (A box this tall takes more than one
	 * climb to clear, one a tick now instead of one a frame, so only the way it goes is compared, not how far.)
	 */
	@Test
	void aWordBlockedToTheSideStillGoesOverTheTop() {
		java.util.function.Predicate<Vec3> wall = p -> Math.hypot(p.x, p.z) > 0.05; // walls on both sides, open above
		for (int frames : new int[] {1, 20}) {
			Vec3 moved = dodged(frames, 0.5f, 30, wall);
			assertTrue(moved.y > 0.05, "over the top: " + moved);
			assertEquals(0, Math.hypot(moved.x, moved.z), 1e-9, "not into the wall: " + moved);
		}
		Vec3 open = dodged(20, 0.5f, 30, p -> false);
		assertTrue(Math.hypot(open.x, open.z) > 0.05 && Math.abs(open.y) < 1e-9, "with no wall it steps aside: " + open);
	}
}
