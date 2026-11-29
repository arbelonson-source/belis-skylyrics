package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * The scattered World words (the default World layout, Flowing line off) looking steeply down: diving with an elytra,
 * flying or swimming down, at a cliff edge. Their spots were held at most 45 degrees below the horizon, so looking down
 * past about 80 degrees every new word landed above the top edge of the screen, out of sight. Measured as seen: how far
 * each word's middle and top edge are from the middle of the screen, along the camera's own up and right.
 */
class WorldWordsLookingDownTest {
	/** Half the screen's height at the usual FOV 70, which the words go by without a game, and half its width at 16:9. */
	private static final float HALF_VIEW = 35, HALF_WIDE = 51;
	private static final int SEEDS = 12;

	@Test
	void lookingSteeplyDownEveryWordLandsOnTheScreen() throws Exception {
		for (float pitch : new float[] {75, 80, 85, 90}) {
			for (long seed = 1; seed <= SEEDS; seed++) {
				for (Word word : scatter(seed, 30, pitch)) {
					String at = "looking " + pitch + " down, seed " + seed + ": " + word;
					assertTrue(Math.abs(word.above) < HALF_VIEW && Math.abs(word.aside) < HALF_WIDE, at + ": off the screen");
					assertTrue(word.top < HALF_VIEW + 1, at + ": its top past the top edge");
				}
			}
		}
	}

	/**
	 * Looking straight down the words sit in the upper part of the screen, above where you look, as they do at the
	 * horizon, and spread over it rather than piled on one row.
	 */
	@Test
	void lookingStraightDownTheWordsGatherAboveTheCrosshairAsAtTheHorizon() throws Exception {
		for (long seed = 1; seed <= SEEDS; seed++) {
			float lowest = Float.MAX_VALUE, highest = -Float.MAX_VALUE;
			for (Word word : scatter(seed, 30, 90)) {
				lowest = Math.min(lowest, word.above);
				highest = Math.max(highest, word.above);
			}
			assertTrue(lowest > 8, "seed " + seed + ": every word above the crosshair, the lowest " + lowest);
			assertTrue(highest - lowest > 5, "seed " + seed + ": spread up and down, not one row: " + lowest + " to " + highest);
		}
	}

	/** At the horizon, looking up and a little down the old limit holds: no word lower than 45 degrees, as always. */
	@Test
	void atTheHorizonAndLookingUpTheWordsKeepTheirOldLimit() throws Exception {
		for (float pitch : new float[] {-90, -60, -20, 0, 20, 40, 45}) {
			for (long seed = 1; seed <= SEEDS; seed++) {
				for (Word word : scatter(seed, 30, pitch)) {
					assertFalse(word.pitch > 45 + 1e-3f, "looking at " + pitch + ", seed " + seed + ": " + word);
				}
			}
		}
	}

	/** One word as it landed: degrees above and right of the middle of the screen, its top edge above it, and its pitch. */
	private record Word(float above, float aside, float top, float pitch) {
		@Override
		public String toString() {
			return "a word " + above + " up and " + aside + " right of the middle, its top at " + top + ", pitch " + pitch;
		}
	}

	/** A twelve piece line sung while looking at {@code yaw}, {@code pitch}, scattered: where each of its words landed. */
	private static List<Word> scatter(long seed, float yaw, float pitch) throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords.buriedHook = pos -> false;
		try {
			WorldWords words = new WorldWords();
			words.seed(seed);
			words.tune(30, 6, 1, 1, 1, false, true, false, 1);
			words.players(false, false);
			Camera camera = new Camera() {
				{
					setRotation(yaw, pitch);
				}
			};
			StringBuilder text = new StringBuilder();
			for (int w = 0; w < 12; w++) {
				text.append(w == 0 ? "" : " ").append("word").append(w);
			}
			for (int k = 0; k <= text.length(); k++) {
				words.update(0, text.toString(), k, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, (k + 1) * 50_000_000L);
			}
			List<Word> out = new ArrayList<>();
			Vec3 look = WorldWords.direction(yaw, pitch), up = WorldWords.direction(yaw, pitch - 90), right = look.cross(up);
			for (Object card : (List<?>) field(words, "cards")) {
				Vec3 to = ((Vec3) field(card, "pos")).subtract(camera.position());
				float half = WorldWords.halfAngle(5 * (float) field(card, "size"), to.length());
				double ahead = to.dot(look);
				float above = (float) Math.toDegrees(Math.atan2(to.dot(up), ahead));
				float aside = (float) Math.toDegrees(Math.atan2(to.dot(right), ahead));
				out.add(new Word(above, aside, above + half, (float) -Math.toDegrees(Math.asin(to.y / to.length()))));
			}
			assertFalse(out.isEmpty(), "the line's words are up");
			return out;
		} finally {
			WorldWords.measureHook = null;
			WorldWords.buriedHook = null;
		}
	}

	private static Object field(Object o, String name) throws ReflectiveOperationException {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}
}
