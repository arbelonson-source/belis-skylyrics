package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.lyrics.LyricLine;

/** The small romaji line under a line of the Lines layout and an Arc line: when it shows, and that it never overlaps what is near it. */
class RomajiLayoutTest {
	private static final LyricLine WITH = new LyricLine(1000, "あおい", "aoi");
	private static final LyricLine WITHOUT = new LyricLine(1000, "あおい");

	private static SkyLyricsConfig cfg(boolean on, SkyLyricsConfig.Layout layout) {
		SkyLyricsConfig c = new SkyLyricsConfig();
		c.showRomaji = on;
		c.layout = layout;
		return c;
	}

	@Test
	void itShowsOnlyWhenTheSettingIsOnAndTheLineHasRomajiInLinesAndArc() {
		assertTrue(LyricsRenderer.romajiShown(cfg(true, SkyLyricsConfig.Layout.LINES), WITH));
		assertTrue(LyricsRenderer.romajiShown(cfg(true, SkyLyricsConfig.Layout.ARC), WITH));
		assertFalse(LyricsRenderer.romajiShown(cfg(false, SkyLyricsConfig.Layout.LINES), WITH), "setting off");
		assertFalse(LyricsRenderer.romajiShown(cfg(false, SkyLyricsConfig.Layout.ARC), WITH), "setting off");
		assertFalse(LyricsRenderer.romajiShown(cfg(true, SkyLyricsConfig.Layout.LINES), WITHOUT), "no romaji for the line");
		assertFalse(LyricsRenderer.romajiShown(cfg(true, SkyLyricsConfig.Layout.WORLD), WITH), "the World layout is unchanged");
		assertFalse(LyricsRenderer.romajiShown(cfg(true, SkyLyricsConfig.Layout.LINES), new LyricLine(1000, "", "aoi")), "a pause has none");
	}

	@Test
	void theRomajiTakesNoRoomWhenItIsNotThereOrFaded() {
		assertEquals(0, LyricsRenderer.romajiExtra(2, 1, 0));
		assertEquals(0, LyricsRenderer.romajiExtra(0, 1, 1));
		assertTrue(LyricsRenderer.romajiExtra(1, 1, 1) > 0);
		assertTrue(LyricsRenderer.romajiExtra(2, 1, 1) > LyricsRenderer.romajiExtra(1, 1, 1));
		assertTrue(LyricsRenderer.romajiExtra(1, 1, 0.5f) < LyricsRenderer.romajiExtra(1, 1, 1), "it grows in as the line comes to the middle");
	}

	@Test
	void theRomajiIsSmallerThanTheLineItSitsUnder() {
		// one row of romaji, fully in, is shorter than one row of the line
		float rowOfLine = 10f;
		assertTrue(LyricsRenderer.romajiExtra(1, 1, 1) < rowOfLine);
	}

	@Test
	void theRomajiSitsUnderItsLineAndTheNextRowKeepsItsGap() {
		for (int rows = 1; rows <= 3; rows++) {
			for (float share : new float[] {1f, 0.6f, 0.2f}) {
				float scale = 1f, text = 10f, next = 7f;
				float extra = LyricsRenderer.romajiExtra(rows, scale, share);
				// the line's box is its own height and the romaji's, as the stack gets it, with the next line below
				float[] ys = LyricsRenderer.stack(new float[] {0, 1}, new float[] {text + extra, next}, new float[] {-extra / 2, 0});
				float textCentre = ys[0] - extra / 2;
				float romajiHeight = rows * 10f * LyricsRenderer.ROMAJI_SCALE * scale * share;
				float romajiCentre = LyricsRenderer.romajiCentre(ys[0], text + extra, romajiHeight);
				assertEquals(0, textCentre, 1e-4, "the sung line stays where it always sat, on the anchor");
				float textBottom = textCentre + text / 2;
				float romajiTop = romajiCentre - romajiHeight / 2, romajiBottom = romajiCentre + romajiHeight / 2;
				float nextTop = ys[1] - next / 2;
				assertTrue(romajiTop >= textBottom - 1e-4, "under the line, not over it (" + rows + " rows, " + share + ")");
				assertEquals(LyricsRenderer.GAP, nextTop - romajiBottom, 1e-3, "the next row keeps its usual gap below the romaji");
			}
		}
	}

