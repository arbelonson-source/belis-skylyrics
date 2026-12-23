package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Placing a World word checks the way out and the card's face for blocks. The check along the line of sight looked at
 * each spot as 9 blocks where only 3 places differ (often all in one block), neighbouring spots on a card's face asked
 * the same block again, and a spot already found clear was checked a second time. That is a 0.05-0.5 ms spike on each
 * new word. Each block is now asked once per check, and the words still land exactly where they did.
 */
class WorldPlaceLookupsTest {
	private static final double FOV = 70;
	private static final String LINE = "lanterns drift over the harbour while the slow tide carries every little light away into the morning";

	/** Ground under the feet, a wall on the left and a low hill ahead, by block. */
	private static boolean hill(int x, int y, int z) {
		return y <= -2 || x >= 1 && y <= 4 || z >= 5 && y <= 2 && x > -6;
	}

	/** Ground, and a wall up to the waist two to four blocks ahead with open air over it: a word blocked by it lifts clear. */
	private static boolean ledge(int x, int y, int z) {
		return y <= -3 || z >= 2 && z <= 4 && y <= 0;
	}

	/**
	 * Standing in a shaft, the rock around it sloping down and away: nothing in view is clear, only places below it, under
	 * the slope.
	 */
	private static boolean pit(int x, int y, int z) {
		double r = Math.hypot(x + 0.5, z + 0.5);
		return r >= 2 && y + 0.5 > -0.3 * r;
	}

	/** A world where about one block in five is solid, mixed up by position. */
	private static boolean speckled(int x, int y, int z) {
		long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L;
		h ^= h >>> 13;
		h *= 0x5bd1e995L;
		return (h >>> 7) % 5 == 0;
	}

