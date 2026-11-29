package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;

import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A flowing line (World words with Flowing line on) when you teleport mid-line: an ender pearl, /tp, a respawn with
 * the words left up. The words already written stay where they were in the world, but the line went on writing its
 * row from where it had got to, so the rest of it came up half way along an empty row in front of you, as if its first
 * words were missing, and the next line went under that one as if under an invisible line.
 */
class WorldFlowTeleportTest {
	private static final long FRAME = 16_000_000L;

	/** A camera you can move, looking south at the horizon. */
	private static final class Eye extends Camera {
		void at(Vec3 pos) {
			setPosition(pos);
		}
	}

	private WorldWords words;
	private final Eye camera = new Eye();
	private long now = 1_000_000_000L;
	private float sung;
	private final String text;

	WorldFlowTeleportTest() {
		StringBuilder t = new StringBuilder();
		for (int w = 0; w < 34; w++) {
			t.append(w == 0 ? "" : " ").append("word").append(w);
		}
		text = t.toString();
		WorldWords.measureHook = s -> s.length() * 4.0;
		WorldWords.buriedHook = pos -> false;
		words = new WorldWords();
		words.seed(12345);
		words.tune(30, 6, 1, 1, 1, true, true, false, 1);
		words.players(false, false);
		camera.at(new Vec3(0, 80, 0));
	}

	@AfterEach
	void reset() {
		WorldWords.measureHook = null;
		WorldWords.buriedHook = null;
	}

	/** One frame: the camera where it is, the line sung on by {@code letters}. */
	private void frame(float letters) {
		sung += letters;
		words.glide(camera.position(), 0, 0, false, now);
		words.update(0, text, sung, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, now);
		now += FRAME;
	}

	/** Sings on until the line being written has {@code pieces} pieces (a word or two each). */
	private WorldWords.Sentence writeTo(int pieces) throws Exception {
		for (int k = 0; k < 400; k++) {
			WorldWords.Sentence s = sentence();
			if (s != null && s.pieces >= pieces) {
				return s;
			}
			frame(1);
		}
		throw new AssertionError("the line never got to " + pieces + " pieces");
	}

	@Test
	void aTeleportMidLineStartsTheRestOfTheLineAtTheStartOfARowWhereYouAre() throws Exception {
		WorldWords.Sentence before = writeTo(4);
		float cursor = before.cursor;
		assertTrue(cursor > before.left + 5, "the row is under way: " + before.left + " to " + cursor);
		// An ender pearl 30 blocks east, then sung on until the next piece is up
		camera.at(new Vec3(30, 80, 0));
		int pieces = before.pieces;
		for (int k = 0; k < 400 && sentence() == before && before.pieces == pieces; k++) {
			frame(1);
		}
		for (int k = 0; k < 400 && sentence() == null; k++) {
			frame(1);
		}
		WorldWords.Sentence after = sentence();
		assertNotSame(before, after, "the line starts over where you are now");
		assertTrue(after.pieces <= 2, "and the piece after the teleport begins it: " + after.pieces + " pieces");
		assertTrue(after.cursor - after.left < cursor - before.left, "it starts at the start of a row, not half way along it");
	}

	@Test
	void aTeleportBetweenLinesLetsTheNextLineStartAfreshInsteadOfUnderTheOldOne() throws Exception {
		writeTo(3);
		// The line ends; in the pause before the next one the old line is the one the next goes under
		words.update(-1, null, 0, true, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, now);
		assertNotNull(field("last"), "the old line is kept for the next line of the verse to go under");
		camera.at(new Vec3(0, 80, 40));
		words.glide(camera.position(), 0, 0, false, now);
		assertNull(field("last"), "after the teleport there is nothing up to go under");
	}

	@Test
	void walkingRidingAndGlidingKeepWritingTheSameLine() throws Exception {
		WorldWords.Sentence before = writeTo(3);
		// Walking (a few blocks a second) and a jump of a few blocks in one frame
		for (int k = 0; k < 30; k++) {
			camera.at(camera.position().add(0.07, 0, 0));
			frame(0);
		}
		camera.at(camera.position().add(3, 0, 0));
		frame(0);
		// Gliding, the words carried along
		for (int k = 0; k < 30; k++) {
			camera.at(camera.position().add(0.5, 0, 0));
			words.glide(camera.position(), 0, 0, true, now);
			words.update(0, text, sung, false, Float.NaN, Float.NaN, camera, null, null, Style.EMPTY, now);
			now += FRAME;
		}
		assertSame(before, sentence(), "still the same line");
		WorldWords.Sentence later = writeTo(before.pieces + 1);
		assertSame(before, later, "and it writes on along its row");
	}

	@Test
	void aTeleportIsAJumpBeyondWhatFlyingCanCover() {
		Vec3 here = new Vec3(0, 80, 0);
		assertTrue(WorldWords.teleported(here, here.add(30, 0, 0), 0.016f), "30 blocks in a frame");
		assertTrue(!WorldWords.teleported(here, here.add(10, 0, 0), 0.016f), "10 blocks in a frame still counts as flying");
		assertTrue(!WorldWords.teleported(here, here.add(60, 0, 0), 1f), "60 blocks after a one second hitch: flying");
		assertTrue(!WorldWords.teleported(null, here, 0.016f), "no frame before");
		assertTrue(!WorldWords.teleported(here, new Vec3(Double.NaN, 80, 0), 0.016f), "a bad position is no teleport");
	}

	private WorldWords.Sentence sentence() throws Exception {
		return (WorldWords.Sentence) field("sentence");
	}

	private Object field(String name) throws Exception {
		Field f = WorldWords.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(words);
	}
}
