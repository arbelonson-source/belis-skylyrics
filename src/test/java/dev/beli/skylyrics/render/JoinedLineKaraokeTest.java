package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A line joined from two lines with the same stamp, "original / translation", is sung as its original: the word timing
 * of every layout (World, Lines, Arc, the top bar) and the slowest-singing cap go by the original alone, so it is lit over
 * the whole line's time and the translation is never swept or thrown into the world as if sung.
 */
class JoinedLineKaraokeTest {
	/**
	 * Made-up words. The original's letters (H, e, l, o, w, r, d) and the translation's (K, y, z, j, u, x) are in no
	 * other line, to tell them apart when drawn.
	 */
	private static final String LRC = "[00:10.00]Hello world\n[00:10.00]Kyzzy jux\n[00:14.00]Snap it\n[00:20.00]Snap it again\n";
	private static final String ORIGINAL = "Hello world";

	@TempDir
	Path dir;

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
	}

	private static Lyrics joined() {
		return LrcParser.parseSynced(LRC);
	}

	private static int cps(String s) {
		return s.codePointCount(0, s.length());
	}

	@Test
	void theJoinedLineKeepsWhereItsOriginalEnds() {
		LyricLine line = joined().get(0);
		assertEquals(ORIGINAL + " / Kyzzy jux", line.text());
		assertEquals(ORIGINAL, line.sungText());
		assertEquals(ORIGINAL.length(), line.sungLength());
	}

	@Test
	void aLineWithoutATranslationIsSungWhole() {
		LyricLine line = joined().get(1);
		assertEquals("Snap it", line.sungText());
		assertEquals(line.text().length(), line.sungLength());
		assertEquals(line, new LyricLine(line.timeMs(), line.text()), "a plain line is the same as before");
		// A romaji matched in keeps the split
		Lyrics withRomaji = LrcParser.withRomaji(joined(), "[00:10.00]Haro waarudo\n");
		assertEquals(ORIGINAL, withRomaji.get(0).sungText());
	}

	/** The slowest-singing cap counts the original's letters: 11 of them, not the 22 of the whole joined text. */
	@Test
	void slowestSingingCountsTheOriginalOnly() {
		Lyrics lyrics = joined();
		long slowest = 10_000 + 1_000 + 220L * cps(ORIGINAL);
		assertEquals(slowest, lyrics.sungEnd(0));
	}

	/** World throws the original's words as they are sung, over the line's time; the translation is not thrown as if sung. */
	@Test
	void worldThrowsTheOriginalOverTheWholeLine() {
		Lyrics lyrics = joined();
		String text = LyricsRenderer.worldText(lyrics.get(0));
		assertEquals(ORIGINAL, text);
		int total = cps(text);
		float sung = LyricsRenderer.sungChars(lyrics, 0, 10_150 + 2_000, total);
		assertTrue(sung <= total, "two seconds into a four-second line: " + sung + " of " + total);
		assertTrue(sung > 0.4f * total && sung < 0.8f * total, "about half the original is out: " + sung + " of " + total);
		// Its last word is out before the next line takes over
		assertTrue(LyricsRenderer.sungChars(lyrics, 0, 14_000 - 10, total) >= total);
	}

	/** Arc brings the original's words in over the line's time, and the translation's together once it has been sung. */
	@Test
	void arcTimesTheOriginalAndBringsTheTranslationAfter() {
		int sung = cps(ORIGINAL);
		assertEquals(10_000, LyricsRenderer.arcWordAt(0, sung, 10_000, 13_420));
		assertEquals(10_000 + 3_420 * 6 / 11, LyricsRenderer.arcWordAt(6, sung, 10_000, 13_420), "\"world\" halfway through");
		assertEquals(13_420, LyricsRenderer.arcWordAt(12, sung, 10_000, 13_420), "the \"/\" at the end");
		assertEquals(13_420, LyricsRenderer.arcWordAt(14, sung, 10_000, 13_420), "the translation at the end");
		// A whole line is timed by letters as before
		assertEquals(10_000 + 4_000 * 5 / 10, LyricsRenderer.arcWordAt(5, 10, 10_000, 14_000));
	}

	/** The top bar colours the original over the whole line, and never the " / " or the translation. */
	@Test
	void theBarSweepsTheOriginalOnly() {
		Lyrics lyrics = joined();
		LyricLine line = lyrics.get(0);
		LineLayout layout = LineLayout.build(line.text(), 1, 1, (s, rtl) -> s.length() * 6f);
		int letters = LineLayout.letters(line.text());
		assertEquals("/", layout.texts[2].strip(), "words: Hello, world, /, Kyzzy, jux");
		float half = NowPlayingHud.barSung(line, letters, 0.5f);
		assertTrue(layout.sung(0, half) && !layout.sung(2, half), "halfway: in the original");
		float end = NowPlayingHud.barSung(line, letters, 1f);
		assertTrue(layout.sung(1, end), "at the end the original's last word is coloured");
		assertFalse(layout.sung(2, end), "the \" / \" is not");
		assertFalse(layout.sung(3, end), "the translation is not");
		assertNotEquals(-1, NowPlayingHud.sungLetters(end, letters), "the line is never coloured whole");
		// A plain line is coloured as before
		LyricLine plain = lyrics.get(1);
		assertEquals(0.37f, NowPlayingHud.barSung(plain, LineLayout.letters(plain.text()), 0.37f));
		assertEquals(1f, NowPlayingHud.barSung(plain, LineLayout.letters(plain.text()), 1f));
	}

	/** The face colour of each letter drawn at highlight, by letter: the Lines layout's karaoke fill. */
	private static final class Colours implements LyricsRenderer.Canvas {
		final Map<Integer, Integer> face = new HashMap<>();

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
			seq.accept((i, style, cp) -> {
				TextColor c = style.getColor();
				face.put(cp, c == null ? -1 : c.getValue());
				return true;
			});
		}
	}

	/** Lines lights the original over the line's time; at its end the translation is as unlit as when the line came in. */
	@Test
	void linesLightTheOriginalNotTheTranslation() throws Exception {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.LINES;
		cfg.animation = SkyLyricsConfig.Animation.FADE;
		cfg.karaoke = true;
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			Colours colours = new Colours();
			rig.canvas = colours;
			rig.daylight(0);
			rig.show(joined());
			long start = 10_000 + LyricsRenderer.LEAD_MS;
			// Settle the change-over to the line first
			for (int f = 0; f < 60; f++) {
				rig.frame(start);
			}
			colours.face.clear();
			rig.frame(start);
			Map<Integer, Integer> before = new HashMap<>(colours.face);
			assertTrue(before.containsKey((int) 'K') && before.containsKey((int) 'H'), "the joined line is drawn: " + before.keySet());
			// Near the end of the line's time, still on it
			colours.face.clear();
			rig.frame(14_000 - 10);
			Map<Integer, Integer> after = new HashMap<>(colours.face);
			assertNotEquals(before.get((int) 'w'), after.get((int) 'w'), "the original's last word is lit");
			assertNotEquals(before.get((int) 'H'), after.get((int) 'H'), "the original's first word is lit");
			for (int cp : "Hlrd".codePoints().toArray()) {
				assertNotEquals(before.get(cp), after.get(cp), "lit: " + Character.toString(cp));
			}
			for (int cp : "Kyzjux/".codePoints().toArray()) {
				assertEquals(before.get(cp), after.get(cp), "not lit: " + Character.toString(cp));
			}
		}
	}
}
