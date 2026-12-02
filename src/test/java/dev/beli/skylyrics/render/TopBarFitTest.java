package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The top bar line at every GUI scale and window width: where the sung word lands and that it stays inside the pill. */
class TopBarFitTest {
	/** A fake font: 6 per letter, 12 per wide character (Japanese), 8 for an emoji; combining marks and joiners add nothing. */
	private static float width(String piece, boolean rtl) {
		float w = 0;
		for (int cp : piece.codePoints().toArray()) {
			int t = Character.getType(cp);
			if (t == Character.NON_SPACING_MARK || cp == 0x200D || (cp >= 0x1F3FB && cp <= 0x1F3FF)) {
				continue;
			}
			w += WorldWords.cjk(cp) ? 12 : cp > 0xFFFF ? 8 : 6;
		}
		return w;
	}

	private static final String[] LINES = {
			"I want to hold your hand tonight and never let it go",
			"la la la la la la la la la la la la la la la la la la",
			"君の名前を呼ぶたび 胸が痛い and then some english",
			"שלום עולם אני כאן ואתה שם בלילה הארוך הזה",
			"hello 👍🏽 world 👨‍👩‍👧 café naïve",
			"supercalifragilisticexpialidocious",
	};

	@Test
	void theSungWordIsInViewAndInsideThePillAtEveryScaleAndWindowWidth() {
		for (int scale = 1; scale <= 4; scale++) {
			for (int px = 320; px <= 3840; px += 160) {
				float gui = (float) Math.floor(px / (double) scale);
				TopBarLayout.Fit fit = TopBarLayout.fit(gui, 0, 0);
				float room = TopBarLayout.textRoom(fit.pill());
				float pad = TopBarLayout.highlightPad(4f);
				String at = " at " + px + "px, scale " + scale;
				assertTrue(fit.pill() <= TopBarLayout.PILL_W, "pill is capped" + at);
				for (String line : LINES) {
					LineLayout lay = LineLayout.build(line, 1f, 4f, TopBarFitTest::width);
					for (int cur = 0; cur < lay.size(); cur++) {
						float l = lay.x[cur], r = l + lay.w[cur];
						float shift = TopBarLayout.lineShift(lay.extent, l, r, room, pad);
						assertTrue(shift >= 0 && shift <= Math.max(0, lay.extent + pad - room) + 0.001f, "shift stays on the line" + at);
						float from = l - shift, to = r - shift;
						if (r - l + pad <= room) {
							assertTrue(from >= -0.001f && to + pad <= room + 0.001f, "word " + cur + " of '" + line + "' inside the room" + at + ": " + from + ".." + to + " room " + room);
						} else {
							assertTrue(from >= -0.001f && from <= room, "a too wide word keeps its start in view" + at);
						}
					}
				}
			}
		}
	}

	@Test
	void thereIsRoomForAWordWheneverThePillIsDrawn() {
		for (int scale = 1; scale <= 4; scale++) {
			for (int px = 320; px <= 3840; px += 160) {
				TopBarLayout.Fit fit = TopBarLayout.fit(px / (float) scale, 0, 0);
				assertTrue(TopBarLayout.textRoom(fit.pill()) > 0, "text room at " + px + "px, scale " + scale + ": " + TopBarLayout.textRoom(fit.pill()));
			}
		}
	}

	@Test
	void theSecondOfRepeatedWordsIsTheOneHighlighted() {
		LineLayout lay = LineLayout.build("la la la", 1f, 4f, TopBarFitTest::width);
		// 6 letters: the 2nd "la" starts at letter 2 (a third of the line), the 3rd at letter 4
		assertEquals(0, current(lay, 0f));
		assertEquals(0, current(lay, 0.2f));
		assertEquals(1, current(lay, 0.34f));
		assertEquals(1, current(lay, 0.6f));
		assertEquals(2, current(lay, 0.67f));
		assertEquals(2, current(lay, 1f));
	}

	@Test
	void theSungShareFindsTheRightWordInMixedScripts() {
		// letters count the same way for every script: one per character, a space counts nothing
		for (String line : LINES) {
			LineLayout lay = LineLayout.build(line, 1f, 4f, TopBarFitTest::width);
			int letters = line.replace(" ", "").length();
			int before = 0;
			for (int i = 0; i < lay.size(); i++) {
				// just at the word's first char it is the current word, one char earlier it is not
				float at = before / (float) letters;
				assertEquals(i, current(lay, at + 0.0001f / letters), "word " + i + " of '" + line + "'");
				if (before > 0) {
					assertTrue(current(lay, (before - 0.5f) / letters) < i, "before word " + i + " of '" + line + "'");
				}
				before += lay.texts[i].length();
			}
			assertEquals(letters, before, "every character belongs to a word: '" + line + "'");
		}
	}

	@Test
	void anEmojiWithASkinToneAndAnAccentedWordStayOneWord() {
		LineLayout lay = LineLayout.build("hello 👍🏽 world café", 1f, 4f, TopBarFitTest::width);
		assertEquals(4, lay.size());
		assertEquals("👍🏽", lay.texts[1]);
		assertEquals("café", lay.texts[3]);
	}

	@Test
	void aHebrewLineIsMirroredAndTheSungWordMovesLeftwards() {
		LineLayout lay = LineLayout.build("שלום עולם אני כאן", 1f, 4f, TopBarFitTest::width);
		assertTrue(lay.rtl);
		for (int i = 1; i < lay.size(); i++) {
			assertTrue(lay.x[i] > lay.x[i - 1], "later words sit further from the start edge");
		}
	}

	private static int current(LineLayout lay, float share) {
		int cur = 0;
		for (int i = 0; i < lay.size(); i++) {
			if (lay.sung(i, share)) {
				cur = i;
			}
		}
		return cur;
	}
}
