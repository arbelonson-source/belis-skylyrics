package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** A Japanese or Chinese run in the Arc layout reads as one piece of text bent along each row, not as loose pieces. */
class ArcCjkRunTest {
	private static final float CHAR = 9f, SPACE = 4f;
	// Made-up lines
	private static final String JAPANESE = "夜明け前の静かな街角で、小さな紙の舟を水に浮かべたら、「また会えるよね」と笑った君の横顔を、今もずっと覚えている。";
	private static final String CHINESE = "在天亮之前安静的街角，我把一只小小的纸船放进水里，你笑着说「我们一定还会再见面的」，那张侧脸我到现在也一直记得。";

	private static float[] widths(List<String> words) {
		float[] w = new float[words.size()];
		for (int i = 0; i < w.length; i++) {
			w[i] = words.get(i).codePointCount(0, words.get(i).length()) * CHAR;
		}
		return w;
	}

	@Test
	void longRunsAreContinuousAlongTheirRows() {
		for (String line : List.of(JAPANESE, CHINESE)) {
			LyricsRenderer.ArcWords split = LyricsRenderer.arcWords(line);
			float[] w = widths(split.words());
			boolean[] pause = new boolean[w.length];
			for (int i = 0; i < w.length; i++) {
				pause[i] = LyricsRenderer.endsWithPause(split.words().get(i));
			}
			for (long seed = 0; seed < 50; seed++) {
				int[] rows = ArcLayout.rows(w, pause, split.tight());
				List<ArcLayout.Group> groups = ArcLayout.place(w, rows, SPACE, seed, false, split.tight());
				assertTrue(rows.length > 2, "a long line takes rows");
				for (int r = 0; r < rows.length; r++) {
					int from = rows[r], to = r + 1 < rows.length ? rows[r + 1] : w.length;
					float across = ArcLayout.width(w, split.tight(), from, to, ArcLayout.GAP);
					assertTrue(across <= ArcLayout.ROW_WIDTH + CHAR, "row " + r + " is " + across);
				}
				int row = 0;
				float bend = 0; // how sharply the row's characters lie on its curve, the same all along it
				for (int k = 0; k < groups.size(); k++) {
					ArcLayout.Group g = groups.get(k);
					assertEquals(1f, g.scale(), 1e-6f, "one size all through");
					while (row + 1 < rows.length && g.from() >= rows[row + 1]) {
						row++;
					}
					if (k == 0 || groups.get(k - 1).from() < rows[row]) {
						continue;
					}
					ArcLayout.Group before = groups.get(k - 1);
					float gap = g.x() - before.x() - (ArcLayout.width(w, before.from(), before.to(), 0) + ArcLayout.width(w, g.from(), g.to(), 0)) / 2;
					assertEquals(0f, gap, 1e-3f, "no gap inside a run, before word " + g.from() + " of " + line);
					if (k < 2 || groups.get(k - 2).from() < rows[row]) {
						bend = Float.NaN;
						continue;
					}
					// Three neighbours: on one smooth curve (a parabola) they bend the same everywhere, with no step off it
					ArcLayout.Group first = groups.get(k - 2);
					float left = (before.y() - first.y()) / (before.x() - first.x());
					float right = (g.y() - before.y()) / (g.x() - before.x());
					float here = (left - right) / (g.x() - first.x());
					if (Float.isNaN(bend)) {
						bend = here;
					}
					assertTrue(here > 0, "the ends rise");
					assertEquals(bend, here, 1e-5f, "no step off the curve at word " + before.from() + " of " + line);
					float along = (left * (g.x() - before.x()) + right * (before.x() - first.x())) / (g.x() - first.x());
					float turn = Math.clamp((float) Math.toDegrees(Math.atan(along)), -ArcLayout.ROLL_LIMIT, ArcLayout.ROLL_LIMIT);
					assertEquals(turn, before.angle(), 0.05f, "the turn follows the curve at word " + before.from());
				}
			}
		}
	}

	@Test
	void rowsNeverStartOrEndWhereTheyMayNot() {
		for (String line : List.of(JAPANESE, CHINESE, "ずっとちょっとまって！ラーメンを「いっしょ」にたべようよ、きゃっとわらったあの日。")) {
			LyricsRenderer.ArcWords split = LyricsRenderer.arcWords(line);
			assertEquals(line, String.join("", split.words()));
			for (String word : split.words()) {
				assertTrue("、。」！ーっゃゅょ".indexOf(word.charAt(0)) < 0, "a row could start with " + word);
				assertTrue("「".indexOf(word.charAt(word.length() - 1)) < 0, "a row could end with " + word);
			}
		}
	}