	@Test
	void anArcLinesRomajiIsBelowEveryGroupOfItsWords() {
		float space = 3f;
		float[] widths = new float[14];
		for (int i = 0; i < widths.length; i++) {
			widths[i] = 14 + 5 * (i % 4);
		}
		for (long seed = 0; seed < 500; seed++) {
			List<ArcLayout.Group> groups = ArcLayout.place(widths, new int[] {0, 7}, space, ArcLayout.seed((int) seed, "romaji" + seed), false);
			float top = LyricsRenderer.arcRomajiCentre(groups, widths, space, 1) - 1 * 10f * LyricsRenderer.ARC_ROMAJI_SCALE / 2;
			for (ArcLayout.Group g : groups) {
				float hw = ArcLayout.width(widths, g.from(), g.to(), space) * g.scale() / 2, hh = 4f * g.scale();
				double a = Math.toRadians(g.angle()), c = Math.cos(a), s = Math.sin(a);
				for (float[] p : new float[][] {{-hw, -hh}, {hw, -hh}, {hw, hh}, {-hw, hh}}) {
					double y = g.y() + p[0] * s + p[1] * c;
					assertTrue(y <= top, "seed " + seed + ": a group reaches " + y + " but the romaji starts at " + top);
				}
			}
		}
	}

	@Test
	void moreRowsOfArcRomajiMoveItsMiddleDownAndKeepItsTop() {
		List<ArcLayout.Group> groups = ArcLayout.place(new float[] {20, 20, 20}, new int[] {0}, 3f, 1L, false);
		float one = LyricsRenderer.arcRomajiCentre(groups, new float[] {20, 20, 20}, 3f, 1);
		float two = LyricsRenderer.arcRomajiCentre(groups, new float[] {20, 20, 20}, 3f, 2);
		assertEquals(10f * LyricsRenderer.ARC_ROMAJI_SCALE / 2, two - one, 1e-3);
	}

	@Test
	void whereTheOldAndNewLinesShareASpotTheOldRomajiIsGoneBeforeTheNewOneComesIn() {
		for (Animation animation : Animation.values()) {
			for (boolean stepForward : new boolean[] {true, false}) {
				boolean overlay = LyricsRenderer.changeOverlaps(animation, stepForward);
				for (int i = 0; i <= 100; i++) {
					float p = i / 100f;
					float out = LyricsRenderer.romajiChange(animation, stepForward, true, p);
					float in = LyricsRenderer.romajiChange(animation, stepForward, false, p);
					String at = animation + " step " + stepForward + " p " + p;
					if (overlay) {
						assertEquals(0, out * in, 0, "never both at once: " + at);
					} else {
						assertEquals(1, out, 0, "nothing shares a spot, so nothing is held back: " + at);
						assertEquals(1, in, 0, "nothing shares a spot, so nothing is held back: " + at);
					}
				}
				assertEquals(1, LyricsRenderer.romajiChange(animation, stepForward, true, 0), 0, "the old one starts whole: " + animation);
				assertEquals(1, LyricsRenderer.romajiChange(animation, stepForward, false, 1), 0, "the new one ends whole: " + animation);
				if (overlay) {
					assertEquals(0, LyricsRenderer.romajiChange(animation, stepForward, false, 0), 0, "the new one waits: " + animation);
					assertEquals(0, LyricsRenderer.romajiChange(animation, stepForward, true, 1), 0, "the old one is gone: " + animation);
				}
			}
		}
	}

	@Test
	void theLinesThatShareASpotAreTheCrossfadingAnimationsAndNotTheOnesThatMoveApart() {
		assertTrue(LyricsRenderer.changeOverlaps(Animation.WORDS, true), "the default: the old line fades where the new one comes in");
		assertTrue(LyricsRenderer.changeOverlaps(Animation.FADE, true));
		assertTrue(LyricsRenderer.changeOverlaps(Animation.POP, true));
		assertTrue(LyricsRenderer.changeOverlaps(Animation.RISE, false), "Rise crossfades on a jump");
		assertFalse(LyricsRenderer.changeOverlaps(Animation.RISE, true), "Rise on the next line scrolls one stack, each line with its own romaji");
		assertFalse(LyricsRenderer.changeOverlaps(Animation.SLIDE, true));
		assertFalse(LyricsRenderer.changeOverlaps(Animation.TYPEWRITER, true));
	}
}
