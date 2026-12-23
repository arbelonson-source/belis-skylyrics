package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * World layout while the lyrics are hidden (F1, Hide in caves, a screen open...): no word is placed, so no block is
 * looked up, and showing the lyrics again puts up the same words of the line being sung as a run that never hid, with
 * none left over from a line that ended while they were hidden.
 */
class WorldWordsHiddenTest {
	private static final long FRAME = 100_000_000L;
	/** Made-up lines, never real lyrics. */
	private static final String FIRST = "paper lanterns drift over quiet water";
	private static final String SECOND = "seven small boats come home before the rain";

	private int lookups;

	@AfterEach
	void reset() {
		WorldWords.measureHook = null;
		WorldWords.buriedHook = null;
	}

	private WorldWords words(boolean flow, boolean hold, int maxCards) {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords.buriedHook = pos -> {
			lookups++;
			return false;
		};
		WorldWords words = new WorldWords();
		words.seed(4242);
		words.tune(maxCards, 1.2f, 1, 1, 1, flow, hold, false, 1);
		words.players(false, false);
		return words;
	}

	/** Frame {@code k}: the first line is sung over frames 0-19, the second from frame 20 on. */
	private static void frame(WorldWords words, Camera camera, int k) {
		boolean first = k < 20;
		String text = first ? FIRST : SECOND;
		float sung = first ? k * 2.5f : (k - 20) * 1.2f;
		words.update(first ? 0 : 1, text, sung, false, 0f, 0f, camera, null, null, Style.EMPTY, (k + 1) * FRAME);
	}

	/** The words up and not on their way out, oldest first. */
	private static List<String> standing(WorldWords words) throws ReflectiveOperationException {
		List<String> out = new ArrayList<>();
		for (Object c : (List<?>) field(words, "cards")) {
			if ((long) field(c, "goneAt") < 0 && (long) field(c, "cutAt") < 0 && !(boolean) field(c, "title")) {
				int[] cps = ((LyricsRenderer.Display) field(c, "display")).cps();
				out.add(new String(cps, 0, cps.length));
			}
		}
		return out;
	}

	/** Every word card still there, leaving ones too. */
	private static List<String> all(WorldWords words) throws ReflectiveOperationException {
		List<String> out = new ArrayList<>();
		for (Object c : (List<?>) field(words, "cards")) {
			int[] cps = ((LyricsRenderer.Display) field(c, "display")).cps();
			out.add(new String(cps, 0, cps.length));
		}
		return out;
	}

	private static Object field(Object o, String name) throws ReflectiveOperationException {
		Class<?> type = o.getClass();
		java.lang.reflect.Field f = type.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	@Test
	void noBlockIsLookedUpAndNoWordPlacedWhileHidden() throws Exception {
		WorldWords words = words(false, true, 7);
		Camera camera = new Camera();
		words.visible(false);
		for (int k = 0; k < 40; k++) {
			frame(words, camera, k);
		}
		assertEquals(0, lookups, "no block looked up while the words are hidden");
		assertTrue(all(words).isEmpty(), "no word placed while hidden: " + all(words));
		words.visible(true);
		frame(words, camera, 40);
		assertTrue(lookups > 0, "showing them again places words, which looks at the blocks");
	}

	@Test
	void showingAgainPutsUpWhatANeverHiddenRunShows() throws Exception {
		same(false, true, 7);
	}

	@Test
	void showingAgainWithFewCardsKeepsOnlyTheNewest() throws Exception {
		same(false, true, 3);
	}

	@Test
	void showingAgainWhenEachWordLetsTheLastGoPutsUpOnlyTheLatest() throws Exception {
		same(false, false, 7);
	}

	@Test
	void showingAgainAFlowingLineKeptWholePutsUpAllOfIt() throws Exception {
		same(true, true, 7);
	}

	/** Hidden from frame 12 (mid first line) to frame 44 (well into the second): the words up then match a never-hidden run. */
	private void same(boolean flow, boolean hold, int maxCards) throws Exception {
		Camera camera = new Camera();
		WorldWords seen = words(flow, hold, maxCards);
		WorldWords hid = words(flow, hold, maxCards);
		for (int k = 0; k <= 60; k++) {
			frame(seen, camera, k);
			hid.visible(k < 12 || k > 44);
			frame(hid, camera, k);
			if (k == 44) {
				assertTrue(all(hid).isEmpty(), "the first line's words left while hidden, none waits to flash: " + all(hid));
			}
			if (k >= 45) {
				assertEquals(standing(seen), standing(hid), "frame " + k + ": the same words are up as in a never-hidden run");
				for (String w : all(hid)) {
					assertFalse(FIRST.contains(w) && !SECOND.contains(w), "frame " + k + ": no word of the ended line: " + w);
				}
			}
		}
		assertFalse(standing(hid).isEmpty(), "the second line's words are up");
	}
}
