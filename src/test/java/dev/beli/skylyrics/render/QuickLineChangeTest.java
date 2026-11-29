package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Lines shorter than the change-over animation (under 0.45 s in Lines, 0.23 s for an Arc line leaving): the animation
 * is over by the time the next line comes, instead of being cut off half way. Cut off, the Rise stack hopped most of a
 * slot, a fading line vanished at half strength while the one before flashed back to full, and the Words animation's
 * line left drawn whole, so the words it hadn't brought in yet flashed in as it faded. Played frame by frame at 60 fps
 * with made-up lines.
 */
class QuickLineChangeTest {
	private static final long FRAME_NS = 1_000_000_000L / 60;

	/** Eight made-up lines {@code gapMs} apart from 10 s, then a long one. */
	private static Lyrics quick(long gapMs) {
		List<LyricLine> lines = new ArrayList<>();
		for (int k = 0; k < 8; k++) {
			lines.add(new LyricLine(10_000 + k * gapMs, "quick made up line number " + k));
		}
		lines.add(new LyricLine(10_000 + 8 * gapMs + 4_000, "a long last made up line"));
		return new Lyrics(lines, true, false);
	}

	/** One frame of the Lines layout: the line being sung, the one before it and how far the change-over to it is. */
	private record Frame(int index, int previous, float p) {}

	/** Plays the lyrics (lyrics time, which runs ahead of the song) from 9.9 s for {@code frames} frames. */
	private static List<Frame> play(Lyrics lyrics, int frames, long animNs) {
		LineClock clock = new LineClock();
		List<Frame> out = new ArrayList<>();
		for (int f = 0; f < frames; f++) {
			long now = 1_000_000_000L + f * FRAME_NS;
			long time = 9_900 + f * 1000L / 60;
			int index = lyrics.indexAt(time);
			clock.frame(true, false, index, now, LyricsRenderer.ANIM_NS);
			float p = LyricsRenderer.changeProgress(now - clock.changedAt(), LyricsRenderer.untilNextMs(lyrics, index, time), animNs);
			out.add(new Frame(index, clock.previous(), p));
		}
		return out;
	}

