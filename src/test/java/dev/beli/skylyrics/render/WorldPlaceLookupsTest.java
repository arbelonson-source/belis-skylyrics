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

	/** Every word of the test line placed by a wall and a hill, as exact positions, and the blocks asked on the way. */
	@SuppressWarnings("unchecked")
	private static String sing(boolean flow, long seed, long[] lookups) throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords.solidHook = (x, y, z) -> {
			lookups[0]++;
			return hill(x, y, z);
		};
		try {
			ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(FOV), 16 / 9f, 0.05f, 100f));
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
			var captured = ScreenLayer.class.getDeclaredField("captured");
			captured.setAccessible(true);
			captured.setBoolean(null, false);
		}
	}

	/** A short fingerprint of the exact spots, so a single bit off anywhere shows. */
	private static String fingerprint(String spots) {
		long h = 1125899906842597L;
		for (int i = 0; i < spots.length(); i++) {
			h = 31 * h + spots.charAt(i);
		}
		return spots.chars().filter(c -> c == ';').count() + " words #" + Long.toHexString(h);
	}

	/** The spots and lookups the old checks gave for these runs (flowing seeds 1, 2, then scattered 1, 2). */
	private static final String[] SPOTS = {"14 words #b336b415924405fa", "14 words #8ee25cab563149fb", "14 words #b21942b6689ee73e",
			"14 words #fee3efde37424442"};
	private static final long[] OLD_LOOKUPS = {226, 403, 370, 310};

	@Test
	void wordsLandWhereTheyDidWithFewerLookups() throws Exception {
		StringBuilder report = new StringBuilder();
		boolean same = true, fewer = true, busy = true;
		for (int run = 0; run < 4; run++) {
			long[] lookups = {0};
			String spots = sing(run < 2, run % 2 + 1, lookups);
			String print = fingerprint(spots);
			report.append("\n  run ").append(run).append(": \"").append(print).append("\" lookups ").append(lookups[0])
					.append(" (was ").append(OLD_LOOKUPS[run]).append(')');
			same &= print.equals(SPOTS[run]);
			fewer &= lookups[0] < OLD_LOOKUPS[run];
			// The hill and the wall are in the way of some words, so the checks have work to do
			busy &= lookups[0] > 100;
		}
		assertTrue(same, "spots moved:" + report);
		assertTrue(fewer, "no fewer lookups:" + report);
		assertTrue(busy, "too few lookups to say anything:" + report);
	}
}
