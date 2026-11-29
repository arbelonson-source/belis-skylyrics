package dev.beli.skylyrics.gui;

import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.util.FormattedCharSequence;

/**
 * The text line of a search box (settings and song library): what is typed and the blinking "_", as drawn. The "_" is
 * drawn on its own: as part of the text, right-to-left text (Hebrew, Arabic) was laid out again with it, which put it in
 * front of the letters and moved the whole query one "_" to the right and back twice a second.
 */
final class SearchLine {
	private static final String CARET = "_";

	private SearchLine() {
	}

	/** One piece of the line: text in the order it is drawn ({@link Ui#visual}) and the x it starts at. */
	record Piece(int x, FormattedCharSequence text) {
	}

	/**
	 * The pieces to draw for {@code shown} starting at {@code x}, with the "_" when {@code typing} and the blink is on.
	 * Right-to-left text grows to the left, so there the "_" is at its left end, and while you type the text keeps the
	 * "_"'s room on its left even when the "_" blinks off. Left-to-right text is drawn exactly as before, the "_" on its
	 * end in one piece: a "_" after a left-to-right line never changes how the line is laid out, and one piece keeps
	 * the "_" where the letters' own widths end (a measured width is rounded up to a whole pixel).
	 * {@code width} measures drawn text ({@code font::width}).
	 */
	static List<Piece> pieces(String shown, int x, boolean typing, boolean blinkOn, ToIntFunction<FormattedCharSequence> width) {
		if (!typing) {
			return List.of(new Piece(x, Ui.visual(shown)));
		}
		if (!Ui.paragraphRtl(shown)) {
			return List.of(new Piece(x, Ui.visual(blinkOn ? shown + CARET : shown)));
		}
		FormattedCharSequence caret = Ui.visual(CARET);
		Piece text = new Piece(x + width.applyAsInt(caret), Ui.visual(shown));
		return blinkOn ? List.of(new Piece(x, caret), text) : List.of(text);
	}
}