	/** Where line {@code line}'s middle sits in the Rise stack round {@code center}, slid down {@code shift} slots (rows 10 tall), or NaN. */
	private static float y(Lyrics lyrics, int center, float shift, int line) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		float[] r = new float[5];
		int n = 0, at = -1;
		for (int i = center - 2; i <= center + 2; i++) { // as the Lines layout's arrangement does
			float slot = (i - center) + shift;
			if (slot <= -2 || slot >= 2 || LyricsRenderer.slotAlpha(cfg, slot) <= 0.01f || !LyricsRenderer.hasSlot(lyrics, i)) {
				continue;
			}
			if (i == line) {
				at = n;
			}
			r[n++] = slot;
		}
		if (at < 0) {
			return Float.NaN;
		}
		float[] heights = new float[n];
		Arrays.fill(heights, 10);
		return LyricsRenderer.stack(Arrays.copyOf(r, n), heights)[at];
	}

	@Test
	void theRiseStackGlidesThroughQuickLinesWithoutAHop() {
		for (long gap : new long[] {150, 200, 250, 300}) {
			Lyrics lyrics = quick(gap);
			List<Frame> frames = play(lyrics, (int) ((8 * gap + 400) * 60 / 1000), LyricsRenderer.ANIM_NS);
			for (int line = 0; line < 8; line++) {
				float last = Float.NaN;
				for (int f = 0; f < frames.size(); f++) {
					Frame fr = frames.get(f);
					boolean step = fr.index() == fr.previous() + 1;
					float yNow = y(lyrics, fr.index(), step ? LyricsRenderer.riseShift(fr.p()) : 0, line);
					// Two slots are 15 apart; a frame of a 0.15 s rise moves a line at most about 2.5
					if (!Float.isNaN(last) && !Float.isNaN(yNow)) {
						assertTrue(Math.abs(yNow - last) < 5,
								gap + " ms lines: line " + line + " hopped from " + last + " to " + yNow + " at frame " + f);
					}
					last = yNow;
				}
			}
		}
	}

	@Test
	void aFadingLineNeitherVanishesNorFlashesBackAtAQuickChange() {
		for (long gap : new long[] {150, 200, 300, 400}) {
			Lyrics lyrics = quick(gap);
			List<Frame> frames = play(lyrics, (int) ((8 * gap + 400) * 60 / 1000), LyricsRenderer.ANIM_NS);
			for (int line = 0; line < 8; line++) {
				float last = Float.NaN;
				for (int f = 0; f < frames.size(); f++) {
					Frame fr = frames.get(f);
					float e = LyricsRenderer.easeInOut(fr.p());
					// The Fade animation: the new line comes up as the one before it goes
					float alpha = line == fr.index() ? e : line == fr.previous() && fr.p() < 1 ? 1 - e : 0;
					if (!Float.isNaN(last)) {
						assertTrue(Math.abs(alpha - last) < 0.3f,
								gap + " ms lines: line " + line + " went from " + last + " to " + alpha + " at frame " + f);
					}
					last = alpha;
				}
			}
		}
	}

	@Test
	void anArcLineHasLeftBeforeTheLineAfterItIsOver() {
		for (long gap : new long[] {120, 150, 200}) {
			Lyrics lyrics = quick(gap);
			List<Frame> frames = play(lyrics, (int) ((8 * gap + 400) * 60 / 1000), LyricsRenderer.ARC_LEAVE_NS);
			for (int f = 1; f < frames.size(); f++) {
				Frame was = frames.get(f - 1), fr = frames.get(f);
				if (fr.index() != was.index() && was.previous() != was.index() && was.previous() >= 0) {
					// The line leaving last frame is dropped now: it must be (nearly) gone already
					float shown = 1 - was.p();
					assertTrue(shown < 0.2f, gap + " ms lines: line " + was.previous() + " cut off at " + shown + " at frame " + f);
				}
			}
		}
	}

	@Test
	void aQuickLinesWordsAreAllInBeforeTheNextLine() {
		for (int words : new int[] {3, 6, 10, 15, 20}) {
			for (float line : new float[] {0.12f, 0.2f, 0.35f, 0.5f, 0.8f}) {
				// The last frame before the next line comes
				float wordsT = LyricsRenderer.wordsClock(line - FRAME_NS / 1e9f, words, line);
				for (int w = 0; w < words; w++) {
					assertEquals(1f, LyricsRenderer.wordShown(wordsT, w, words), 1e-3f,
							"word " + w + " of " + words + " in a " + line + " s line");
				}
				// Arc without word timing
				float since = LyricsRenderer.paced(line - FRAME_NS / 1e9f, LyricsRenderer.arcReveal(words), line);
				for (int w = 0; w < words; w++) {
					assertEquals(1f, LyricsRenderer.arcUntimedShown(since, w), 1e-3f,
							"Arc word " + w + " of " + words + " in a " + line + " s line");
				}
			}
		}
	}

	@Test
	void aLineLongerThanTheAnimationIsAnimatedAsBefore() {
		long anim = LyricsRenderer.ANIM_NS;
		for (long since = 0; since <= anim + 100_000_000L; since += 25_000_000L) {
			float before = Math.min(1, since / (float) anim);
			assertEquals(before, LyricsRenderer.changeProgress(since, 2_000, anim), 1e-6f);
			assertEquals(before, LyricsRenderer.changeProgress(since, 450, anim), 1e-6f);
			assertEquals(before, LyricsRenderer.changeProgress(since, Long.MAX_VALUE, anim), 1e-6f, "the last line");
		}
		for (float since = 0; since < 3; since += 0.05f) {
			assertEquals(since - 0.06f, LyricsRenderer.wordsClock(since, 12, 5f), 1e-6f);
			assertEquals(since - 0.06f, LyricsRenderer.wordsClock(since, 12, Float.POSITIVE_INFINITY), 1e-6f);
			assertEquals(since, LyricsRenderer.paced(since, LyricsRenderer.arcReveal(12), 4f), 1e-6f);
		}
		assertEquals(Long.MAX_VALUE, LyricsRenderer.untilNextMs(quick(200), 8, 50_000), "nothing after the last line");
		assertEquals(150, LyricsRenderer.untilNextMs(quick(200), -1, 9_850), "the wait before the first line");
	}
}
