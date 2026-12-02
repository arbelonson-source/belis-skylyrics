package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Wherever a lyric is cut into pieces (words, characters, rows), a mark must stay with its letter. */
class GraphemeSplitTest {
	/** Thai with vowel and tone marks, Devanagari with matras and a virama, emoji with a skin tone, a family, a flag, a letter with a combining accent. */
	private static final List<String> SAMPLES = List.of("ภาษาไทย", "ที่นี่", "नमस्ते", "👍🏽", "👨‍👩‍👧", "🇮🇱", "é");

	private static Set<Integer> boundaries(String text) {
		Set<Integer> out = new HashSet<>();
		BreakIterator it = BreakIterator.getCharacterInstance();
		it.setText(text);
		out.add(0);
		for (int b = it.next(); b != BreakIterator.DONE; b = it.next()) {
			out.add(b);
		}
		return out;
	}

	/** Every piece starts where a character starts, and the pieces (spaces aside) add up to the text. */
	private static void assertWhole(String text, List<String> pieces, String what) {
		String joined = String.join("", pieces);
		assertEquals(text.replace(" ", ""), joined.replace(" ", ""), what + " lost or changed text");
		// Walk the original, matching each piece in order, and check each cut falls on a character boundary
		Set<Integer> ok = boundaries(text);
		int at = 0;
		for (String piece : pieces) {
			while (at < text.length() && text.charAt(at) == ' ' && !piece.startsWith(" ")) {
				at++;
			}
			assertTrue(text.startsWith(piece, at), what + ": " + piece + " is not next in " + text);
			assertTrue(ok.contains(at), what + ": a cut at " + at + " in " + text + " splits a character");
			at += piece.length();
			assertTrue(ok.contains(at), what + ": a cut at " + at + " in " + text + " splits a character");
		}
	}

	private static List<String> lines(String sample) {
		return List.of(sample, "你好" + sample, sample + "吗", "你好" + sample + "吗", "你好 " + sample + " 吗", sample + " " + sample, "你好、" + sample + "。");
	}

	@Test
	void arcWordsKeepMarksWithTheirLetter() {
		for (String sample : SAMPLES) {
			for (String line : lines(sample)) {
				assertWhole(line, LyricsRenderer.arcWords(line).words(), "arcWords");
			}
		}
	}

	@Test
	void topBarPiecesKeepMarksWithTheirLetter() {
		for (String sample : SAMPLES) {
			for (String line : lines(sample)) {
				List<String> pieces = new ArrayList<>();
				TopBarWords.split(line).forEach(p -> pieces.add(p.text()));
				assertWhole(line, pieces, "TopBarWords.split");
			}
		}
	}

	@Test
	void worldChunksKeepMarksWithTheirLetter() {
		for (String sample : SAMPLES) {
			for (String line : lines(sample)) {
				int[] cps = line.codePoints().toArray();
				List<String> pieces = new ArrayList<>();
				for (int[] c : WorldWords.chunks(line)) {
					pieces.add(new String(cps, c[0], c[1] - c[0]));
				}
				assertWhole(line, pieces, "WorldWords.chunks");
			}
		}
	}

	@Test
	void breakPointsKeepMarksWithTheirLetter() {
		for (String sample : SAMPLES) {
			for (String word : List.of(sample, "你好" + sample + "吗")) {
				assertWhole(word, LyricsRenderer.breakPoints(word), "breakPoints");
			}
		}
	}

	@Test
	void wrappedRowsKeepMarksWithTheirLetter() {
		for (String sample : SAMPLES) {
			String line = (sample + " ").repeat(8) + "你好" + sample + "吗你好" + sample;
			// Every code point 10 wide: rows of about 4 code points, so cuts land everywhere
			for (float room : new float[] {25, 35, 45, 60}) {
				List<String> rows = LyricsRenderer.wrap(s -> s.codePointCount(0, s.length()) * 10.0, line, room);
				assertWhole(line, rows, "wrap at " + room);
			}
		}
	}

	@Test
	void wordRanksOnlyChangeBetweenCharacters() {
		for (String sample : SAMPLES) {
			for (String line : lines(sample)) {
				int[] rank = LyricsRenderer.computeWordRanks(line);
				Set<Integer> ok = boundaries(line);
				for (int i = 1; i < rank.length; i++) {
					if (rank[i] != rank[i - 1]) {
						assertTrue(ok.contains(line.offsetByCodePoints(0, i)), "a word starts inside a character at code point " + i + " of " + line);
					}
				}
			}
		}
	}

	@Test
	void rightToLeftRowsKeepNiqqudAfterItsLetter() {
		// "שָׁלוֹם": shin, qamats, shin dot, lamed, vav, holam, final mem. Reversing the row for drawing must not put a mark before its letter.
		String row = "שָׁלוֹם";
		for (boolean rtl : new boolean[] {true, false}) {
			LyricsRenderer.Display d = LyricsRenderer.Display.of(row, rtl);
			for (int v = 0; v < d.cps().length; v++) {
				if (Character.getType(d.cps()[v]) == Character.NON_SPACING_MARK) {
					assertTrue(v > 0 && d.logical()[v - 1] == d.logical()[v] - 1, "mark at " + v + " (rtl " + rtl + ") is not right after its letter: " + java.util.Arrays.toString(d.logical()));
				}
			}
		}
	}
}