	/** The blocks one check asks about, in order. */
	private static List<Long> asked(Vec3 pos, Vec3 dir, float halfW, float halfH) {
		List<Long> asked = new ArrayList<>();
		WorldWords.solidHook = (x, y, z) -> {
			asked.add(((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | (long) z & 0x1FFFFF);
			return false;
		};
		try {
			WorldWords.buried(null, pos, dir, halfW, halfH);
		} finally {
			WorldWords.solidHook = null;
		}
		return asked;
	}

	@Test
	void aSpotOnTheLineOfSightAsksEachBlockOnce() {
		// inSight checks every block out with a point card (no width, no height)
		List<Long> asked = asked(new Vec3(0.5, 10.5, 0.5), new Vec3(0, 0, 1), 0, 0);
		assertEquals(new HashSet<>(asked).size(), asked.size(), "blocks asked for one point: " + asked.size());
		asked = asked(new Vec3(3.2, 64.9, -7.4), new Vec3(0.6, 0.2, 0.77), 0, 0);
		assertEquals(new HashSet<>(asked).size(), asked.size(), "blocks asked for one point: " + asked.size());
	}

	@Test
	void aCardsFaceAsksEachBlockOnce() {
		Random r = new Random(7);
		for (int n = 0; n < 200; n++) {
			Vec3 pos = new Vec3(r.nextDouble() * 40 - 20, r.nextDouble() * 40 - 20, r.nextDouble() * 40 - 20);
			Vec3 dir = new Vec3(r.nextDouble() * 2 - 1, r.nextDouble() * 2 - 1, r.nextDouble() * 2 - 1).normalize();
			List<Long> asked = asked(pos, dir, r.nextFloat() * 6, r.nextFloat() * 2);
			assertEquals(new HashSet<>(asked).size(), asked.size(), "a card at " + pos + " asked " + asked.size() + " times");
		}
	}

	/** The face check as it was: every half block across and down, each spot asked on its own. */
	private static boolean buriedTheOldWay(Vec3 pos, Vec3 dir, float halfW, float halfH, WorldWords.Solid solid) {
		double flat = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
		Vec3 right = flat < 1e-4 ? new Vec3(1, 0, 0) : new Vec3(-dir.z / flat, 0, dir.x / flat);
		halfH += 0.25f;
		int across = Math.max(1, Mth.ceil(halfW / 0.5f)), down = Math.max(1, Mth.ceil(halfH / 0.5f));
		for (int i = -across; i <= across; i++) {
			for (int j = -down; j <= down; j++) {
				Vec3 p = pos.add(right.scale(i * halfW / across)).add(0, j * halfH / down, 0);
				if (solid.at(Mth.floor(p.x), Mth.floor(p.y), Mth.floor(p.z))) {
					return true;
				}
			}
		}
		return false;
	}

	@Test
	void sameAnswerAsTheSpotBySpotCheck() {
		Random r = new Random(11);
		WorldWords.solidHook = WorldPlaceLookupsTest::speckled;
		try {
			int buried = 0;
			for (int n = 0; n < 20_000; n++) {
				Vec3 pos = new Vec3(r.nextDouble() * 60 - 30, r.nextDouble() * 60 - 30, r.nextDouble() * 60 - 30);
				Vec3 dir = n % 50 == 0 ? new Vec3(0, n % 100 == 0 ? 1 : -1, 0)
						: new Vec3(r.nextDouble() * 2 - 1, r.nextDouble() * 2 - 1, r.nextDouble() * 2 - 1).normalize();
				// Point cards (the line of sight), thin ones and wide ones
				float halfW = n % 3 == 0 ? 0 : r.nextFloat() * (n % 3 == 1 ? 0.6f : 6), halfH = n % 4 == 0 ? 0 : r.nextFloat() * 2;
				boolean was = buriedTheOldWay(pos, dir, halfW, halfH, WorldPlaceLookupsTest::speckled);
				assertEquals(was, WorldWords.buried(null, pos, dir, halfW, halfH), "a card at " + pos + " facing " + dir + " " + halfW + "x" + halfH);
				buried += was ? 1 : 0;
			}
			// Both answers come up plenty, or the comparison says little
			assertTrue(buried > 2_000 && buried < 18_000, "buried " + buried);
		} finally {
			WorldWords.solidHook = null;
		}
	}

	private static Object get(Object o, String name) throws ReflectiveOperationException {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	/**
	 * Every word of the test line placed in a world, as exact positions, the blocks asked on the way, and (lifts, when not
	 * null) how the words found buried on the way out were placed.
	 */
	@SuppressWarnings("unchecked")
	private static String sing(WorldWords.Solid world, double fov, boolean flow, long seed, long[] lookups, int @Nullable [] lifts)
			throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords.solidHook = (x, y, z) -> {
			lookups[0]++;
			return world.at(x, y, z);
		};
		WorldWords.liftHook = lifts;
		try {
			ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(fov), 16 / 9f, 0.05f, 100f));
			WorldWords words = new WorldWords();
			words.seed(seed);
			words.tune(7, 1.2f, 1, 1, 1, flow, true, false, 1);
			words.clearMiddle(true);
			words.players(false, false);
			Camera camera = new Camera();
			Field cardsField = WorldWords.class.getDeclaredField("cards");
			cardsField.setAccessible(true);
			Map<Object, Boolean> seen = new IdentityHashMap<>();
			StringBuilder out = new StringBuilder();
			for (int k = 0; k <= 2 * LINE.length() + 2; k++) {
				words.update(0, LINE, k * 0.5f, false, 0f, 0f, camera, null, null, net.minecraft.network.chat.Style.EMPTY, (k + 1) * 50_000_000L);
				for (Object card : (List<Object>) cardsField.get(words)) {
					if (seen.put(card, true) == null) {
						Vec3 p = (Vec3) get(card, "pos");
						out.append(p.x).append(',').append(p.y).append(',').append(p.z).append(',').append((float) get(card, "size")).append(';');
					}
				}
			}
			return out.toString();
		} finally {
			WorldWords.measureHook = null;
			WorldWords.solidHook = null;
			WorldWords.liftHook = null;
			var captured = ScreenLayer.class.getDeclaredField("captured");
			captured.setAccessible(true);
			captured.setBoolean(null, false);
		}
	}

