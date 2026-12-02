package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * The World words at the edges of the world: far above the build limit or below bedrock, under a bedrock roof (the
 * Nether), at the biggest Distance setting with a short render distance, and on a change of dimension.
 */
class WorldWordsEdgesTest {
	private static final String LINE = "lanterns drift over the harbour while the slow tide carries every little light away into the morning";

	private static final class Eye extends Camera {
		void at(Vec3 pos) {
			setPosition(pos);
		}
	}

	private static Object get(Object o, String name) throws ReflectiveOperationException {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	/** Where every card of the test line lands, as the offset from the eye, looking {@code pitch} degrees (negative: up). */
	@SuppressWarnings("unchecked")
	private static List<Vec3> sing(Vec3 eye, float pitch, float distance, Predicate<Vec3> solid) throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords.buriedHook = solid;
		try {
			ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, 0.05f, 100f));
			WorldWords words = new WorldWords();
			words.seed(3);
			words.tune(7, 1.2f, distance, 1, 1, true, true, false, 1);
			words.clearMiddle(true);
			words.players(false, false);
			Eye camera = new Eye();
			camera.at(eye);
			Field cardsField = WorldWords.class.getDeclaredField("cards");
			cardsField.setAccessible(true);
			Map<Object, Boolean> seen = new IdentityHashMap<>();
			List<Vec3> out = new ArrayList<>();
			for (int k = 0; k <= 2 * LINE.length() + 2; k++) {
				words.update(0, LINE, k * 0.5f, false, 0f, pitch, camera, null, null, Style.EMPTY, (k + 1) * 50_000_000L);
				for (Object card : (List<Object>) cardsField.get(words)) {
					if (seen.put(card, true) == null) {
						out.add(((Vec3) get(card, "pos")).subtract(eye));
					}
				}
			}
			assertTrue(out.size() > 5, "cards landed: " + out.size());
			return out;
		} finally {
			WorldWords.measureHook = null;
			WorldWords.buriedHook = null;
			var captured = ScreenLayer.class.getDeclaredField("captured");
			captured.setAccessible(true);
			captured.setBoolean(null, false);
		}
	}

	@Test
	void farAboveTheBuildLimitAndBelowBedrockTheCardsStayAroundYou() throws Exception {
		for (double y : new double[] {320.5, 2000, 1e6, -64.5, -3000, -1e6}) {
			for (Vec3 at : sing(new Vec3(0.5, y, 0.5), 0, 1, p -> false)) {
				assertTrue(Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z), "y " + y + " gave " + at);
				assertTrue(at.length() > 2 && at.length() < 32, "y " + y + " put a card " + at.length() + " blocks off");
			}
		}
	}

	/** The Nether: the bedrock roof is solid from y 123 to 127, air above it (and the world's void above y 128). */
	@Test
	void underABedrockRoofNoCardEndsUpAboveItWhereItWouldBeHidden() throws Exception {
		Predicate<Vec3> roof = p -> p.y >= 123 && p.y < 128;
		for (float pitch : new float[] {10, 0, -30}) {
			for (double eyeY : new double[] {120.6, 121.6, 122.6}) {
				for (Vec3 at : sing(new Vec3(0.5, eyeY, 0.5), pitch, 1, roof)) {
					assertTrue(eyeY + at.y < 123, "eye " + eyeY + " pitch " + pitch + ": a card at " + at + " y " + (eyeY + at.y) + " is in or over the roof");
				}
			}
		}
	}

	/**
	 * A low roof right above the eye and rock all round it, open only in a steep shaft below (more than 40 degrees down,
	 * past the bottom of the 70 degrees tall view): looking level, a card may go nowhere into that shaft.
	 */
	@Test
	void underALowRoofNoCardIsLoweredBelowTheBottomOfTheView() throws Exception {
		Predicate<Vec3> world = p -> p.y >= 64.2 || (p.y >= 50 && 64.6 - p.y < 0.84 * Math.hypot(p.x - 0.5, p.z - 0.5));
		Vec3 eye = new Vec3(0.5, 64.6, 0.5);
		List<Vec3> all = sing(eye, 0, 1, world);
		for (Vec3 at : all) {
			double below = Math.toDegrees(Math.atan2(-at.y, Math.sqrt(at.x * at.x + at.z * at.z)));
			assertTrue(below < 35 - WorldWords.ROW_MARGIN, "a card at " + at + " sits " + below + " degrees below level, off the bottom of the view");
		}
	}

	@Test
	void atTheBiggestDistanceSettingCardsStayWithinTwoChunks() throws Exception {
		Predicate<Vec3> wall = p -> p.x > 1 && p.y < 4.4;
		for (Predicate<Vec3> world : List.<Predicate<Vec3>>of(p -> false, wall)) {
			for (Vec3 at : sing(new Vec3(0.5, 64.6, 0.5), 0, 2, world)) {
				assertTrue(at.length() <= 32, "a card " + at.length() + " blocks off is past a render distance of 2");
			}
		}
	}

	@Test
	void changingLevelDropsEveryCard() throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		try {
			ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, 0.05f, 100f));
			WorldWords words = new WorldWords();
			words.seed(1);
			words.tune(7, 1.2f, 1, 1, 1, true, true, false, 1);
			words.players(false, false);
			Camera camera = new Camera();
			for (int k = 0; k < 40; k++) {
				words.update(0, LINE, k * 0.5f, false, 0f, 0f, camera, null, null, Style.EMPTY, (k + 1) * 50_000_000L);
			}
			Field cardsField = WorldWords.class.getDeclaredField("cards");
			cardsField.setAccessible(true);
			assertFalse(((List<?>) cardsField.get(words)).isEmpty());
			words.clear();
			assertEquals(0, ((List<?>) cardsField.get(words)).size());
		} finally {
			WorldWords.measureHook = null;
			var captured = ScreenLayer.class.getDeclaredField("captured");
			captured.setAccessible(true);
			captured.setBoolean(null, false);
		}
	}
}
