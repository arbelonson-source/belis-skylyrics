package dev.beli.skylyrics.util;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Cuts text on whole characters as people see them, never inside an emoji or a letter with its accents. */
public final class TextCut {
	private TextCut() {
	}

	/** Every index where a cut keeps whole characters together, from 0 to the length. */
	private static List<Integer> boundaries(String text) {
		List<Integer> out = new ArrayList<>();
		BreakIterator it = BreakIterator.getCharacterInstance();
		it.setText(text);
		out.add(0);
		int b;
		while ((b = it.next()) != BreakIterator.DONE) {
			out.add(b);
		}
		return out;
	}

	/** The longest start of {@code text} that fits, cut only between whole characters. */
	public static String prefix(String text, Predicate<String> fits) {
		List<Integer> cuts = boundaries(text);
		int lo = 0, hi = cuts.size() - 1;
		while (lo < hi) {
			int mid = (lo + hi + 1) / 2;
			if (fits.test(text.substring(0, cuts.get(mid)))) {
				lo = mid;
			} else {
				hi = mid - 1;
			}
		}
		return text.substring(0, cuts.get(lo));
	}

	/** At most {@code max} UTF-16 units, cut only between whole characters. */
	public static String limit(String text, int max) {
		return text.length() <= max ? text : prefix(text, t -> t.length() <= max);
	}

	/** The longest end of {@code text} that fits, cut only between whole characters. */
	public static String suffix(String text, Predicate<String> fits) {
		for (int cut : boundaries(text)) {
			String s = text.substring(cut);
			if (fits.test(s)) {
				return s;
			}
		}
		return "";
	}

	/** The first whole character people see in {@code text} (a flag, an emoji with its joiners, a letter with its accents), after leading space is dropped; "" if there is none. */
	public static String first(String text) {
		String s = visible(text);
		return s.isEmpty() ? "" : firstOf(s);
	}

	/** {@code text} without what can't be seen in front of it: spaces, and marks such as left-to-right (U+200E), zero-width space or a byte-order mark. */
	private static String visible(String text) {
		int i = 0;
		while (i < text.length()) {
			int cp = text.codePointAt(i);
			if (!(Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.getType(cp) == Character.FORMAT || Character.isISOControl(cp))) {
				break;
			}
			i += Character.charCount(cp);
		}
		return text.substring(i);
	}

	/** Longest first character kept whole: a family emoji is 11 units, so a bigger one is a pile of marks. */
	public static final int MAX_INITIAL = 12;

	/** {@link #first}, but a character with more than {@link #MAX_INITIAL} units (hundreds of combining marks) is cut to its base character. */
	public static String initial(String text) {
		String s = visible(text);
		if (s.isEmpty()) {
			return "";
		}
		String f = firstOf(s.length() > 64 ? s.substring(0, 64) : s);
		return f.length() <= MAX_INITIAL ? f : f.substring(0, f.offsetByCodePoints(0, 1));
	}

	/**
	 * The letter the library's coloured stand-in shows while a cover loads: the {@link #initial} of {@code title} after
	 * leading brackets, quotes, dashes and signs such as "#", "$" or "+", in its capital (title-case) form, so "ß" and
	 * "ﬁ" stay one character. Digits are kept ("#1 Crush" shows "1": the number is part of the name people read), and
	 * so are pictures (an emoji, a flag, "★", a keycap "#️⃣"). "" when the title is only such marks, and the library
	 * then draws its "♪".
	 */
	public static String coverLetter(String title) {
		int i = 0;
		int end = Math.min(title.length(), 256);
		while (i < end) {
			int cp = title.codePointAt(i);
			int next = i + Character.charCount(cp);
			boolean invisible = Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.getType(cp) == Character.FORMAT
					|| Character.isISOControl(cp);
			if (!invisible && !(isMarkOrSign(cp) && (next >= title.length() || !isJoined(title.codePointAt(next))))) {
				break;
			}
			i = next;
		}
		String f = i >= end ? "" : initial(title.substring(i));
		if (f.isEmpty()) {
			return "";
		}
		int cp = f.codePointAt(0);
		return new StringBuilder().appendCodePoint(Character.toTitleCase(cp)).append(f, Character.charCount(cp), f.length()).toString();
	}

	/** Punctuation, and maths, money and accent signs: what a title starts with that isn't its first letter. */
	private static boolean isMarkOrSign(int cp) {
		return switch (Character.getType(cp)) {
			case Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
					Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION,
					Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL -> true;
			default -> false;
		};
	}

	/** A mark or variation selector that makes one picture with the character before it, as in a keycap "#️⃣". */
	private static boolean isJoined(int cp) {
		int t = Character.getType(cp);
		return t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.COMBINING_SPACING_MARK;
	}

	/** Every character people see in {@code text}, in order: a letter with its accents, vowel and tone marks, an emoji with its modifier or joined parts, a flag. They join back into {@code text}. */
	public static List<String> graphemes(String text) {
		List<String> out = new ArrayList<>();
		List<Integer> cuts = boundaries(text);
		for (int i = 1; i < cuts.size(); i++) {
			out.add(text.substring(cuts.get(i - 1), cuts.get(i)));
		}
		return out;
	}

	/**
	 * For each code point of {@code text}, the index (in code points) of the first code point of the character it belongs
	 * to. A base letter, its vowel or tone marks, an emoji and its skin tone all answer with the base's index, so
	 * whatever is done to one of them per letter (fill, fade, reveal) can be done to the whole.
	 */
	public static int[] clusterStarts(String text) {
		int n = text.codePointCount(0, text.length());
		int[] out = new int[n];
		if (!mayJoin(text)) {
			for (int i = 0; i < n; i++) {
				out[i] = i;
			}
			return out;
		}
		BreakIterator it = BreakIterator.getCharacterInstance();
		it.setText(text);
		it.first();
		int boundary = it.next(), start = 0;
		for (int off = 0, cp = 0; off < text.length(); cp++) {
			if (off == boundary) {
				start = cp;
				boundary = it.next();
			}
			out[cp] = start;
			off += Character.charCount(text.codePointAt(off));
		}
		return out;
	}

	/** Whether {@code text} has anything that can join onto the character before it; plain Latin, digits and spaces never do. */
	private static boolean mayJoin(String text) {
		for (int i = 0; i < text.length(); i++) {
			if (text.charAt(i) >= 0x300) {
				return true;
			}
		}
		return false;
	}

	/** The first whole character of {@code text} as it stands (no trimming), "" for no text. */
	public static String head(String text) {
		return text.isEmpty() ? "" : firstOf(text);
	}

	private static String firstOf(String s) {
		BreakIterator it = BreakIterator.getCharacterInstance();
		it.setText(s);
		return s.substring(0, it.next());
	}
}
