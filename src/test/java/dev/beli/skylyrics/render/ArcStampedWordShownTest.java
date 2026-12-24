package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * In Arc, a word an enhanced LRC file stamps in the last moments of a back-to-back line (or even after the next line's stamp)
 * is fully in before the line leaves, instead of only showing as the line fades out; so is a stamped line's translation.
 * Made-up words; the words checked use letters no other word on show uses.
 */
class ArcStampedWordShownTest {
	@TempDir
	Path dir;

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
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

	/**
	 * Plays {@code lrc} in Arc a frame at a time (song time with the lead) up to the last frame before the first line leaves
	 * at {@code leavesAt}, and checks every letter of {@code word} is drawn as strongly as the line's first letter there.
	 */
	private void shownBeforeLeaving(String lrc, long from, long leavesAt, char first, String word) throws Exception {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.ARC;
		cfg.karaoke = true;
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			Alphas alphas = new Alphas();
			rig.canvas = alphas;
			rig.daylight(0);
			Lyrics lyrics = LrcParser.parseSynced(lrc);
			assertTrue(lyrics.wordTimed(0), "the line is timed by its word stamps");
			assertEquals(leavesAt, lyrics.lineEnd(0));
			rig.show(lyrics);
			for (long t = from; t < leavesAt - 10; t += 16) {
				rig.frame(t);
			}
			alphas.alpha.clear();
			rig.frame(leavesAt - 1);
			int original = alphas.alpha.getOrDefault((int) first, 0);
			assertTrue(original > 200, "the line's first word is drawn in full: " + alphas.alpha);
			for (int cp : word.codePoints().toArray()) {
				int a = alphas.alpha.getOrDefault(cp, 0);
				assertTrue(a >= original - 2, "\"" + word + "\"'s " + Character.toString(cp) + " is drawn at " + a + " of " + original
						+ " just before the line leaves at " + leavesAt);
			}
		}
	}

	/** The last word stamped 0.3 s before the next line: before word stamps, its letter count timed it well before that. */
	@Test
	void aLastWordStampedLateIsFullyInBeforeTheLineLeaves() throws Exception {
		shownBeforeLeaving("""
				[00:10.00]<00:10.00>Hold <00:10.40>on <00:10.80>and <00:11.70>jump
				[00:12.00]Ever after
				""", 10_000, 12_000, 'H', "jump");
	}

	/** A last word stamped after the next line starts (within the slack a file may have) still shows before the line leaves. */
	@Test
	void aWordStampedPastTheNextLineStillShows() throws Exception {
		shownBeforeLeaving("""
				[00:20.00]<00:20.00>Wait <00:22.40>jump
				[00:22.00]Ever after
				""", 20_000, 22_000, 'W', "jump");
	}

	/** A stamped original sung to its line's end, with a translation: the translation is fully in before the line leaves. */
	@Test
	void aStampedLinesTranslationIsFullyInBeforeTheLineLeaves() throws Exception {
		shownBeforeLeaving("""
				[00:08.00]<00:08.00>Over <00:09.00>the <00:10.00>water
				[00:08.00]Kyzzy jux
				[00:12.00]Done
				""", 8_000, 12_000, 'O', "Kyzjux");
	}

	/** A word with time to spare keeps its own stamp: not out while its line is still on the words before it. */
	@Test
	void aWordWithTimeToSpareKeepsItsStamp() throws Exception {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.ARC;
		cfg.karaoke = true;
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			Alphas alphas = new Alphas();
			rig.canvas = alphas;
			rig.daylight(0);
			rig.show(LrcParser.parseSynced("""
					[00:10.00]<00:10.00>Hold <00:10.40>on <00:12.00>jump
					[00:16.00]Ever after
					"""));
			long t = 10_000;
			for (; t < 12_000; t += 16) {
				rig.frame(t);
			}
			alphas.alpha.clear();
			rig.frame(t);
			int original = alphas.alpha.getOrDefault((int) 'H', 0);
			assertTrue(original > 200, "the first word is out: " + alphas.alpha);
			// At most shown faintly ahead of its time, as the next word is
			assertTrue(alphas.alpha.getOrDefault((int) 'j', 0) < original * 0.7f, "\"jump\" waits for its stamp at 12.00: " + alphas.alpha);
		}
	}
}