	@Test
	void theKaraokeHighlightCoversAPhraseOfARun() {
		LyricsRenderer.ArcWords split = LyricsRenderer.arcWords("青い風、遠い声 big sky");
		boolean[] pause = new boolean[split.words().size()];
		for (int i = 0; i < pause.length; i++) {
			pause[i] = LyricsRenderer.endsWithPause(split.words().get(i));
		}
		// 青 い 風、 | 遠 い 声 | big | sky
		assertArrayEquals(new int[] {3, 3, 3, 6, 6, 6, 7, 8}, LyricsRenderer.phraseEnds(split.tight(), pause));
	}

	/** Spaced text is placed exactly where it always was: this number was taken from the layout before runs were joined. */
	@Test
	void spacedTextIsPlacedAsBefore() {
		Random random = new Random(25);
		long digest = 0;
		for (int line = 0; line < 400; line++) {
			int n = 1 + random.nextInt(line % 20 == 0 ? 200 : 24);
			float[] w = new float[n];
			boolean[] pause = new boolean[n];
			for (int i = 0; i < n; i++) {
				w[i] = 4 + random.nextInt(60);
				pause[i] = random.nextInt(5) == 0;
			}
			float room = line % 3 == 0 ? 40 + random.nextInt(120) : Float.POSITIVE_INFINITY;
			for (ArcLayout.Group g : ArcLayout.fit(w, pause, new boolean[n], SPACE, line, ArcLayout.straight(n, line % 7 == 0), room)) {
				digest = digest * 31 + g.from() * 1009L + g.to();
				for (float v : new float[] {g.x(), g.y(), g.angle(), g.scale()}) {
					digest = digest * 31 + Math.round(v * 100.0);
				}
				for (float v : g.wordX()) {
					digest = digest * 31 + Math.round(v * 100.0);
				}
			}
		}
		assertEquals(-3824350106177873308L, digest);
	}

	/** A line of English and Chinese: only the Chinese runs are joined, and each of their characters is its own group. */
	@Test
	void onlyNeighbouringCharactersOfARunAreJoinedInAMixedLine() {
		LyricsRenderer.ArcWords split = LyricsRenderer.arcWords("big sky 我爱你 hello 世界 you and 他们好");
		float[] w = widths(split.words());
		boolean[] tight = split.tight();
		for (boolean rtl : new boolean[] {false, true}) {
			for (long seed = 0; seed < 100; seed++) {
				int[] rows = ArcLayout.rows(w, new boolean[w.length], tight);
				List<ArcLayout.Group> groups = new java.util.ArrayList<>(ArcLayout.place(w, rows, SPACE, seed, rtl, tight));
				for (ArcLayout.Group g : groups) {
					for (int i = g.from(); i < g.to(); i++) {
						if (tight[i] || i > 0 && tight[i - 1]) {
							assertEquals(1, g.to() - g.from(), "a character of a run grouped with others, seed " + seed);
						}
					}
				}
				for (int r = 0; r < rows.length; r++) {
					int from = rows[r], to = r + 1 < rows.length ? rows[r + 1] : w.length;
					List<ArcLayout.Group> row = new java.util.ArrayList<>(groups.stream().filter(g -> g.from() >= from && g.from() < to).toList());
					row.sort(java.util.Comparator.comparingDouble(ArcLayout.Group::x));
					for (int k = 1; k < row.size(); k++) {
						ArcLayout.Group a = row.get(k - 1), b = row.get(k);
						ArcLayout.Group first = a.from() < b.from() ? a : b, second = first == a ? b : a;
						assertGap(w, a, b, first.to() == second.from() && tight[first.to() - 1]);
					}
				}
			}
		}
	}

	/** Screen neighbours that aren't next to each other in the line keep a space, even when one of them is in a run. */
	@Test
	void aRunCharacterIsNotGluedToAWordItDoesNotRunInto() {
		float[] w = {CHAR, CHAR, 30};
		for (long seed = 0; seed < 20; seed++) {
			List<ArcLayout.Group> groups = new java.util.ArrayList<>(
					ArcLayout.place(w, new int[] {0}, SPACE, seed, new boolean[] {true, false, false}, new int[] {0, 2, 1}));
			groups.sort(java.util.Comparator.comparingDouble(ArcLayout.Group::x));
			assertEquals(3, groups.size());
			assertEquals(2, groups.get(1).from(), "the English word stands between them");
			assertGap(w, groups.get(0), groups.get(1), false);
		}
	}

	private static void assertGap(float[] w, ArcLayout.Group a, ArcLayout.Group b, boolean joined) {
		float gap = b.x() - a.x() - (ArcLayout.width(w, a.from(), a.to(), SPACE) * a.scale() + ArcLayout.width(w, b.from(), b.to(), SPACE) * b.scale()) / 2;
		if (joined) {
			assertEquals(0f, gap, 1e-3f, "joined before word " + b.from());
		} else {
			assertTrue(gap > 1, "a space between words " + a.from() + " and " + b.from() + ": " + gap);
		}
	}
}
