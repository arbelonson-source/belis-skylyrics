package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

/**
 * The search boxes (settings and song library) while you type: the letters must not move when the blinking "_" comes
 * and goes. In Hebrew or Arabic the "_" used to be part of the text, and the right-to-left reorder put it in front of
 * the letters, so the whole query jumped one "_" to the right and back twice a second.
 */
class SearchCaretTest {
	private static final int X = 100;
	private static final String[] RIGHT_TO_LEFT = {"שלום", "שלום עולם", "מצב 2", "שיר abc", "مرحبا"};
	private static final String[] LEFT_TO_RIGHT = {"lyrics", "glow colour", "x 2"};
	/** Read left to right in an English game (its first letter is), right to left in a Hebrew one (it has Hebrew in it). */
	private static final String MIXED = "abc שלום";

	private static List<String> queries(String[] some, boolean withMixed) {
		List<String> all = new ArrayList<>(List.of(some));
		if (withMixed) {
			all.add(MIXED);
		}
		return all;
	}

	/** A stand-in font: 6 wide, a space 4 (only the places are compared, so real widths don't matter here). */
	private static int advance(int cp) {
		return cp == ' ' ? 4 : 6;
	}

	private static int width(FormattedCharSequence text) {
		int[] w = {0};
		text.accept((i, style, cp) -> {
			w[0] += advance(cp);
			return true;
		});
		return w[0];
	}

	/** The game in a right-to-left language (Hebrew, Arabic) or a left-to-right one, laying text out as the game does. */
	private static final class Game implements AutoCloseable {
		private final Language before = Language.getInstance();

		Game(boolean rtl) {
			Language.inject(new Language() {
				@Override
				public String getOrDefault(String key, String fallback) {
					return fallback;
				}

				@Override
				public boolean has(String key) {
					return false;
				}

				@Override
				public boolean isDefaultRightToLeft() {
					return rtl;
				}

				@Override
				public FormattedCharSequence getVisualOrder(FormattedText text) {
					return FormattedBidiReorder.reorder(text, rtl);
				}
			});
		}

		@Override
		public void close() {
			Language.inject(before);
		}
	}

	/** Every letter one frame of the box draws, left to right, as "x:letter". */
	private static List<String> frame(String shown, boolean typing, boolean blinkOn) {
		List<String> out = new ArrayList<>();
		for (SearchLine.Piece piece : SearchLine.pieces(shown, X, typing, blinkOn, SearchCaretTest::width)) {
			out.addAll(glyphs(piece.text(), piece.x()));
		}
		return out;
	}

	private static List<String> glyphs(FormattedCharSequence text, int x) {
		List<String> out = new ArrayList<>();
		int[] at = {x};
		text.accept((i, style, cp) -> {
			out.add(at[0] + ":" + Character.toString(cp));
			at[0] += advance(cp);
			return true;
		});
		return out;
	}

	private static List<String> withoutCaret(List<String> glyphs) {
		return glyphs.stream().filter(g -> !g.endsWith(":_")).toList();
	}

	private static int caretX(List<String> glyphs) {
		List<String> carets = glyphs.stream().filter(g -> g.endsWith(":_")).toList();
		assertEquals(1, carets.size(), "one \"_\" in " + glyphs);
		return Integer.parseInt(carets.get(0).substring(0, carets.get(0).indexOf(':')));
	}

	private static String game(boolean rtlGame) {
		return rtlGame ? "a Hebrew game" : "an English game";
	}

	@Test
	void aRightToLeftQueryStaysPutWhileTheCursorBlinks() {
		for (boolean rtlGame : new boolean[] {false, true}) {
			try (Game ignored = new Game(rtlGame)) {
				for (String query : queries(RIGHT_TO_LEFT, rtlGame)) {
					List<String> on = frame(query, true, true);
					List<String> off = frame(query, true, false);
					assertEquals(withoutCaret(on), off, "\"" + query + "\" in " + game(rtlGame) + ": the letters moved when the \"_\" blinked");
					// Right-to-left text grows to the left: that is where the "_" is, in front of the reading end
					int caret = caretX(on);
					for (String g : off) {
						int x = Integer.parseInt(g.substring(0, g.indexOf(':')));
						assertTrue(caret < x, "\"" + query + "\" in " + game(rtlGame) + ": the \"_\" at " + caret + " is not left of " + g);
					}
				}
			}
		}
	}

	@Test
	void aLeftToRightQueryLooksExactlyAsBefore() {
		for (boolean rtlGame : new boolean[] {false, true}) {
			try (Game ignored = new Game(rtlGame)) {
				for (String query : queries(LEFT_TO_RIGHT, !rtlGame)) {
					// Before: the query with the "_" on its end, drawn as one text at the box's left edge
					assertEquals(glyphs(Ui.visual(query + "_"), X), frame(query, true, true), "\"" + query + "\" in " + game(rtlGame));
					assertEquals(glyphs(Ui.visual(query), X), frame(query, true, false), "\"" + query + "\" in " + game(rtlGame));
					// The "_" on the end of a left-to-right line leaves the letters where they were
					assertEquals(frame(query, true, false), withoutCaret(frame(query, true, true)), "\"" + query + "\" in " + game(rtlGame));
				}
			}
		}
	}

	@Test
	void anEmptyBoxShowsTheCursorAtItsLeftEdge() {
		for (boolean rtlGame : new boolean[] {false, true}) {
			try (Game ignored = new Game(rtlGame)) {
				assertEquals(List.of(X + ":_"), frame("", true, true), game(rtlGame));
				assertEquals(List.of(), frame("", true, false), game(rtlGame));
			}
		}
	}

	@Test
	void aBoxYouAreNotTypingInHasNoCursorAndStaysWhereItWas() {
		for (boolean rtlGame : new boolean[] {false, true}) {
			try (Game ignored = new Game(rtlGame)) {
				for (String shown : new String[] {"חיפוש", "Search songs", "שלום", "lyrics"}) {
					List<String> drawn = frame(shown, false, true);
					assertEquals(glyphs(Ui.visual(shown), X), drawn, "\"" + shown + "\" in " + game(rtlGame));
					assertEquals(drawn, frame(shown, false, false), "\"" + shown + "\" in " + game(rtlGame));
					assertFalse(drawn.stream().anyMatch(g -> g.endsWith(":_")), "a \"_\" in a box nobody types in: " + drawn);
				}
			}
		}
	}
}
