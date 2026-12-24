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
	 * (one push of the shorter way, up past a wide box).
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
	// Two things in a word's way at once: the word must end where the old every-frame code put it. The pinned slides
	// are what that code (before the once-a-tick change) gave for these very scenes.

	/** A sung line's words, placed with nobody about, then keeping clear of players. */
	private static WorldWords wordsOf(String line) {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords words = new WorldWords();
		words.seed(12345);
		words.tune(7, 6, 1, 1, 1, false, true, false, 1);
		words.players(false, false);
		Camera camera = new Camera();
		for (int c = 0; c <= line.length(); c++) {
			words.update(0, line, c, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, 1_000_000_000L + c * 50_000_000L);
		}
		words.players(true, false);
		return words;
	}

	private static void set(Object target, String name, Object value) {
		try {
			var f = target.getClass().getDeclaredField(name);
			f.setAccessible(true);
			f.set(target, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** The card's patch of sky (yaw, pitch, half width, half height in degrees) seen from the eye, not risen. */
	private static float[] patch(WorldWords words, Object card) {
		float[] at = (float[]) get(card, "at");
		float size = (Float) get(card, "size"), scale = (Float) get(words, "wordScale");
		return WorldWords.footprint(at(card), 0, at[at.length - 1] * size * scale / 2, 5 * size * scale);
	}

	private static Vec3 slide(Object card) {
		return (Vec3) get(card, "slide");
	}

	/**
	 * How close to the old code's place a word must end. The places were taken on 1.21.11; Minecraft 26.4.1 works sine and
	 * cosine out a little differently (as WorldPlaceLookupsTest found), which moves a word by about 0.0002 of a block there.
	 * A real mistake moves it far more: the drift this test guards against is blocks, a missed push about 0.04.
	 */
	private static final double OLD_WITHIN = 1e-3;

	private static void near(Vec3 want, Vec3 got, double within, String what) {
		String msg = String.format(java.util.Locale.ROOT, "%s: want %.6f %.6f %.6f, got %.6f %.6f %.6f", what, want.x, want.y, want.z, got.x, got.y, got.z);
		assertTrue(Math.abs(want.x - got.x) <= within && Math.abs(want.y - got.y) <= within && Math.abs(want.z - got.z) <= within, msg);
	}

	/** Frames for whole ticks {@code from} (inclusive) to {@code to} (exclusive), {@code framesPerTick} frames each. */
	private static void frames(WorldWords words, int from, int to, int framesPerTick) {
		for (int t = from; t < to; t++) {
			for (int f = 0; f < framesPerTick; f++) {
				separate(words, T0 + t * TICK + f * (TICK / framesPerTick));
			}
		}
	}

	/**
	 * A word between two players who stand closer together than it is wide: it can't get clear, so it settles where the
	 * two pushes meet and stays there, as before (red before the fix: each frame's second push started from where the
	 * first one put it, and the word drifted away from the eye for good, 8.1 to 10.6 blocks in a second).
	 */
	@Test
	void aWordBetweenTwoPlayersStaysPut() {
		for (int framesPerTick : new int[] {1, 20}) {
			WorldWords words = oneWord();
			Object card = cards(words).get(0);
			float[] p = patch(words, card);
			float off = p[2] * 0.5f + 2.5f;
			List<float[]> two = List.of(new float[] {p[0] - off, p[1], 2.5f, 8.5f}, new float[] {p[0] + off - 1, p[1], 2.5f, 8.5f});
			WorldWords.buriedHook = q -> false;
			WorldWords.playersHook = eye -> two;
			double far = at(card).length();
			frames(words, 0, 20, framesPerTick);
			Vec3 second = slide(card);
			frames(words, 20, 40, framesPerTick);
			near(second, slide(card), 1e-6, framesPerTick + " frames a tick: the same place after 1 s and after 2 s");
			near(OLD_BETWEEN, slide(card), OLD_WITHIN, framesPerTick + " frames a tick: where the old code put it");
			assertEquals(far, at(card).length(), 0.1, "about as far from the eye as it started");
		}
	}

	/**
	 * A word on top of an older word, with a player just past it: in its first frame it is pushed by both, one after
	 * the other, and lands where the old code put it (red if the second push in a frame waits for the next step).
	 */
	@Test
	void aWordUnderAPlayerAndAWordMovesForBothAtOnce() {
		for (int framesPerTick : new int[] {1, 20}) {
			WorldWords words = wordsOf("glowing ember");
			List<Object> cs = cards(words);
			assertTrue(cs.size() >= 2, "two words placed");
			Object a = cs.get(0), b = cs.get(1);
			Vec3 base = (Vec3) get(a, "pos");
			set(b, "pos", base.add(WorldWords.sideStep(base, 2)));
			float[] pb = patch(words, b);
			List<float[]> one = List.of(new float[] {pb[0] + pb[2] + 1, pb[1], 2.5f, 8.5f});
			WorldWords.buriedHook = q -> false;
			WorldWords.playersHook = eye -> one;
			separate(words, T0);
			near(OLD_BOTH_FIRST_A, slide(a), OLD_WITHIN, framesPerTick + " frames a tick: the older word after the first frame");
			near(OLD_BOTH_FIRST_B, slide(b), OLD_WITHIN, framesPerTick + " frames a tick: the newer word after the first frame");
			frames(words, 1, 20, framesPerTick);
			near(OLD_BOTH_A, slide(a), OLD_WITHIN, framesPerTick + " frames a tick: the older word after 1 s");
			near(OLD_BOTH_B, slide(b), OLD_WITHIN, framesPerTick + " frames a tick: the newer word after 1 s");
		}
	}

	/** Two words on top of each other, nobody near: with Slide apart the newer one glides clear, without it neither moves. */
	@Test
	void slideApartAloneStillPartsTwoWords() {
		for (boolean apart : new boolean[] {true, false}) {
			WorldWords words = wordsOf("glowing ember");
			words.nudge(apart);
			List<Object> cs = cards(words);
			Object a = cs.get(0), b = cs.get(1);
			Vec3 base = (Vec3) get(a, "pos");
			set(b, "pos", base.add(WorldWords.sideStep(base, 2)));
			WorldWords.buriedHook = q -> false;
			WorldWords.playersHook = eye -> List.of();
			frames(words, 0, 20, 20);
			near(Vec3.ZERO, slide(a), 1e-9, "the older word stays");
			near(apart ? OLD_APART : Vec3.ZERO, slide(b), apart ? OLD_WITHIN : 1e-9, apart ? "the newer word, as before" : "Slide apart off: it stays too");
		}
	}

	/**
	 * Slide apart alone: a third word squeezed between two others that leave it no room settles where the old code
	 * put it and stays there (red before the fix: it drifted away from the eye, 8.2 to 9.3 blocks in a second).
	 */
	@Test
	void aWordSqueezedBetweenTwoWordsStaysPut() {
		WorldWords words = wordsOf("glowing ember tides");
		List<Object> cs = cards(words);
		assertTrue(cs.size() >= 3, "three words placed");
		Object a = cs.get(0), b = cs.get(1), c = cs.get(2);
		Vec3 base = (Vec3) get(a, "pos");
		float[] pa = patch(words, a);
		set(b, "pos", base.add(WorldWords.sideStep(base, pa[2] * 2.6f)));
		set(c, "pos", base.add(WorldWords.sideStep(base, pa[2] * 1.3f)));
		WorldWords.buriedHook = q -> false;
		WorldWords.playersHook = eye -> List.of();
		double far = at(c).length();
		frames(words, 0, 20, 20);
		Vec3 second = slide(c);
		frames(words, 20, 40, 20);
		near(second, slide(c), 1e-6, "the same place after 1 s and after 2 s");
		near(OLD_SQUEEZED, slide(c), OLD_WITHIN, "where the old code put it");
		assertEquals(far, at(c).length(), 0.1, "about as far from the eye as it started");
	}

	/** Where the old every-frame code put the moved word in each scene above (the same at 1 and at 20 frames a tick). */
	private static final Vec3 OLD_BETWEEN = new Vec3(0.626804, 0, 0.171946), OLD_SQUEEZED = new Vec3(0.312796, 0, 0.135824),
			OLD_BOTH_FIRST_A = new Vec3(0.290967, 0, 0.079441), OLD_BOTH_FIRST_B = new Vec3(-0.913870, 0, -0.284131),
			OLD_BOTH_A = OLD_BOTH_FIRST_A, OLD_BOTH_B = new Vec3(-1.613518, 0, -0.598685), OLD_APART = new Vec3(-1.202368, 0, -0.373828);
}
