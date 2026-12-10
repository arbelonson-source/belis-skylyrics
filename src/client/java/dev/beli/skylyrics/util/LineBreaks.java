package dev.beli.skylyrics.util;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Where a line of text may be cut to fit a width. Spaced languages break at spaces only, as ever. Japanese and Chinese
 * have no spaces and Korean words can be longer than a row, so a word with such characters in it that does not fit what
 * is left of a row is cut where the Unicode line-break rules allow: between characters, never before 、。」）！？ー・ or a small kana,
 * never after 「（, and a Latin word or a number inside the run stays whole.
 */
public final class LineBreaks {
	private LineBreaks() {
	}

	/** True for text with Han, Hiragana, Katakana or Hangul letters, or the CJK and full-width punctuation around them. */
	public static boolean hasCjk(String text) {
		return text.codePoints().anyMatch(LineBreaks::cjk);
	}

	static boolean cjk(int cp) {
		if (cp >= 0x3000 && cp <= 0x303F || cp >= 0xFF00 && cp <= 0xFFEF) {
			return true;
		}
		Character.UnicodeScript script = Character.UnicodeScript.of(cp);
		return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
				|| script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL;
	}

	/** True for a word with Han, Hiragana or Katakana in it: text written without spaces, which fills its rows. */
	static boolean fillsRows(String word) {
		return word.codePoints().anyMatch(cp -> {
			Character.UnicodeScript script = Character.UnicodeScript.of(cp);
			return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
					|| script == Character.UnicodeScript.KATAKANA;
		});
	}

	/** A word cut into the pieces between the places a row may break; a word with no CJK in it comes back whole. */
	public static List<String> pieces(String word) {
		if (!hasCjk(word)) {
			return List.of(word);
		}
		java.util.Set<Integer> whole = new java.util.HashSet<>(); // cuts that keep a letter with its accents and an emoji whole
		BreakIterator chars = BreakIterator.getCharacterInstance();
		chars.setText(word);
		for (int b = chars.first(); b != BreakIterator.DONE; b = chars.next()) {
			whole.add(b);
		}
		List<String> out = new ArrayList<>();
		BreakIterator it = BreakIterator.getLineInstance(java.util.Locale.ROOT);
		it.setText(word);
		int from = 0;
		for (int to = it.next(); to != BreakIterator.DONE; to = it.next()) {
			if (whole.contains(to)) {
				out.add(word.substring(from, to));
				from = to;
			}
		}
		return out;
	}

	/**
	 * {@code text} in rows no wider than {@code maxW} by {@code width} (a piece alone wider than that is cut between
	 * characters as a last resort). A word with CJK in it fills what is left of a row and goes on to the next: for any
	 * other text, Korean words that fit a row included, this gives what splitting at spaces always gave.
	 */
	public static List<String> wrap(String text, int maxW, ToIntFunction<String> width) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			// Chinese and Japanese run on without spaces, so a long run fills what is left of a row. Korean puts spaces
			// between words, so a Korean word that fits a row of its own moves there whole, as words do in menus.
			List<String> pieces = fillsRows(word) || width.applyAsInt(word) > maxW ? fit(word, maxW, width) : List.of(word);
			for (int i = 0; i < pieces.size(); i++) {
				String piece = pieces.get(i);
				String next = line.isEmpty() ? piece : line + (i == 0 ? " " : "") + piece;
				if (width.applyAsInt(next) > maxW && !line.isEmpty()) {
					out.add(line.toString());
					line = new StringBuilder(piece);
				} else {
					line = new StringBuilder(next);
				}
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}

	/** Marks that may not start a row, and the ones that may not end one: used only when a piece is wider than a whole row and has to be cut. */
	private static final String NOT_AT_START = "、。，．」』）］｝〕】〉》！？：；ー・…ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ,.!?)]}";
	private static final String NOT_AT_END = "「『（［｛〔【〈《([{";

	/** The word's pieces; any piece of a CJK word that is wider than a row is cut between whole characters, keeping the marks above where they belong when it can. */
	private static List<String> fit(String word, int maxW, ToIntFunction<String> width) {
		List<String> pieces = pieces(word);
		if (!hasCjk(word)) {
			return pieces; // a long word with no CJK: left whole, as spaced languages always were
		}
		List<String> out = new ArrayList<>();
		for (String piece : pieces) {
			String rest = piece;
			while (width.applyAsInt(rest) > maxW && rest.length() > 1) {
				String head = TextCut.prefix(rest, s -> width.applyAsInt(s) <= maxW);
				if (head.isEmpty()) {
					head = TextCut.head(rest);
				}
				// move the cut back past a mark that may not start the next row or end this one
				BreakIterator chars = BreakIterator.getCharacterInstance();
				chars.setText(rest);
				int cut = head.length();
				for (int at = cut; at > 0 && at < rest.length(); at = chars.preceding(at)) {
					if (NOT_AT_START.indexOf(rest.charAt(at)) < 0 && NOT_AT_END.indexOf(rest.charAt(at - 1)) < 0) {
						cut = at;
						break;
					}
				}
				head = rest.substring(0, cut);
				out.add(head);
				rest = rest.substring(head.length());
			}
			if (!rest.isEmpty()) {
				out.add(rest);
			}
		}
		return out;
	}
}
