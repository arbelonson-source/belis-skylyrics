package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * World layout while the lyrics are hidden (F1, Hide in caves, a screen open...): no word is placed, so no block is
 * looked up, and showing the lyrics again puts up the same words of the line being sung as a run that never hid, with
 * none left over from a line that ended while they were hidden. Those words come up a few a frame
 * ({@link WorldWords#RETURN_STEP}), so for a frame or two only the oldest of them are up yet.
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

	/** The words drawn, up and not on their way out, oldest first. */
	private static List<String> standing(WorldWords words) throws ReflectiveOperationException {
		List<String> out = new ArrayList<>();
		for (Object c : (List<?>) field(words, "cards")) {
			if (shown(c)) {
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

	/** Whether a card is a word drawn, up and not on their way out (one placed while catching up waits undrawn). */
	private static boolean shown(Object c) throws ReflectiveOperationException {
		return (long) field(c, "goneAt") < 0 && (long) field(c, "cutAt") < 0 && !(boolean) field(c, "title")
				&& !(boolean) field(c, "waiting");
	}

	/** Where the words drawn, up and not on their way out, are, oldest first. */
	private static List<Vec3> places(WorldWords words) throws ReflectiveOperationException {
		List<Vec3> out = new ArrayList<>();
		for (Object c : (List<?>) field(words, "cards")) {
			if (shown(c)) {
				out.add((Vec3) field(c, "pos"));
			}
		}
		return out;
	}

	/** Every card there now, to tell the ones placed next frame by. */
	private static java.util.Set<Object> cards(WorldWords words) throws ReflectiveOperationException {
		java.util.Set<Object> out = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		out.addAll((List<?>) field(words, "cards"));
		return out;
	}

	/** How many cards there are now that weren't {@code before}: the ones placed this frame. */
	private static int placedSince(WorldWords words, java.util.Set<Object> before) throws ReflectiveOperationException {
		int n = 0;
		for (Object c : (List<?>) field(words, "cards")) {
			if (!before.contains(c)) {
				n++;
			}
		}
		return n;
	}

	/** Frames after showing again by which every word due is up, at the most words these tests owe on return. */
	private static final int CAUGHT_UP = 4;

	/**
	 * On a shown frame, {@code shownFor} frames in a row: the words up are the same as a never-hidden run's once caught
	 * up, and before that the oldest of them, in the same order (the rest are still to come up).
	 */
	private static void caughtUp(String what, List<String> seen, List<String> hid, int shownFor) {
		if (shownFor >= CAUGHT_UP) {
			assertEquals(seen, hid, what + ": the same words are up as in a never-hidden run");
		} else {
			assertTrue(hid.size() <= seen.size() && seen.subList(0, hid.size()).equals(hid),
					what + ", catching up: the oldest of a never-hidden run's words, in order: " + hid + " of " + seen);
		}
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
		int shownFor = 0;
		for (int k = 0; k <= 60; k++) {
			frame(seen, camera, k);
			hid.visible(k < 12 || k > 44);
			shownFor = k < 12 || k > 44 ? shownFor + 1 : 0;
			frame(hid, camera, k);
			if (k == 44) {
				// Still hidden, well into the second line: the old code had placed the second line's words by now
				assertTrue(all(hid).isEmpty(), "frame 44, still hidden: no word of the second line placed while hidden, "
						+ "and the first line's have faded out: " + all(hid));
			}
			if (k >= 45) {
				caughtUp("frame " + k, standing(seen), standing(hid), shownFor);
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
					int shownFor = 0;
					for (int k = 0; k < frames; k++) {
						sing.at(seen, camera, k);
						hid.visible(!hidden.test(k));
						sing.at(hid, camera, k);
						shownFor = hidden.test(k) ? 0 : shownFor + 1;
						if (!hidden.test(k)) {
							caughtUp(mode + ", frame " + k, standing(seen), standing(hid), shownFor);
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
	void showingAgainPlacesAFewWordsAFrameInTheSameOrderAndSpots() throws Exception {
		// A Flowing line kept whole, hidden for most of it (F1, a screen): on return its eleven words due are placed a few
		// a frame instead of all in one frame (each placing looks up blocks, 0.05-0.5 ms a word), in the order and spots of
		// a run that never hid, and come up together within a few frames. The line starts over on a new row meanwhile:
		// the row it left, all cleared already in the never-hidden run, is never drawn
		Sing sing = line(LONG, 0, 1.5f, false);
		Camera camera = new Camera();
		WorldWords seen = words(true, true, 7);
		WorldWords hid = words(true, true, 7);
		int most = 0, behind = 0;
		for (int k = 0; k < 60; k++) {
			sing.at(seen, camera, k);
			hid.visible(k >= 40);
			java.util.Set<Object> before = cards(hid);
			sing.at(hid, camera, k);
			if (k >= 40) {
				int placed = placedSince(hid, before);
				assertTrue(placed <= WorldWords.RETURN_STEP, "frame " + k + ": at most " + WorldWords.RETURN_STEP
						+ " words placed in a frame on return, not " + placed);
				most = Math.max(most, placed);
				caughtUp("frame " + k, standing(seen), standing(hid), k - 39);
				if (!standing(seen).equals(standing(hid))) {
					behind++;
				} else if (k - 40 == behind) {
					// The frame they come up: all arrive together now (fade in, slide), not part way through from when placed
					for (Object c : (List<?>) field(hid, "cards")) {
						if (shown(c)) {
							assertEquals((k + 1) * FRAME, (long) field(c, "born"), "frame " + k + ": a word arrives as it comes up");
							assertTrue((boolean) field(c, "flashes"), "frame " + k + ": the words coming up together flash together");
						}
					}
				}
			}
		}
		assertEquals(WorldWords.RETURN_STEP, most, "the words owed come up a full step a frame");
		assertTrue(behind > 0, "eleven words owed take more than one frame");
		List<Vec3> want = places(seen), got = places(hid);
		assertEquals(want.size(), got.size());
		for (int i = 0; i < want.size(); i++) {
			assertTrue(want.get(i).distanceTo(got.get(i)) < 1e-3, "word " + i + " in the same spot as a never-hidden run's: "
					+ got.get(i) + " vs " + want.get(i));
		}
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

	@Test
	void wordsOwedThatLeaveBeforeTheyComeUpAreNeverDrawn() throws Exception {
		// Shown again (F1 off, a screen closed) one frame before the line moves on or ends: half the words owed are placed,
		// undrawn, then the line lets them go. They must not come up now just to fade out (a stale line flashing up)
		Sing nextLine = WorldWordsHiddenTest::frame;
		Sing lineEnds = (words, camera, k) -> words.update(0, FIRST, Math.min(FIRST.length(), k * 2.5f), k >= 20, 0f, 0f,
				camera, null, null, Style.EMPTY, (k + 1) * FRAME);
		for (Sing sing : List.of(nextLine, lineEnds)) {
			String what = sing == nextLine ? "the next line starts" : "the line ends";
			for (boolean flow : new boolean[] {false, true}) {
				Camera camera = new Camera();
				WorldWords hid = words(flow, true, 7);
				java.util.Set<Object> seenUp = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
				for (int k = 0; k < 30; k++) {
					hid.visible(k >= 19);
					sing.at(hid, camera, k);
					for (Object c : (List<?>) field(hid, "cards")) {
						if ((boolean) field(c, "waiting")) {
							continue;
						}
						if (shown(c)) {
							seenUp.add(c);
						} else {
							int[] cps = ((LyricsRenderer.Display) field(c, "display")).cps();
							assertTrue(seenUp.contains(c), what + " (Flow " + flow + "), frame " + k + ": \""
									+ new String(cps, 0, cps.length) + "\" is drawn for the first time already on its way out");
						}
					}
				}
			}
		}
	}
}