	/**
	 * Every word placed by the old checks (each spot asked on its own, a spot found clear asked again) and by the new ones,
	 * on the Minecraft version the test runs on. The spots can't be written down once: 26.4's Mth.sin and Mth.cos round
	 * to the nearest table entry where 1.21.11's cut down, so the same seed points a word a hair differently there.
	 */
	@Test
	void wordsLandWhereTheyDidWithFewerLookups() throws Exception {
		StringBuilder report = new StringBuilder();
		boolean same = true, fewer = true, busy = true;
		String firstMoved = null;
		for (int run = 0; run < 4; run++) {
			// Flowing seeds 1, 2, then scattered 1, 2
			long[] oldLookups = {0}, lookups = {0};
			String was;
			WorldWords.recheckHook = true;
			try {
				was = sing(WorldPlaceLookupsTest::hill, FOV, run < 2, run % 2 + 1, oldLookups, null);
			} finally {
				WorldWords.recheckHook = false;
			}
			String spots = sing(WorldPlaceLookupsTest::hill, FOV, run < 2, run % 2 + 1, lookups, null);
			report.append("\n  run ").append(run).append(": ").append(spots.chars().filter(c -> c == ';').count())
					.append(" words, lookups ").append(lookups[0]).append(" (was ").append(oldLookups[0]).append(')');
			if (!spots.equals(was) && firstMoved == null) {
				String[] a = was.split(";"), b = spots.split(";");
				for (int k = 0; k < Math.max(a.length, b.length) && firstMoved == null; k++) {
					String before = k < a.length ? a[k] : "none", after = k < b.length ? b[k] : "none";
					if (!before.equals(after)) {
						firstMoved = "\n  run " + run + " word " + k + ": was " + before + ", now " + after;
					}
				}
			}
			same &= spots.equals(was);
			fewer &= lookups[0] < oldLookups[0];
			// The hill and the wall are in the way of some words, so the checks have work to do
			busy &= lookups[0] > 100 && was.chars().filter(c -> c == ';').count() >= 10;
		}
		assertTrue(same, "spots moved:" + report + firstMoved);
		assertTrue(fewer, "no fewer lookups:" + report);
		assertTrue(busy, "too few words or lookups to say anything:" + report);
	}

	/**
	 * By the hill a word found buried on the way out never finds a clear place higher up, and neither last resort is
	 * taken, so a mistake there would leave the test above green. Over a low wall a word lifts clear (some after passing
	 * a place only crowded by other words) or, with only crowded places in sight, lands on another word; in a shaft it
	 * goes below the view. The old checks and the new ones still place every word in the same spot.
	 */
	@Test
	void wordsLiftedOutOfTheWayLandWhereTheyDid() throws Exception {
		String[] names = {"ledge", "pit"};
		WorldWords.Solid[] worlds = {WorldPlaceLookupsTest::ledge, WorldPlaceLookupsTest::pit};
		// The shaft is seen through a narrow view, so the slope under it can be below the view yet in reach
		double[] fovs = {FOV, 30};
		StringBuilder report = new StringBuilder();
		String firstMoved = null;
		int[] all = new int[4];
		for (int w = 0; w < worlds.length; w++) {
			int[] lifts = new int[4];
			for (int run = 0; run < 12; run++) {
				// Flowing seeds 1 to 6, then scattered 1 to 6
				boolean flow = run < 6;
				long seed = run % 6 + 1;
				String was;
				WorldWords.recheckHook = true;
				try {
					was = sing(worlds[w], fovs[w], flow, seed, new long[1], null);
				} finally {
					WorldWords.recheckHook = false;
				}
				String spots = sing(worlds[w], fovs[w], flow, seed, new long[1], lifts);
				if (!spots.equals(was) && firstMoved == null) {
					String[] a = was.split(";"), b = spots.split(";");
					for (int k = 0; k < Math.max(a.length, b.length) && firstMoved == null; k++) {
						String before = k < a.length ? a[k] : "none", after = k < b.length ? b[k] : "none";
						if (!before.equals(after)) {
							firstMoved = "\n  " + names[w] + " run " + run + " word " + k + ": was " + before + ", now " + after;
						}
					}
				}
			}
			report.append("\n  ").append(names[w]).append(": lifted clear ").append(lifts[0]).append(", lifted clear past a crowded place ")
					.append(lifts[1]).append(", on a crowded place ").append(lifts[2]).append(", below the view ").append(lifts[3]);
			for (int k = 0; k < 4; k++) {
				all[k] += lifts[k];
			}
		}
		assertTrue(firstMoved == null, "spots moved:" + report + firstMoved);
		// Each way a buried word is placed is taken, or the comparison says nothing about it
		assertTrue(all[0] > 0 && all[1] > 0 && all[2] > 0 && all[3] > 0, "a way of placing a buried word never taken:" + report);
	}
}
