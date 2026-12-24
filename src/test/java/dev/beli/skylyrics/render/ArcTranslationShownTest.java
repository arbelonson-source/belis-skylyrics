package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * In Arc, a joined "original / translation" line brings its translation in while the line is still up, fully in before the
 * line starts to leave, even when the lines run back to back and the original is sung over the whole line. A line with time
 * to spare still brings it in once the original has been sung.
 */
class ArcTranslationShownTest {
	/**
	 * Made-up words, every 4 s; the originals (each over the slowest-singing cap of a 4 s slot, so sung to the line's end)
	 * use none of the translation's letters (K, y, z, j, u, x). The last pair has 10 s, longer than its original takes.
	 */
	private static final String LRC = """
			[00:08.00]Hello world over there
			[00:08.00]Kyzzy jux
			[00:12.00]There we wander on
			[00:12.00]Kyzzy jux
			[00:16.00]Hello
			[00:16.00]Kyzzy jux
			[00:26.00]Done
			""";

	@TempDir
	Path dir;

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
	}

	private static long constant(String name) throws Exception {
		return (long) RendererRig.staticField(LyricsRenderer.class, name);
	}

	/** How long after its time an Arc word is fully in, in song time with the lead (the clock the line leaves by). */
	private static long fullyInAfter() throws Exception {
		return LyricsRenderer.LEAD_MS + constant("ARC_WORD_DELAY_MS") + constant("ARC_WORD_FADE_MS");
	}

	/** The strongest alpha each letter was drawn with, front text only (no glow or depth copies). */
	private static final class Alphas implements LyricsRenderer.Canvas {
		final Map<Integer, Integer> alpha = new HashMap<>();

		@Override
		public void push(float x, float y, float scale, float angle) {
		}

		@Override
		public void pop() {
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			if (behind != 0) {
				return;
			}
			int a = argb >>> 24;
			seq.accept((i, style, cp) -> {
				alpha.merge(cp, a, Math::max);
				return true;
			});
		}
	}

	/** The translation's time, worked out the way Arc does, for every joined line of the song. */
	@Test
	void everyTranslationIsFullyInBeforeItsLineLeaves() throws Exception {
		Lyrics lyrics = LrcParser.parseSynced(LRC);
		for (int i = 0; i < 2; i++) {
			LyricLine line = lyrics.get(i);
			int sung = LyricsRenderer.sungCodePoints(line);
			int translation = line.text().indexOf('K');
			assertEquals(lyrics.lineEnd(i), lyrics.sungEnd(i), "line " + i + " is sung to its end");
			long at = LyricsRenderer.arcWordAt(translation, sung, line.timeMs(), lyrics.sungEnd(i), lyrics.lineEnd(i));
			// The line starts to leave when the song time with the lead reaches the next stamp
			assertTrue(at + fullyInAfter() <= lyrics.lineEnd(i),
					"line " + i + ": translation due at " + at + ", fully in at " + (at + fullyInAfter()) + " but the line leaves at " + lyrics.lineEnd(i));
			// The original's first words are timed as before; its last ones, sung in the line's last moments, come in by the
			// same time as the translation, so they too are fully in before the line leaves
			assertEquals(LyricsRenderer.arcWordAt(6, sung, line.timeMs(), lyrics.sungEnd(i)),
					LyricsRenderer.arcWordAt(6, sung, line.timeMs(), lyrics.sungEnd(i), lyrics.lineEnd(i)));
			assertEquals(at, LyricsRenderer.arcWordAt(sung - 1, sung, line.timeMs(), lyrics.sungEnd(i), lyrics.lineEnd(i)));
		}
		// The line with time to spare brings it in once its original is sung, as before
		LyricLine slow = lyrics.get(2);
		int sung = LyricsRenderer.sungCodePoints(slow);
		assertTrue(lyrics.sungEnd(2) + fullyInAfter() < lyrics.lineEnd(2));
		assertEquals(lyrics.sungEnd(2), LyricsRenderer.arcWordAt(slow.text().indexOf('K'), sung, slow.timeMs(), lyrics.sungEnd(2), lyrics.lineEnd(2)));
		// A line too short to fade a word in has its translation at its start, never before
		assertEquals(1_000, LyricsRenderer.arcWordAt(8, 5, 1_000, 1_300, 1_300));
	}

	/** Played through in the Arc layout: the translation is drawn in full on the last frame before the line leaves. */
	@Test
	void arcDrawsTheTranslationWhileTheLineIsUp() throws Exception {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.ARC;
		cfg.karaoke = true;
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			Alphas alphas = new Alphas();
			rig.canvas = alphas;
			rig.daylight(0);
			rig.show(LrcParser.parseSynced(LRC));
			// Song time with the lead, a frame at a time: the line at 8 s is on show until 12 s
			for (long t = 8_000; t < 11_990; t += 16) {
				rig.frame(t);
			}
			alphas.alpha.clear();
			rig.frame(11_999);
			int original = alphas.alpha.getOrDefault((int) 'H', 0);
			assertTrue(original > 200, "the original is drawn in full: " + alphas.alpha);
			for (int cp : "Kyzjux".codePoints().toArray()) {
				int a = alphas.alpha.getOrDefault(cp, 0);
				assertTrue(a >= original - 2, "the translation's " + Character.toString(cp) + " is drawn at " + a + " of " + original
						+ " just before the line leaves at 12000 (sungEnd 12000)");
			}
		}
	}

	/** A line with time to spare: the translation is not out while the original is sung, and is in soon after. */
	@Test
	void aSlowLineStillBringsItsTranslationAfterTheOriginal() throws Exception {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.ARC;
		cfg.karaoke = true;
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			Alphas alphas = new Alphas();
			rig.canvas = alphas;
			rig.daylight(0);
			Lyrics lyrics = LrcParser.parseSynced(LRC);
			rig.show(lyrics);
			long sungEnd = lyrics.sungEnd(2);
			long wordClock = LyricsRenderer.LEAD_MS + constant("ARC_WORD_DELAY_MS");
			long t = 16_000;
			for (; t < sungEnd + wordClock - 50; t += 16) {
				rig.frame(t);
			}
			alphas.alpha.clear();
			rig.frame(t);
			assertTrue(alphas.alpha.getOrDefault((int) 'H', 0) > 200, "the original is out: " + alphas.alpha);
			assertEquals(0, alphas.alpha.getOrDefault((int) 'K', 0), "the translation waits for the original to be sung");
			for (; t < sungEnd + fullyInAfter() + 20; t += 16) {
				rig.frame(t);
			}
			alphas.alpha.clear();
			rig.frame(t);
			assertTrue(alphas.alpha.getOrDefault((int) 'K', 0) >= alphas.alpha.getOrDefault((int) 'H', 0) - 2,
					"the translation is in once the original is sung: " + alphas.alpha);
		}
	}
}
