package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A world change (a portal, a respawn, leaving and joining again, another server) while a line is up: the renderer
 * calls {@code clear()} for the new world. Nothing placed in the old one may be left (the song's title included, which
 * a plain restart of the lines keeps), and the line being sung comes back where you are now, however far that is.
 */
class WorldChangeTest {
	private static final long FRAME = 16_000_000L;

	private static final class Eye extends Camera {
		void at(Vec3 pos) {
			setPosition(pos);
		}
	}

	private final WorldWords words = new WorldWords();
	private final Eye camera = new Eye();
	private long now = 1_000_000_000L;
	private float sung;
	private final String text = "one two three four five six seven eight nine ten eleven twelve";

	WorldChangeTest() {
		WorldWords.measureHook = s -> s.length() * 4.0;
		WorldWords.buriedHook = pos -> false;
		words.seed(777);
		words.tune(30, 6, 1, 1, 1, true, true, false, 1);
		words.players(false, false);
		camera.at(new Vec3(0, 80, 0));
	}

	@AfterEach
	void reset() {
		WorldWords.measureHook = null;
		WorldWords.buriedHook = null;
	}

	private void frame(float letters) {
		sung += letters;
		words.glide(camera.position(), 0, 0, false, now);
		words.update(0, text, sung, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, now);
		now += FRAME;
	}

	@SuppressWarnings("unchecked")
	private List<Object> cards() throws Exception {
		Field f = WorldWords.class.getDeclaredField("cards");
		f.setAccessible(true);
		return (List<Object>) f.get(words);
	}

	private Object sentence() throws Exception {
		Field f = WorldWords.class.getDeclaredField("sentence");
		f.setAccessible(true);
		return f.get(words);
	}

	private static Vec3 posOf(Object card) throws Exception {
		Field f = card.getClass().getDeclaredField("pos");
		f.setAccessible(true);
		return (Vec3) f.get(card);
	}

	@Test
	void leavingAWorldLetsGoOfEveryWordAndTheSongTitleToo() throws Exception {
		words.announce("Song", "Artist", Float.NaN, Float.NaN, camera, null, Style.EMPTY, now);
		for (int k = 0; k < 120; k++) {
			frame(1);
		}
		assertTrue(cards().size() > 2, "words and the title are up: " + cards().size());
		words.clear();
		// Mistake caught: the title (kept over a lyrics change) stayed pinned at the old world's coordinates
		assertEquals(0, cards().size(), "nothing placed in the old world is left");
		assertNull(sentence(), "no line under way from the old world");
	}

	@Test
	void theLineComesBackWhereYouAreInTheNewWorld() throws Exception {
		for (int k = 0; k < 60; k++) {
			frame(1);
		}
		words.clear();
		// A new dimension: far from every old coordinate
		Vec3 far = new Vec3(-48_000, 5, 31_000);
		camera.at(far);
		for (int k = 0; k < 20 && cards().isEmpty(); k++) {
			frame(1);
		}
		assertNotNull(sentence(), "the line being sung is written again");
		assertTrue(cards().size() > 0, "and its words are up");
		for (Object c : cards()) {
			// Mistake caught: a word kept at the old coordinates, or placed at them
			assertTrue(posOf(c).distanceTo(far) < 60, "a word is up here, not back in the old world: " + posOf(c));
		}
	}
}
