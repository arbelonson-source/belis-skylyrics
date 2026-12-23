package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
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
	/** A longer made-up line, for hiding and showing again inside one line. */
	private static final String LONG = "little copper bells ring softly while the morning fog rolls across green hills";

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
				// Still hidden, well into the second line: the old code had placed the second line's words by now
				assertTrue(all(hid).isEmpty(), "frame 44, still hidden: no word of the second line placed while hidden, "
						+ "and the first line's have faded out: " + all(hid));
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

	/** Sings frame {@code k} of a run into {@code words}. */
	private interface Sing {
		void at(WorldWords words, Camera camera, int k);
	}

	/** One line (index 0), {@code from} letters sung at frame 0 and {@code perFrame} more each frame. */
	private static Sing line(String text, float from, float perFrame, boolean over) {
		return (words, camera, k) -> words.update(0, text, Math.min(text.length(), from + k * perFrame), over, 0f, 0f, camera,
				null, null, Style.EMPTY, (k + 1) * FRAME);
	}

	/**
	 * Runs the same lyrics twice in every Flow and Hold mode and with 7, 3 and 1 words at once, once never hidden and
	 * once hidden on the frames {@code hidden} picks: on every shown frame the same words must be up in both.
	 */
	private void matchesNeverHidden(String what, Sing sing, int frames, IntPredicate hidden) throws Exception {
		for (boolean flow : new boolean[] {false, true}) {
			for (boolean hold : new boolean[] {true, false}) {
				for (int maxCards : new int[] {7, 3, 1}) {
					String mode = what + " (Flow " + (flow ? "on" : "off") + ", Hold " + (hold ? "on" : "off") + ", " + maxCards + " words)";
					Camera camera = new Camera();
					WorldWords seen = words(flow, hold, maxCards);
					WorldWords hid = words(flow, hold, maxCards);
					for (int k = 0; k < frames; k++) {
						sing.at(seen, camera, k);
						hid.visible(!hidden.test(k));
						sing.at(hid, camera, k);
						if (!hidden.test(k)) {
							assertEquals(standing(seen), standing(hid), mode + ", frame " + k + ": the same words are up as in a never-hidden run");
						}
					}
				}
			}
		}
	}

	@Test
	void lyricsArrivingMidLineCatchUpTheSameWhetherTheirFirstFrameIsHiddenOrNot() throws Exception {
		// The lyrics fade in from nothing, so their first frame counts as hidden on a fast machine or at a low opacity:
		// that must not decide how many of the line's words pop up at once
		Sing midLine = line(SECOND, 30, 1.5f, false);
		matchesNeverHidden("first frame hidden", midLine, 20, k -> k == 0);
		matchesNeverHidden("first four frames hidden", midLine, 20, k -> k < 4);
		// Hidden at the end of one line and shown again just as the next turns up half sung (a seek): the same
		Sing seek = (words, camera, k) -> {
			if (k < 10) {
				words.update(0, FIRST, k * 2.5f, false, 0f, 0f, camera, null, null, Style.EMPTY, (k + 1) * FRAME);
			} else {
				words.update(1, SECOND, 30 + (k - 10) * 1.5f, false, 0f, 0f, camera, null, null, Style.EMPTY, (k + 1) * FRAME);
			}
		};
		matchesNeverHidden("hidden until a half-sung line turns up", seek, 30, k -> k >= 5 && k < 10);
		// The words of a line that arrives half sung catch up by CATCH_UP, as on main, not by the card limit
		WorldWords hid = words(false, true, 7);
		Camera camera = new Camera();
		hid.visible(false);
		midLine.at(hid, camera, 0);
		hid.visible(true);
		midLine.at(hid, camera, 1);
		assertEquals(WorldWords.CATCH_UP, standing(hid).size(), "a half-sung line first seen hidden: " + standing(hid));
	}

	@Test
	void aLineAlreadyOverWhenTheLyricsArriveHiddenPutsUpNothing() throws Exception {
		matchesNeverHidden("an ended line, first frame hidden", line(SECOND, SECOND.length(), 0, true), 10, k -> k == 0);
	}

	@Test
	void hidingAndShowingInsideOneLineMatchesANeverHiddenRun() throws Exception {
		matchesNeverHidden("hidden for frames 9-24 of one line", line(LONG, 0, 1.5f, false), 60, k -> k >= 9 && k <= 24);
	}

	@Test
	void flickeringEveryOtherFrameMatchesANeverHiddenRun() throws Exception {
		matchesNeverHidden("hidden every other frame of one line", line(LONG, 0, 1.5f, false), 60, k -> k % 2 == 1);
		matchesNeverHidden("hidden every other frame across a line change", WorldWordsHiddenTest::frame, 60, k -> k % 2 == 1);
	}

	@Test
	void flickerPlacesNoWordTwice() throws Exception {
		// Hide in caves flipping at a cave mouth: a word already up is never placed again (each placing looks up blocks)
		Camera camera = new Camera();
		Sing sing = line(LONG, 0, 1.5f, false);
		for (boolean flow : new boolean[] {false, true}) {
			for (boolean hold : new boolean[] {true, false}) {
				WorldWords hid = words(flow, hold, 7);
				for (int k = 0; k < 60; k++) {
					hid.visible(k % 2 == 0);
					sing.at(hid, camera, k);
					List<String> up = all(hid);
					assertEquals(up.size(), up.stream().distinct().count(), "Flow " + flow + ", Hold " + hold + ", frame " + k
							+ ": every word placed once (the line repeats none): " + up);
				}
			}
		}
	}
}
