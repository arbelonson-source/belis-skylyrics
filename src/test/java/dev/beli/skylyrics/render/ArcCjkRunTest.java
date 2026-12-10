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
}
